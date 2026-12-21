package dev.hwc.platform.mc262;

import dev.hwc.backup.RunBackups;
import dev.hwc.cinematic.SkipVotes;
import dev.hwc.config.HwcConfig;
import dev.hwc.cycle.*;
import dev.hwc.state.JsonStore;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** All Minecraft calls and journal mutations happen on the server thread. Workers only copy frozen files. */
public final class CycleController implements dev.hwc.platform.MinecraftPlatform {
    public record PlayerRun(UUID run) {}
    public record WorkResult(Path backup, Path restore) {}
    private final MinecraftServer server;
    private final Path configDirectory;
    private final JsonStore<CycleState> journal;
    private final Logger log;
    private final boolean firstInstallation;
    private final String originalMotd;
    private HwcConfig config;
    private CycleState state;
    private final RunDimensions dimensions = new RunDimensions();
    private final Minecraft262WorldManager transition = new Minecraft262WorldManager();
    private final RunBackups backups;
    private final SeasonArchive seasons;
    private final ExecutorService io = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("hwc-snapshots").factory());
    private final SkipVotes votes = new SkipVotes();
    private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("Hardcore World Cycle"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    private CompletableFuture<WorkResult> work;
    private Path snapshot;
    private Path restored;
    private Vec3 spawn;
    private boolean ready;
    private int ticks;
    private int generationPart;
    private int motdTicks;
    private boolean preview;
    private boolean backupOnly;
    private boolean unloadFailed;
    private String finalCause = "Operator reset";
    private final Set<UUID> preparedPlayers = new HashSet<>();
    private final Map<UUID, Vec3> positions = new HashMap<>();
    private final Map<UUID, ResourceKey<Level>> playerDimensions = new HashMap<>();
    private final java.util.concurrent.atomic.AtomicReference<Throwable> storageFailure = new java.util.concurrent.atomic.AtomicReference<>();
    public void storageFailure(Throwable error) { storageFailure.compareAndSet(null, error); }
    private void requireHealthyStorage() throws IOException {
        if (storageFailure.get() != null) throw new IOException("Minecraft reported a chunk-save failure. Fix storage and restart before resetting.", storageFailure.get());
    }

    public CycleController(MinecraftServer server, Path configDirectory, HwcConfig config, long initialWorld, Logger log) throws IOException {
        this.server = server; this.configDirectory = configDirectory; this.config = config; this.log = log;
        originalMotd = server.getMotd();
        firstInstallation = !Files.exists(configDirectory.resolve("cycle.json"));
        journal = new JsonStore<>(configDirectory.resolve("cycle.json"), CycleState.class);
        state = journal.loadOrCreate(CycleState.initial(initialWorld));
        backups = new RunBackups(server.getServerDirectory().resolve("backups/hardcore-world-cycle"));
        seasons = new SeasonArchive(configDirectory, backups.root());
    }
    public void start() throws IOException {
        seasons.finish(state.active().id());
        Path legacy = configDirectory.resolve("original-player-data");
        if (firstInstallation || !Files.exists(legacy.resolve("complete.json"))) {
            server.saveEverything(false, true, true);
            for (String folder : List.of("playerdata", "stats", "advancements"))
                RunBackups.copyTree(worldRoot().resolve(folder), legacy.resolve(folder));
            Files.copy(worldRoot().resolve("level.dat"), legacy.resolve("level.dat"), StandardCopyOption.REPLACE_EXISTING);
            new JsonStore<>(legacy.resolve("complete.json"), Run.class).save(state.active());
        }
        if (state.phase() != CycleState.Phase.RUNNING) {
            log.warn("[HWC] Recovering interrupted {} transaction; keeping World #{}", state.phase(), state.active().number());
            // Nothing deletes the source dimensions until the journal commits the target.
            Path rollback = workPath(state.target());
            if ((state.phase() == CycleState.Phase.TRANSFERRING || state.phase() == CycleState.Phase.GENERATING
                    || state.phase() == CycleState.Phase.UNLOADING)
                    && !Files.exists(rollback.resolve("baseline.complete")))
                throw new IOException("Recovery baseline missing; refusing to guess player state. Source run retained.");
            if (Files.exists(rollback.resolve("baseline.complete"))) {
                for (String folder : List.of("playerdata", "stats", "advancements"))
                    RunBackups.copyTree(rollback.resolve(folder), worldRoot().resolve(folder));
                RunBackups.copyTree(rollback.resolve("players"), configDirectory.resolve("players"));
                RunEnvironment.restoreOrReset(server, rollback);
            }
            persist(state.rollback());
        }
        dimensions.openSet(server, state.active());
        spawn = dimensions.spawn(server, state.active());
        server.setRespawnData(LevelData.RespawnData.of(level(RunDimensions.Part.OVERWORLD).dimension(), BlockPos.containing(spawn), 0, 0));
        transition.prepareTransition(server);
        ready = true;
        server.setMotd(motd()); server.invalidateStatus();
        log.info("[HWC] World #{} ready; seed={}, dimension={}", state.active().number(), state.active().seed(), level(RunDimensions.Part.OVERWORLD).dimension().identifier());
    }
    public boolean ready() { return ready; }
    public boolean locked() { return ready && (preview || state.phase() != CycleState.Phase.RUNNING); }
    public boolean quiescent(ResourceKey<Level> key) { return locked() && !key.equals(Minecraft262WorldManager.TRANSITION); }
    public boolean snapshotWriting() { return work != null && !work.isDone(); }
    public boolean savesBlocked() { return snapshotWriting() || unloadFailed; }
    public boolean snapshotInProgress(ResourceKey<Level> key) {
        return savesBlocked();
    }
    public boolean isRun(ResourceKey<Level> key) { return RunDimensions.contains(state.active(), key); }
    public ServerLevel level(RunDimensions.Part part) { return server.getLevel(RunDimensions.key(state.active(), part)); }
    public Vec3 spawn() { return spawn; }
    public CycleState state() { return state; }
    public HwcConfig config() { return config; }
    public RunBackups backups() { return backups; }
    private Path worldRoot() { return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize(); }
    private Path workPath(Run run) { return configDirectory.resolve("transactions").resolve(run.id().toString()); }
    private void persist(CycleState next) throws IOException {
        var previous = state;
        journal.save(next); state = next;
        if (dev.hwc.HardcoreWorldCycle.discord() != null) dev.hwc.HardcoreWorldCycle.discord().stateChanged(previous, next);
        try {
            new JsonStore<>(configDirectory.resolve("state.json"), dev.hwc.state.RunState.class).save(
                    new dev.hwc.state.RunState(1, next.active().number(), next.deaths(),
                            next.phase() == CycleState.Phase.RUNNING ? dev.hwc.state.RunState.Phase.PLAYING :
                                    next.phase() == CycleState.Phase.FAILED ? dev.hwc.state.RunState.Phase.RECOVERY_REQUIRED : dev.hwc.state.RunState.Phase.DEATH_TRIGGERED));
        } catch (IOException e) { log.error("[HWC] Summary state write failed; cycle.json remains authoritative", e); }
        server.setMotd(motd());
        server.invalidateStatus();
        log.info("[HWC] Phase -> {} | World #{}", next.phase(), next.active().number());
    }
    public void configure(HwcConfig next) throws IOException {
        if (locked()) throw new IllegalStateException("Cannot change config during a cycle");
        new JsonStore<>(configDirectory.resolve("config.json"), HwcConfig.class).save(next);
        config = next;
        server.setMotd(motd()); server.invalidateStatus();
    }
    public void reload() throws IOException { configure(new JsonStore<>(configDirectory.resolve("config.json"), HwcConfig.class).loadOrCreate(config)); }
    public void deaths(int deaths) throws IOException {
        if (locked() || deaths < 0 || deaths >= config.deathLimit()) throw new IllegalArgumentException("Deaths must be between zero and deathLimit - 1 while running");
        persist(state.withDeaths(deaths));
    }
    public boolean death(ServerPlayer player, DamageSource source) {
        if (!ready || (!isRun(player.level().dimension()) && !locked())) return false;
        if (!locked() && player.gameMode() != GameType.SURVIVAL && player.gameMode() != GameType.ADVENTURE) return false;
        // die() is entered only after vanilla's totem/death-protection checks.
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.resetFallDistance();
        player.connection.send(new ClientboundSetHealthPacket(player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel()));
        if (locked() || dev.hwc.HardcoreWorldCycle.admission().protectedGuest(player.getUUID())) return true;
        try {
            boolean tracked = !dev.hwc.HardcoreWorldCycle.admission().protectedGuest(player.getUUID()) && config.tracks(player.getUUID()) && !(config.ignoreOperators()
                    && player.createCommandSourceStack().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_OWNER));
            CycleState counted = tracked ? state.death() : state;
            finalCause = player.getCombatTracker().getDeathMessage().getString();
            server.getPlayerList().broadcastSystemMessage(Component.literal(finalCause + " • Deaths: " + counted.deaths() + "/" + config.deathLimit()), false);
            if (tracked && counted.deaths() >= config.deathLimit()) beginReset(counted, false, null);
            else {
                if (tracked) persist(counted);
                // A non-final death continues the same run without the hardcore spectator screen.
                if (!player.level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY)) {
                    player.getInventory().dropAll();
                    player.setExperiencePoints(0); player.setExperienceLevels(0); player.totalExperience = 0;
                }
                PlayerProgress.healthy(player);
                var respawn = player.findRespawnPositionAndUseSpawnBlock(true, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING);
                if (isRun(respawn.newLevel().dimension())) RunDimensions.teleport(player, respawn.newLevel(), respawn.position());
                else RunDimensions.teleport(player, level(RunDimensions.Part.OVERWORLD), spawn);
            }
            dev.hwc.HardcoreWorldCycle.discordNotice(false, "💀 Смерть в мире #" + counted.active().number(),
                    dev.hwc.discord.DiscordCard.safe(finalCause) + "\nОбщие жизни: "
                    + Math.max(0, config.deathLimit() - counted.deaths()) + "/" + config.deathLimit()
                    + (tracked ? "" : "\nЭта смерть исключена из счётчика."), 0xe74c3c);
        } catch (Exception e) { fail(e); }
        return true;
    }
    public void simulateDeath(ServerPlayer player) throws IOException {
        if (locked()) throw new IllegalStateException("A cycle is already in progress");
        finalCause = "Simulated final death: " + player.getPlainTextName();
        beginReset(state.withDeaths(config.deathLimit()), false, null);
    }
    public void newSeason() throws IOException {
        if (!ready || locked()) throw new IllegalStateException("A cycle is already in progress");
        if (!config.newWorld().resetPlayerData() || !config.newWorld().resetAdvancements() || !config.newWorld().resetStatistics())
            throw new IllegalStateException("New season requires all newWorld reset options enabled in config.json");
        Run target = Run.fresh(1);
        seasons.begin(target.id());
        finalCause = "New season"; backupOnly = false;
        persist(state.begin(target, null));
        votes.clear(); ticks = config.cinematic().enabled() ? duration() : 0;
        capturePositions(); title("NEW SEASON", "A NEW WORLD #1");
    }
    public void requestReset(boolean now, RunBackups.Entry restore) throws IOException {
        if (!ready || locked()) throw new IllegalStateException("A cycle is already in progress");
        finalCause = restore == null ? "Operator reset" : "Restore World #" + restore.metadata().run().number();
        beginReset(state, now, restore);
    }
    private void beginReset(CycleState counted, boolean now, RunBackups.Entry restore) throws IOException {
        if (!ready || locked()) throw new IllegalStateException("A cycle is already in progress");
        backupOnly = false;
        Run target = restore == null ? Run.fresh(state.nextWorld()) : restore.metadata().run().restoredCopy();
        persist(counted.begin(target, restore == null ? null : restore.path().toAbsolutePath().toString()));
        votes.clear(); ticks = now || !config.cinematic().enabled() ? 0 : duration();
        capturePositions();
        title("WORLD #" + state.active().number(), "THE WORLD IS DYING");
    }
    public void preview() {
        if (locked()) throw new IllegalStateException("A cycle is already in progress");
        preview = true; ticks = duration(); votes.clear(); capturePositions(); title("WORLD COLLAPSE", "Cinematic preview — no reset");
    }
    private int duration() { return (config.development().fastCinematic() ? 3 : config.cinematic().durationSeconds()) * 20; }
    private void capturePositions() {
        positions.clear(); playerDimensions.clear();
        for (var player : server.getPlayerList().getPlayers()) {
            positions.put(player.getUUID(), player.position()); playerDimensions.put(player.getUUID(), player.level().dimension());
            player.stopRiding(); player.setDeltaMovement(Vec3.ZERO); bar.addPlayer(player);
        }
    }
    public void vote(UUID player) { if ((preview || state.phase() == CycleState.Phase.CINEMATIC) && positions.containsKey(player)) votes.vote(player); }
    public void skip() { if (!preview && state.phase() != CycleState.Phase.CINEMATIC) throw new IllegalStateException("No cinematic to skip"); ticks = 0; }
    public void tick() {
        if (!ready) return;
        if (++motdTicks % 20 == 0) { server.setMotd(motd()); server.invalidateStatus(); }
        if (!locked()) return;
        try {
            for (var player : server.getPlayerList().getPlayers()) { player.resetFallDistance(); player.clearFire(); player.setDeltaMovement(Vec3.ZERO); }
            if (preview || state.phase() == CycleState.Phase.CINEMATIC) {
                // Rejecting movement on the server does not stop vanilla client prediction.
                // Send authoritative corrections throughout the cinematic, including while standing still.
                for (var p : server.getPlayerList().getPlayers()) {
                    Vec3 anchor = positions.computeIfAbsent(p.getUUID(), id -> p.position());
                    p.connection.teleport(anchor.x, anchor.y, anchor.z, p.getYRot(), p.getXRot());
                }
                cinematic();
                if (--ticks <= 0) {
                    if (preview) { preview = false; bar.removeAllPlayers(); return; }
                    persist(state.phase(CycleState.Phase.SAVING));
                }
                return;
            }
            switch (state.phase()) {
                case SAVING -> saveAndSnapshot();
                case BACKUP -> {
                    if (work.isDone()) {
                        WorkResult result = work.join(); restored = result.restore();
                        log.info("[HWC] Backup verification successful: {}", result.backup());
                        if (backupOnly) {
                            for (var player : server.getPlayerList().getPlayers()) {
                                var key = playerDimensions.get(player.getUUID());
                                var original = key == null ? level(RunDimensions.Part.OVERWORLD) : server.getLevel(key);
                                RunDimensions.teleport(player, original == null ? level(RunDimensions.Part.OVERWORLD) : original,
                                        positions.getOrDefault(player.getUUID(), spawn));
                            }
                            backupOnly = false; work = null; persist(state.rollback()); bar.removeAllPlayers();
                            int keep = config.maxBackups(); Path finished = snapshot;
                            io.submit(() -> { try { backups.rotate(keep); RunBackups.removeOwnedTree(finished, configDirectory.resolve("transactions")); } catch (IOException e) { log.error("Backup cleanup failed", e); } });
                        } else {
                            var safe = transition.prepareTransition(server);
                            for (var player : List.copyOf(server.getPlayerList().getPlayers())) RunDimensions.teleport(player, safe, new Vec3(0.5, 64, 0.5));
                            persist(state.phase(CycleState.Phase.UNLOADING));
                        }
                    }
                }
                case UNLOADING -> {
                    try { dimensions.closeSet(server, state.active()); }
                    catch (Exception error) { unloadFailed = true; throw new IOException("World close failed; restart is required for safe recovery", error); }
                    log.info("[HWC] Old Overworld / Nether / End unloaded");
                    generationPart = 0;
                    persist(state.phase(CycleState.Phase.GENERATING));
                }
                case GENERATING -> {
                    var part = RunDimensions.Part.values()[generationPart++];
                    dimensions.open(server, state.target(), part);
                    log.info("[HWC] New {} ready", part);
                    if (generationPart == 3) {
                        spawn = dimensions.spawn(server, state.target());
                        persist(state.phase(CycleState.Phase.TRANSFERRING));
                    }
                }
                case TRANSFERRING -> transferAndCommit();
                case FAILED -> bar.setName(Component.literal("Reset paused — /hwc status or /hwc recover"));
                default -> {}
            }
        } catch (Exception e) { fail(e); }
    }
    private void cinematic() {
        Set<UUID> online = new HashSet<>();
        for (var p : server.getPlayerList().getPlayers()) online.add(p.getUUID());
        if (votes.passed(online, config.cinematic().skipPercentage())) ticks = 0;
        bar.setName(Component.literal("WORLD COLLAPSE • Press F to vote skip: " + votes.count(online) + "/" + votes.required(online.size(), config.cinematic().skipPercentage())));
        bar.setProgress(Math.max(0, Math.min(1, ticks / (float)Math.max(1, duration()))));
        if (ticks % 10 == 0) for (var player : server.getPlayerList().getPlayers()) {
            Vec3 at = positions.getOrDefault(player.getUUID(), player.position());
            player.level().sendParticles(ParticleTypes.ASH, at.x, at.y + 2, at.z, 30, 5, 3, 5, 0.02);
            if (ticks % 40 == 0) {
                player.level().sendParticles(ParticleTypes.EXPLOSION, at.x + 3, at.y + 3, at.z, 1, 3, 1, 3, 0);
                player.connection.send(new ClientboundSoundPacket(Holder.direct(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER),
                        net.minecraft.sounds.SoundSource.WEATHER, at.x, at.y, at.z, 0.6f, 0.7f, ticks));
            }
        }
    }
    private void saveAndSnapshot() throws IOException {
        requireHealthyStorage();
        bar.setName(Component.literal("Saving World #" + state.active().number()));
        log.info("[HWC] Saving players and all dimensions; waiting for flush");
        server.saveEverything(false, true, true);
        requireHealthyStorage();
        snapshot = workPath(state.target());
        Path rootPath = worldRoot();
        RunEnvironment environment = RunEnvironment.capture(server);
        persist(state.phase(CycleState.Phase.BACKUP));
        Run source = state.active(), target = state.target();
        int deaths = state.deaths();
        String cause = finalCause;
        String restoreArchive = state.restoreArchive();
        // Paths are resolved on the server thread. The worker never calls Minecraft APIs.
        Map<RunDimensions.Part, Path> sourcePaths = new EnumMap<>(RunDimensions.Part.class);
        Map<RunDimensions.Part, Path> targetPaths = new EnumMap<>(RunDimensions.Part.class);
        for (var part : RunDimensions.Part.values()) {
            sourcePaths.put(part, RunDimensions.folder(server, source, part));
            targetPaths.put(part, RunDimensions.folder(server, target, part));
        }
        work = CompletableFuture.supplyAsync(() -> {
            try {
                Files.createDirectories(snapshot);
                Files.copy(rootPath.resolve("level.dat"), snapshot.resolve("level.dat"), StandardCopyOption.REPLACE_EXISTING);
                for (String folder : List.of("playerdata", "advancements", "stats", "datapacks", "data"))
                    RunBackups.copyTree(rootPath.resolve(folder), snapshot.resolve(folder));
                RunBackups.copyTree(configDirectory.resolve("players"), snapshot.resolve("players"));
                new JsonStore<>(snapshot.resolve("environment.json"), RunEnvironment.class).save(environment);
                new JsonStore<>(snapshot.resolve("baseline.complete"), Run.class).save(source);
                for (var part : RunDimensions.Part.values()) {
                    Path folder = snapshot.resolve("run/" + part.name().toLowerCase(Locale.ROOT));
                    RunBackups.copyTree(sourcePaths.get(part), folder);
                    Files.writeString(folder.resolve("hwc-part.txt"), part.name());
                }
                // Player files belong to a run only when the durable membership marker matches.
                // Offline files from earlier runs must not leak into a later run's restore.
                Path playerFiles = snapshot.resolve("playerdata");
                if (Files.isDirectory(playerFiles)) try (var files = Files.list(playerFiles)) {
                    for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".dat")).toList()) {
                        String id = file.getFileName().toString().replaceFirst("\\.dat$", "");
                        Path marker = snapshot.resolve("players/" + id + ".json");
                        boolean belongs = Files.exists(marker) && source.id().equals(new JsonStore<>(marker, PlayerRun.class).loadOrCreate(new PlayerRun(null)).run());
                        if (!belongs) {
                            Files.delete(file);
                            Files.deleteIfExists(snapshot.resolve("stats/" + id + ".json"));
                            Files.deleteIfExists(snapshot.resolve("advancements/" + id + ".json"));
                        }
                    }
                }
                Path overworldRegions = snapshot.resolve("run/overworld/region");
                if (!Files.isDirectory(overworldRegions)) throw new IOException("Saved Overworld region files are missing");
                try (var regions = Files.list(overworldRegions)) {
                    if (regions.noneMatch(p -> p.getFileName().toString().endsWith(".mca"))) throw new IOException("Saved Overworld contains no region files");
                }
                Path backup = backups.publish(snapshot, new RunBackups.Metadata(1, "26.2", source, deaths, System.currentTimeMillis(), cause));
                requireHealthyStorage();
                if (seasons.targets(target.id())) {
                    backups.verifyAll();
                    seasons.prepare(target.id(), backups.list().stream().map(e -> e.path().getFileName().toString()).toList(), source.id() + ".json");
                }
                Path restored = null;
                if (restoreArchive != null) {
                    var entry = backups.list().stream().filter(e -> e.path().toAbsolutePath().toString().equals(restoreArchive)).findFirst()
                            .orElseThrow(() -> new IOException("Restore archive disappeared"));
                    restored = backups.extract(entry);
                    for (var part : RunDimensions.Part.values()) {
                        if (Files.exists(targetPaths.get(part))) throw new IOException("Restore destination already exists");
                        RunBackups.copyTree(restored.resolve("run/" + part.name().toLowerCase(Locale.ROOT)), targetPaths.get(part));
                    }
                    Path baseline = configDirectory.resolve("run-baselines").resolve(target.id().toString());
                    for (String folder : List.of("playerdata", "stats", "advancements", "players"))
                        RunBackups.copyTree(restored.resolve(folder), baseline.resolve(folder));
                    new JsonStore<>(baseline.resolve("origin.json"), Run.class).save(entry.metadata().run());
                }
                return new WorkResult(backup, restored);
            } catch (IOException e) { throw new CompletionException(e); }
        }, io);
    }
    private void transferAndCommit() throws IOException {
        Run old = state.active(), target = state.target();
        var destination = server.getLevel(RunDimensions.key(target, RunDimensions.Part.OVERWORLD));
        // Persist target before releasing gameplay; on crash joins route to the committed run.
        // Save an immutable baseline for offline players and restored-player imports first.
        RunEnvironment.restoreOrReset(server, restored);
        for (var player : List.copyOf(server.getPlayerList().getPlayers())) {
            PlayerProgress.fresh(player, config);
            ServerPlayer.SavedPosition restoredPosition = null;
            if (restored != null) {
                for (var recipe : player.getRecipeBook().pack().known()) player.getRecipeBook().remove(recipe);
                restoredPosition = loadRestoredPlayer(player, restored, target);
                player.getRecipeBook().sendInitialRecipeBook(player);
            }
            PlayerProgress.refreshProgress(player, server, config, restored);
            var restoredLevel = restoredPosition == null ? destination : restoredPosition.dimension().map(server::getLevel).orElse(destination);
            RunDimensions.teleport(player, restoredLevel, restoredPosition == null ? spawn : restoredPosition.position().orElse(spawn));
        }
        server.setRespawnData(LevelData.RespawnData.of(destination.dimension(), BlockPos.containing(spawn), 0, 0));
        server.getPlayerList().saveAll();
        for (var part : RunDimensions.Part.values()) server.getLevel(RunDimensions.key(target, part)).save(null, true, false);
        requireHealthyStorage();
        boolean newSeason = seasons.targets(target.id());
        if (newSeason) seasons.requirePrepared(target.id());
        persist(newSeason ? state.commitNewSeason() : state.commit());
        for (var player : server.getPlayerList().getPlayers()) mark(player.getUUID());
        try {
            new JsonStore<>(configDirectory.resolve("history").resolve(old.id() + ".json"), RunBackups.Metadata.class)
                    .save(new RunBackups.Metadata(1, "26.2", old, backups.find(old.number()).metadata().deaths(), System.currentTimeMillis(), finalCause));
        } catch (IOException e) { log.error("[HWC] Run committed, but history write failed; backup metadata retained", e); }
        if (newSeason) {
            try { seasons.finish(target.id()); }
            catch (IOException error) {
                // The new world is already committed: never roll it back or prune old season backups.
                ready = false;
                log.error("[HWC] New season committed; archive move incomplete. Restart to finish safely", error);
                throw error;
            }
        }
        bar.removeAllPlayers(); preparedPlayers.clear(); work = null;
        title("WORLD #" + state.active().number(), "A NEW BEGINNING");
        log.info("[HWC] Reset complete; World #{}", state.active().number());
        // Only closed, committed source dimensions may be cleaned. Cleanup failure leaves harmless orphans.
        var paths = Arrays.stream(RunDimensions.Part.values()).map(p -> RunDimensions.folder(server, old, p)).toList();
        int keep = config.maxBackups();
        Path finishedSnapshot = snapshot, finishedRestore = restored;
        io.submit(() -> {
            try {
                for (Path path : paths) if (Files.exists(path)) RunBackups.removeOwnedTree(path, path.getParent());
                backups.rotate(keep);
                RunBackups.removeOwnedTree(finishedSnapshot, configDirectory.resolve("transactions"));
                if (finishedRestore != null) RunBackups.removeOwnedTree(finishedRestore, finishedRestore.getParent());
            } catch (IOException e) { log.error("[HWC] Post-commit cleanup failed; retained files are safe", e); }
        });
    }
    private ServerPlayer.SavedPosition loadRestoredPlayer(ServerPlayer player, Path folder, Run target) throws IOException {
        Path path = folder.resolve("playerdata/" + player.getUUID() + ".dat");
        if (!Files.isRegularFile(path)) return null;
        var tag = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
        remapPlayerDimension(tag, target);
        try (var problems = new net.minecraft.util.ProblemReporter.ScopedCollector(log)) {
            player.load(TagValueInput.create(problems, server.registryAccess(), tag));
        }
        if (player.getHealth() <= 0) player.setHealth(player.getMaxHealth());
        player.setGameMode(GameType.SURVIVAL);
        return ServerPlayer.SavedPosition.MAP_CODEC.codec().parse(NbtOps.INSTANCE, tag).result().orElse(null);
    }
    private void remapPlayerDimension(CompoundTag tag, Run target) {
        String dimension = tag.getString("Dimension").orElse("");
        var part = dimension.endsWith("_nether") ? RunDimensions.Part.NETHER : dimension.endsWith("_end") ? RunDimensions.Part.END : RunDimensions.Part.OVERWORLD;
        tag.putString("Dimension", RunDimensions.key(target, part).identifier().toString());
        tag.getCompound("respawn").ifPresent(respawn -> {
            String dim = respawn.getString("dimension").orElse("");
            var bedPart = dim.endsWith("_nether") ? RunDimensions.Part.NETHER : dim.endsWith("_end") ? RunDimensions.Part.END : RunDimensions.Part.OVERWORLD;
            respawn.putString("dimension", RunDimensions.key(target, bedPart).identifier().toString());
        });
        // Ender pearls and mounted entities reference objects in the archived instance.
        tag.remove("EnderPearls"); tag.remove("RootVehicle");
    }
    public CompoundTag playerData(UUID id, CompoundTag original) {
        try {
            if (marked(id, state.active().id())) return original;
            Path baseline = configDirectory.resolve("run-baselines").resolve(state.active().id().toString());
            Path stored = baseline.resolve("playerdata/" + id + ".dat");
            CompoundTag tag = config.newWorld().resetPlayerData() ? new CompoundTag() : original.copy();
            if (Files.isRegularFile(stored)) { tag = NbtIo.readCompressed(stored, NbtAccounter.unlimitedHeap()); remapPlayerDimension(tag, state.active()); }
            else {
                tag.putString("Dimension", RunDimensions.key(state.active(), RunDimensions.Part.OVERWORLD).identifier().toString());
                ListTag pos = new ListTag(); pos.add(DoubleTag.valueOf(spawn.x)); pos.add(DoubleTag.valueOf(spawn.y)); pos.add(DoubleTag.valueOf(spawn.z)); tag.put("Pos", pos);
            }
            tag.putFloat("Health", 20); tag.putInt("playerGameType", GameType.SURVIVAL.getId());
            if (preparedPlayers.add(id)) {
                for (String folder : List.of("stats", "advancements")) {
                    boolean clear = folder.equals("stats") ? config.newWorld().resetStatistics() : config.newWorld().resetAdvancements();
                    Path source = baseline.resolve(folder + "/" + id + ".json");
                    Path dest = worldRoot().resolve(folder + "/" + id + ".json");
                    Files.createDirectories(dest.getParent());
                    if (Files.exists(source)) Files.copy(source, dest, StandardCopyOption.REPLACE_EXISTING);
                    else if (clear) Files.writeString(dest, "{}");
                }
            }
            return tag;
        } catch (IOException e) { throw new IllegalStateException("Cannot safely route player " + id, e); }
    }
    private boolean marked(UUID id, UUID run) throws IOException {
        Path path = configDirectory.resolve("players/" + id + ".json");
        return Files.exists(path) && run.equals(new JsonStore<>(path, PlayerRun.class).loadOrCreate(new PlayerRun(null)).run());
    }
    private void mark(UUID id) throws IOException {
        new JsonStore<>(configDirectory.resolve("players/" + id + ".json"), PlayerRun.class).save(new PlayerRun(state.active().id()));
    }
    public void joined(ServerPlayer player) {
        try {
            if (!isRun(player.level().dimension())) RunDimensions.teleport(player, level(RunDimensions.Part.OVERWORLD), spawn);
            if (!marked(player.getUUID(), state.active().id())) {
                player.setGameMode(GameType.SURVIVAL);
                server.getPlayerList().saveAll(); mark(player.getUUID());
            }
        } catch (IOException e) { log.error("[HWC] Could not persist joining player's run", e); }
    }
    public void left(ServerPlayer player) { votes.remove(player.getUUID()); bar.removePlayer(player); }
    public void recover() throws IOException {
        if (unloadFailed) throw new IOException("A world failed to close. Restart the server to recover from the journal; no files have been deleted.");
        if (state.phase() != CycleState.Phase.FAILED) throw new IllegalStateException("No failed transaction to recover");
        if (work != null && !work.isDone()) throw new IllegalStateException("Snapshot worker is still active");
        dimensions.openSet(server, state.active());
        spawn = dimensions.spawn(server, state.active());
        for (var player : server.getPlayerList().getPlayers()) {
            var previous = snapshot == null ? null : loadRestoredPlayer(player, snapshot, state.active());
            if (snapshot != null) PlayerProgress.refreshProgress(player, server, config, snapshot);
            var destination = previous == null ? level(RunDimensions.Part.OVERWORLD) : previous.dimension().map(server::getLevel).orElse(level(RunDimensions.Part.OVERWORLD));
            RunDimensions.teleport(player, destination, previous == null ? spawn : previous.position().orElse(spawn));
        }
        if (state.target() != null) try { dimensions.closeSet(server, state.target()); }
        catch (Exception error) { unloadFailed = true; throw new IOException("Target world close failed; restart required", error); }
        if (snapshot != null) RunEnvironment.restoreOrReset(server, snapshot);
        server.setRespawnData(LevelData.RespawnData.of(level(RunDimensions.Part.OVERWORLD).dimension(), BlockPos.containing(spawn), 0, 0));
        persist(state.rollback()); work = null; bar.removeAllPlayers();
        backupOnly = false;
    }
    public void manualBackup() throws IOException {
        if (locked()) throw new IllegalStateException("A cycle is already in progress");
        persist(state.beginBackup()); backupOnly = true; capturePositions();
        finalCause = "Manual backup";
        title("WORLD #" + state.active().number(), "Creating backup");
    }
    public void testTransition(ServerPlayer player) {
        if (locked()) throw new IllegalStateException("Cycle in progress");
        transition.testTransition(player, server);
    }
    public void testReturn(ServerPlayer player) {
        if (locked()) throw new IllegalStateException("Cycle in progress");
        transition.testReturn(player, server);
    }
    public String history() throws IOException {
        Path path = configDirectory.resolve("history");
        if (!Files.isDirectory(path)) return "World #" + state.active().number() + " ACTIVE";
        List<RunBackups.Metadata> items = new ArrayList<>();
        try (var files = Files.list(path)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList())
                items.add(new JsonStore<>(file, RunBackups.Metadata.class).loadOrCreate(null));
        }
        items.sort(Comparator.comparingLong(RunBackups.Metadata::endedAt).reversed());
        return String.join("\n", items.stream().limit(20).map(m -> "#" + m.run().number() + " — " + m.cause()
                + " — " + java.time.Duration.ofMillis(Math.max(0, m.endedAt()-m.run().startedAt()))).toList())
                + "\n#" + state.active().number() + " ACTIVE";
    }
    private void fail(Exception error) {
        log.error("[HWC] Cycle paused; source files retained", error);
        if (state.target() == null) {
            bar.removeAllPlayers();
            server.getPlayerList().broadcastSystemMessage(Component.literal("[HWC] Operation failed; current run retained. See server log."), false);
            return;
        }
        try {
            persist(state.failed(error.toString()));
        } catch (IOException persistence) { log.error("[HWC] Could not persist failure; existing journal retained", persistence); }
        server.getPlayerList().broadcastSystemMessage(Component.literal("[HWC] Reset paused safely. Operator: /hwc status, then /hwc recover. See server log."), false);
    }
    private void title(String title, String subtitle) {
        for (var player : server.getPlayerList().getPlayers()) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
        }
    }
    public String motd() {
        if (!config.motd().enabled()) return originalMotd;
        String line2 = locked() ? "§7{status}" : config.motd().line2();
        return renderMotd(config.motd().line1() + "\n" + line2);
    }
    private String renderMotd(String text) {
        return text.replace("{world}", Long.toString(state.active().number()))
                .replace("{deaths}", Integer.toString(state.deaths())).replace("{death_limit}", Integer.toString(config.deathLimit()))
                .replace("{players}", Integer.toString(server.getPlayerList().getPlayerCount()))
                .replace("{max_players}", Integer.toString(server.getPlayerList().getMaxPlayers()))
                .replace("{status}", state.phase().name()).replace("<red>", "§c").replace("<dark_gray>", "§8")
                .replace("<white>", "§f").replace("<gray>", "§7").replace("<reset>", "§r");
    }
    @Override public void close() {
        ready = false; io.shutdown(); bar.removeAllPlayers();
        // Finish or fail the snapshot before Minecraft closes storage. No workers outlive server stop.
        if (work != null) try { work.join(); } catch (CompletionException e) { log.error("[HWC] Snapshot interrupted during stop", e); }
        while (!io.isTerminated()) try { io.awaitTermination(1, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
    }
}
