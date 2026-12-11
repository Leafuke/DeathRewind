package com.leafuke.deathrewind.runtime;

import com.leafuke.deathrewind.command.DeathRewindCommand;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

public final class DeathRewindEvents {
    private DeathRewindEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent event) -> DeathRewindRuntime.start(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> DeathRewindRuntime.stop(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DeathRewindRuntime.stop(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> DeathRewindRuntime.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(DeathRewindEvents::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> DeathRewindCommand.register(event.getDispatcher()));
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
