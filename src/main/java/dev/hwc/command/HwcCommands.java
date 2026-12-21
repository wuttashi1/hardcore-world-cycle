package dev.hwc.command;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.context.CommandContext;
import dev.hwc.HardcoreWorldCycle;
import dev.hwc.config.HwcConfig;
import dev.hwc.platform.mc262.CycleController;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import java.util.*;

public final class HwcCommands {
    private record Confirmation(String action, long expires) {}
    private static final Map<String, Confirmation> confirmations = new HashMap<>();
    @FunctionalInterface private interface Action { String run(CommandContext<CommandSourceStack> context, CycleController cycle) throws Exception; }
    private static int execute(CommandContext<CommandSourceStack> context, Action action) {
        try {
            var cycle = HardcoreWorldCycle.cycle();
            if (cycle == null || !cycle.ready()) throw new IllegalStateException("World cycle is not ready");
            String result = action.run(context, cycle);
            context.getSource().sendSuccess(() -> Component.literal(result), false); return 1;
        } catch (Exception e) { context.getSource().sendFailure(Component.literal("[HWC] " + e.getMessage())); return 0; }
    }
    private static String identity(CommandSourceStack source) {
        return source.getEntity() == null ? "console" : source.getEntity().getUUID().toString();
    }
    private static String confirm(CommandContext<CommandSourceStack> c, String action) {
        confirmations.put(identity(c.getSource()), new Confirmation(action, System.nanoTime() + 30_000_000_000L));
        return "This replaces the active run. Within 30 seconds: /hwc " + action + " confirm";
    }
    private static void requireConfirm(CommandContext<CommandSourceStack> c, String action) {
        Confirmation pending = confirmations.remove(identity(c.getSource()));
        if (pending == null || !pending.action().equals(action) || System.nanoTime() > pending.expires()) throw new IllegalStateException("Confirmation missing or expired");
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
            confirmations.clear();
            var root = Commands.literal("hwc").requires(s -> s.permissions().hasPermission(Permissions.COMMANDS_OWNER));
            root.executes(c -> execute(c, (ctx, cycle) -> "Hardcore World Cycle: status, reset, restore, backup, skip, deaths, config, players, history, reload, debug, test, recover, admission, discord"));
            var discord = Commands.literal("discord");
            discord.then(Commands.literal("status").executes(c -> execute(c, (ctx, cycle) -> {
                var bridge = HardcoreWorldCycle.discord(); return bridge == null ? "Discord bridge unavailable; inspect startup log" : bridge.status();
            })));
            discord.then(Commands.literal("reload").executes(c -> execute(c, (ctx, cycle) -> {
                var bridge = HardcoreWorldCycle.discord(); if (bridge == null) throw new IllegalStateException("Discord bridge unavailable; restart after fixing config");
                bridge.reload(); return "Discord config reloaded";
            })));
            discord.then(Commands.literal("refresh").executes(c -> execute(c, (ctx, cycle) -> {
                var bridge = HardcoreWorldCycle.discord(); if (bridge == null) throw new IllegalStateException("Discord bridge unavailable");
                bridge.refresh(); return "Status refresh queued; channel topic obeys rate limit";
            })));
            root.then(discord);
            root.then(Commands.literal("status").executes(c -> execute(c, (ctx, cycle) ->
                    "World #" + cycle.state().active().number() + " | " + cycle.state().phase() + " | Deaths " + cycle.state().deaths() + "/" + cycle.config().deathLimit()
                    + " | Filter " + cycle.config().tracking() + " | Backups " + cycle.backups().list().size() + "/" + cycle.config().maxBackups()
                    + (cycle.state().failure() == null ? "" : "\nFailure: " + cycle.state().failure()))));
            root.then(Commands.literal("season").then(Commands.literal("new")
                    .executes(c -> execute(c, (ctx, cycle) -> confirm(ctx, "season new")))
                    .then(Commands.literal("confirm").executes(c -> execute(c, (ctx, cycle) -> {
                        requireConfirm(ctx, "season new"); cycle.newSeason(); return "New season started: fresh World #1; old backups and history will be archived";
                    })))));
            root.then(Commands.literal("reset").executes(c -> execute(c, (ctx, cycle) -> confirm(ctx, "reset")))
                    .then(Commands.literal("confirm").executes(c -> execute(c, (ctx, cycle) -> { requireConfirm(ctx, "reset"); cycle.requestReset(false, null); return "Reset started"; })))
                    .then(Commands.literal("now").executes(c -> execute(c, (ctx, cycle) -> { cycle.requestReset(true, null); return "Reset started without cinematic"; }))));
            root.then(Commands.literal("restore").then(Commands.argument("world", LongArgumentType.longArg(1))
                    .suggests((c, b) -> { var cycle = HardcoreWorldCycle.cycle(); if (cycle != null) try { cycle.backups().list().forEach(e -> b.suggest(Long.toString(e.metadata().run().number()))); } catch (Exception ignored) {} return b.buildFuture(); })
                    .executes(c -> execute(c, (ctx, cycle) -> { long n = LongArgumentType.getLong(ctx, "world"); cycle.backups().find(n); return confirm(ctx, "restore " + n); }))
                    .then(Commands.literal("confirm").executes(c -> execute(c, (ctx, cycle) -> {
                        long n = LongArgumentType.getLong(ctx, "world"); requireConfirm(ctx, "restore " + n);
                        cycle.requestReset(false, cycle.backups().find(n)); return "Restore started with a safety backup";
                    })))));
            root.then(Commands.literal("skip").executes(c -> execute(c, (ctx, cycle) -> { cycle.skip(); return "Cinematic skipped"; })));
            root.then(Commands.literal("recover").executes(c -> execute(c, (ctx, cycle) -> { cycle.recover(); return "Source run recovered"; })));
            var backups = Commands.literal("backup");
            Action list = (ctx, cycle) -> String.join("\n", cycle.backups().list().stream().map(e -> "#" + e.metadata().run().number() + " — " + java.time.Instant.ofEpochMilli(e.metadata().endedAt())).toList());
            backups.executes(c -> execute(c, list)); backups.then(Commands.literal("list").executes(c -> execute(c, list)));
            backups.then(Commands.literal("create").executes(c -> execute(c, (ctx, cycle) -> { cycle.manualBackup(); return "Backup started"; })));
            backups.then(Commands.literal("delete").then(Commands.argument("world", LongArgumentType.longArg(1)).executes(c -> execute(c, (ctx, cycle) -> {
                if (cycle.locked()) throw new IllegalStateException("Cycle in progress");
                cycle.backups().delete(LongArgumentType.getLong(ctx, "world"), cycle.state().active().number()); return "Backup deleted";
            })))); root.then(backups);
            root.then(Commands.literal("deaths").executes(c -> execute(c, (ctx, cycle) -> "Deaths " + cycle.state().deaths() + "/" + cycle.config().deathLimit()))
                    .then(Commands.literal("reset").executes(c -> execute(c, (ctx, cycle) -> { cycle.deaths(0); return "Deaths reset"; })))
                    .then(Commands.literal("set").then(Commands.argument("amount", IntegerArgumentType.integer(0)).executes(c -> execute(c, (ctx, cycle) -> { cycle.deaths(IntegerArgumentType.getInteger(ctx, "amount")); return "Deaths updated"; })))));
            root.then(Commands.literal("reload").executes(c -> execute(c, (ctx, cycle) -> { cycle.reload(); return "Configuration reloaded"; })));
            root.then(Commands.literal("debug").executes(c -> execute(c, (ctx, cycle) -> "debug=" + cycle.config().debug() + ", fastCinematic=" + cycle.config().development().fastCinematic())));
            var config = Commands.literal("config");
            for (String field : List.of("deathLimit", "backupCount", "cinematicDuration", "skipPercentage")) {
                config.then(Commands.literal(field).then(Commands.argument("amount", IntegerArgumentType.integer(field.equals("cinematicDuration") ? 0 : 1, field.equals("skipPercentage") ? 100 : field.equals("cinematicDuration") ? 120 : 100000))
                        .executes(c -> execute(c, (ctx, cycle) -> {
                            int n = IntegerArgumentType.getInteger(ctx, "amount"); var old = cycle.config(); var cine = old.cinematic();
                            cycle.configure(new HwcConfig(field.equals("deathLimit") ? n : old.deathLimit(), old.tracking(), old.players(), field.equals("backupCount") ? n : old.maxBackups(), old.debug(), old.development(),
                                    new HwcConfig.Cinematic(cine.enabled(), field.equals("cinematicDuration") ? n : cine.durationSeconds(), field.equals("skipPercentage") ? n : cine.skipPercentage()), old.newWorld(), old.ignoreOperators(), old.motd())); return field + "=" + n;
                        }))));
            }
            config.then(Commands.literal("cinematic").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(c -> execute(c, (ctx, cycle) -> {
                var old = cycle.config(); cycle.configure(new HwcConfig(old.deathLimit(), old.tracking(), old.players(), old.maxBackups(), old.debug(), old.development(),
                        new HwcConfig.Cinematic(BoolArgumentType.getBool(ctx, "enabled"), old.cinematic().durationSeconds(), old.cinematic().skipPercentage()), old.newWorld(), old.ignoreOperators(), old.motd())); return "Cinematic updated";
            })))); root.then(config);
            var players = Commands.literal("players"); var mode = Commands.literal("mode");
            for (var entry : Map.of("all", HwcConfig.Tracking.ALL, "include", HwcConfig.Tracking.INCLUDE_ONLY, "exclude", HwcConfig.Tracking.EXCLUDE).entrySet())
                mode.then(Commands.literal(entry.getKey()).executes(c -> execute(c, (ctx, cycle) -> {
                    var old = cycle.config(); cycle.configure(new HwcConfig(old.deathLimit(), entry.getValue(), old.players(), old.maxBackups(), old.debug(), old.development(), old.cinematic(), old.newWorld(), old.ignoreOperators(), old.motd())); return "Player mode: " + entry.getKey();
                })));
            players.then(mode); players.then(Commands.literal("list").executes(c -> execute(c, (ctx, cycle) -> cycle.config().tracking() + " " + cycle.config().players())));
            for (String action : List.of("add", "remove")) players.then(Commands.literal(action).then(Commands.argument("player", StringArgumentType.word())
                    .suggests((c, b) -> { for (String name : c.getSource().getServer().getPlayerNames()) b.suggest(name); return b.buildFuture(); })
                    .executes(c -> execute(c, (ctx, cycle) -> {
                        String input = StringArgumentType.getString(ctx, "player"); var online = ctx.getSource().getServer().getPlayerList().getPlayerByName(input);
                        UUID id = online == null ? UUID.fromString(input) : online.getUUID();
                        var old = cycle.config(); Set<UUID> ids = new HashSet<>(old.players()); if (action.equals("add")) ids.add(id); else ids.remove(id);
                        cycle.configure(new HwcConfig(old.deathLimit(), old.tracking(), ids, old.maxBackups(), old.debug(), old.development(), old.cinematic(), old.newWorld(), old.ignoreOperators(), old.motd())); return "Player filter updated: " + id;
                    })))); root.then(players);
            root.then(Commands.literal("history").executes(c -> execute(c, (ctx, cycle) -> cycle.history())));
            var test = Commands.literal("test").requires(s -> HardcoreWorldCycle.cycle() != null && HardcoreWorldCycle.cycle().config().debug());
            test.then(Commands.literal("death").executes(c -> execute(c, (ctx, cycle) -> { cycle.simulateDeath(ctx.getSource().getPlayerOrException()); return "Death simulated"; })));
            test.then(Commands.literal("reset").executes(c -> execute(c, (ctx, cycle) -> { cycle.requestReset(true, null); return "Reset started"; })));
            test.then(Commands.literal("cinematic").executes(c -> execute(c, (ctx, cycle) -> { cycle.preview(); return "Cinematic preview started"; })));
            test.then(Commands.literal("backup").executes(c -> execute(c, (ctx, cycle) -> { cycle.manualBackup(); return "Backup started"; })));
            test.then(Commands.literal("transition").executes(c -> execute(c, (ctx, cycle) -> { cycle.testTransition(ctx.getSource().getPlayerOrException()); return "Transition test; /hwc test return to return"; })));
            test.then(Commands.literal("return").executes(c -> execute(c, (ctx, cycle) -> { cycle.testReturn(ctx.getSource().getPlayerOrException()); return "Returned"; })));
            root.then(test);
            var admission = Commands.literal("admission");
            admission.then(Commands.literal("list").executes(c -> execute(c, (ctx, cycle) -> HardcoreWorldCycle.admission().status())));
            admission.then(Commands.literal("enabled").then(Commands.argument("value", BoolArgumentType.bool())
                .executes(c -> execute(c, (ctx, cycle) -> {
                    if (cycle.locked()) throw new IllegalStateException("Cycle in progress");
                    HardcoreWorldCycle.admission().enabled(BoolArgumentType.getBool(ctx, "value"), ctx.getSource().getServer());
                    return HardcoreWorldCycle.admission().status();
                }))));
            for (String action : List.of("verify", "revoke")) admission.then(Commands.literal(action)
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                .executes(c -> execute(c, (ctx, cycle) -> {
                    if (cycle.locked()) throw new IllegalStateException("Cycle in progress");
                    var player = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player");
                    HardcoreWorldCycle.admission().set(player.getUUID(), action.equals("verify"), ctx.getSource().getServer());
                    return action + ": " + player.getName().getString();
                }))));
            root.then(admission);
            var node = dispatcher.register(root);
            dispatcher.register(Commands.literal("hardcoreworldcycle").requires(s -> s.permissions().hasPermission(Permissions.COMMANDS_OWNER)).redirect(node));
        });
    }
}
