package com.leafuke.deathrewind.runtime;

import com.leafuke.deathrewind.command.DeathRewindCommand;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

import java.util.UUID;

public final class DeathRewindEvents {
    private DeathRewindEvents() {
    }

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener((ServerStartingEvent event) -> DeathRewindRuntime.start(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> DeathRewindRuntime.stop(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DeathRewindRuntime.stop(event.getServer()));
        MinecraftForge.EVENT_BUS.addListener(DeathRewindEvents::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(DeathRewindEvents::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> DeathRewindCommand.register(event.getDispatcher()));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            DeathRewindRuntime.tick(event.getServer());
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
            DeathRewindRuntime.playerJoined(player.getServer(), player);
        }
    }

    static UUID ownerId(MinecraftServer server) {
        var owner = server.getSingleplayerProfile();
        return owner == null ? null : owner.getId();
    }
}
