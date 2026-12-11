package com.leafuke.deathrewind.runtime;

import com.leafuke.deathrewind.command.DeathRewindCommand;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

public final class DeathRewindEvents {
    private DeathRewindEvents() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(DeathRewindRuntime::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(DeathRewindRuntime::stop);
        ServerLifecycleEvents.SERVER_STOPPED.register(DeathRewindRuntime::stop);
        ServerTickEvents.END_SERVER_TICK.register(DeathRewindRuntime::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                DeathRewindRuntime.playerJoined(server, handler.player));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                DeathRewindCommand.register(dispatcher));
    }

    static UUID ownerId(MinecraftServer server) {
        var owner = server.getSingleplayerProfile();
        return owner == null ? null : owner.id();
    }
}
