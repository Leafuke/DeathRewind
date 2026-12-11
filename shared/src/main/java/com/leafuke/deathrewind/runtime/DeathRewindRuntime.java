package com.leafuke.deathrewind.runtime;

import com.leafuke.deathrewind.DeathRewind;
import com.leafuke.deathrewind.config.DeathRewindConfigManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class DeathRewindRuntime {
    private static final ScheduledExecutorService WELCOME_SCHEDULER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "deathrewind-welcome");
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicReference<DeathRewindSession> SESSION = new AtomicReference<>();

    private DeathRewindRuntime() {
    }

    public static DeathRewindSession session(MinecraftServer server) {
        var current = SESSION.get();
        return current != null && current.server() == server ? current : null;
    }

    public static boolean isIntegratedOwner(MinecraftServer server, UUID playerId) {
        return !server.isDedicatedServer() && playerId.equals(DeathRewindEvents.ownerId(server));
    }

    static void start(MinecraftServer server) {
        if (server.isDedicatedServer()) {
            return;
        }
        var result = DeathRewindConfigManager.load();
        if (!result.isSuccess()) {
            DeathRewind.LOGGER.error("Death Rewind configuration is invalid: {}", result.error());
            return;
        }
        if (result.config().enabled) {
            SESSION.set(new DeathRewindSession(server, result.config()));
        }
    }

    static void stop(MinecraftServer server) {
        var current = session(server);
        if (current != null && SESSION.compareAndSet(current, null)) {
            current.close();
        }
    }

    static void tick(MinecraftServer server) {
        var current = session(server);
        if (current != null) {
            current.tick();
        }
    }

    static void playerJoined(MinecraftServer server, ServerPlayer player) {
        var current = session(server);
        if (current != null) {
            var playerId = player.getUUID();
            var connection = player.connection;
            WELCOME_SCHEDULER.schedule(() -> server.executeIfPossible(() -> {
                if (session(server) != current) {
                    return;
                }
                var online = server.getPlayerList().getPlayer(playerId);
                if (online != null && online.connection == connection && connection.isAcceptingMessages()
                        && !online.hasDisconnected()) {
                    current.sendStatusWelcome(online);
                }
            }), 2L, TimeUnit.SECONDS);
        }
    }
}
