package dev.hwc;

import dev.hwc.config.HwcConfig;
import dev.hwc.command.HwcCommands;
import dev.hwc.platform.mc262.CycleController;
import dev.hwc.state.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import org.slf4j.LoggerFactory;

public final class HardcoreWorldCycle implements DedicatedServerModInitializer {
    private static volatile CycleController cycle;
    private static dev.hwc.discord.DiscordBridge discord;
    public static dev.hwc.discord.DiscordBridge discord() { return discord; }
    public static void discordNotice(boolean invitation, String title, String text, int color) {
        if (discord != null) discord.notice(invitation, title, text, color);
    }
    private static dev.hwc.platform.mc262.Admission admission;
    public static dev.hwc.platform.mc262.Admission admission() { return admission; }
    public static CycleController cycle() { return cycle; }
    @Override public void onInitializeServer() {
        var log = LoggerFactory.getLogger("hardcore-world-cycle");
        var directory = FabricLoader.getInstance().getConfigDir().resolve("hardcore-world-cycle");
        HwcCommands.register();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                admission = new dev.hwc.platform.mc262.Admission(directory);
                HwcConfig config;
                try { config = new JsonStore<>(directory.resolve("config.json"), HwcConfig.class).loadOrCreate(HwcConfig.defaults()); }
                catch (java.io.IOException invalid) {
                    log.error("[HWC] Invalid config; using safe defaults for this session, original file retained", invalid);
                    config = HwcConfig.defaults();
                }
                var legacy = java.nio.file.Files.exists(directory.resolve("cycle.json")) ? RunState.initial()
                        : new JsonStore<>(directory.resolve("state.json"), RunState.class).loadOrCreate(RunState.initial());
                cycle = new CycleController(server, directory, config, legacy.worldNumber(), log);
                cycle.start();
                try { discord = new dev.hwc.discord.DiscordBridge(server, directory); }
                catch (Exception | LinkageError error) { log.error("[HWC] Discord disabled; gameplay continues", error); }
            } catch (Exception error) { throw new IllegalStateException("[HWC] Startup failed; original worlds retained", error); }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> { if (cycle != null) cycle.tick(); if (admission != null) for (var p : server.getPlayerList().getPlayers()) admission.apply(p);
            if (discord != null) try { discord.tick(); } catch (Exception | LinkageError e) {
                log.error("[HWC] Discord bridge stopped after error; gameplay continues", e); discord.close(); discord = null;
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> { if (cycle != null) cycle.joined(handler.player); });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { if (cycle != null) cycle.left(handler.player); });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(entity instanceof net.minecraft.server.level.ServerPlayer p) || ((cycle == null || !cycle.locked()) && (admission == null || !admission.protectedGuest(p.getUUID()))));
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!(player instanceof net.minecraft.server.level.ServerPlayer donor)
                    || !(entity instanceof net.minecraft.server.level.ServerPlayer guest) || admission == null)
                return net.minecraft.world.InteractionResult.PASS;
            var stack = donor.getItemInHand(hand);
            if (!stack.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) || !admission.protectedGuest(guest.getUUID()))
                return net.minecraft.world.InteractionResult.PASS;
            if (cycle == null || cycle.locked() || !admission.verified(donor.getUUID())
                    || donor.gameMode() != net.minecraft.world.level.GameType.SURVIVAL)
                return net.minecraft.world.InteractionResult.FAIL;
            try {
                admission.set(guest.getUUID(), true, donor.level().getServer());
                stack.shrink(1);
                guest.sendSystemMessage(net.minecraft.network.chat.Component.literal("Hardcore unlocked by " + donor.getName().getString()));
                donor.sendSystemMessage(net.minecraft.network.chat.Component.literal("Hardcore admission granted; one totem consumed."));
                return net.minecraft.world.InteractionResult.SUCCESS;
            } catch (java.io.IOException e) {
                log.error("[HWC] Cannot persist admission", e);
                return net.minecraft.world.InteractionResult.FAIL;
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { if (cycle != null) cycle.close(); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { cycle = null; admission = null; if (discord != null) discord.close(); discord = null; });
    }
}
