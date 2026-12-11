package com.leafuke.deathrewind.runtime;

import com.leafuke.deathrewind.DeathRewind;
import com.leafuke.deathrewind.backup.BackupNotifier;
import com.leafuke.deathrewind.backup.PeriodicBackupStrategy;
import com.leafuke.deathrewind.command.DeathRewindCommand;
import com.leafuke.deathrewind.config.DeathRewindConfig;
import com.leafuke.minebackup.api.v2.BackupResult;
import com.leafuke.minebackup.api.v2.OperationHandle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class DeathRewindSession {
    private final MinecraftServer server;
    private final UUID ownerId;
    private final boolean forceDeathRewind;
    private final PeriodicBackupStrategy strategy;
    private final BackupNotifier notifier;
    private final CheckpointTimer timer;

    private OperationHandle<BackupResult> activeBackup;

    DeathRewindSession(MinecraftServer server, DeathRewindConfig config) {
        this.server = server;
        this.ownerId = DeathRewindEvents.ownerId(server);
        this.forceDeathRewind = config.forceDeathRewind;
        this.strategy = new PeriodicBackupStrategy(config.backup);
        this.notifier = new BackupNotifier(server, config.showBackupInfo);
        this.timer = new CheckpointTimer(config.intervalMinutes);
        DeathRewind.LOGGER.info("Death Rewind checkpoints enabled every {} minutes for '{}'.",
                config.intervalMinutes, server.getWorldData().getLevelName());
    }

    MinecraftServer server() {
        return server;
    }

    public boolean isOwner(UUID playerId) {
        return playerId.equals(ownerId);
    }

    public boolean forceDeathRewind() {
        return forceDeathRewind;
    }

    void tick() {
        if (timer.tick(ownerWaitingForRespawn())) {
            submitBackup();
        }
    }

    private boolean ownerWaitingForRespawn() {
        return CheckpointTimer.ownerWaitingForRespawn(ownerId, id -> {
            var player = server.getPlayerList().getPlayer(id);
            return player != null && !player.hasDisconnected() && player.connection.isAcceptingMessages()
                    && !player.isSpectator() && player.isDeadOrDying();
        });
    }

    public boolean pause() {
        return timer.setManuallyPaused(true);
    }

    public boolean resume() {
        return timer.setManuallyPaused(false);
    }

    public void setInterval(int minutes) {
        timer.setInterval(minutes);
    }

    public Component statusMessage() {
        return statusMessage(timer.status(ownerWaitingForRespawn()));
    }

    private static MutableComponent statusMessage(CheckpointTimer.Status status) {
        MutableComponent reason = Component.empty();
        if (status.holds().isEmpty()) {
            reason.append(Component.translatable("deathrewind.status.active"));
        } else {
            for (var hold : status.holds()) {
                if (!reason.getSiblings().isEmpty()) {
                    reason.append(Component.translatable("deathrewind.status.reason_separator"));
                }
                reason.append(Component.translatable(hold.translationKey));
            }
        }
        return Component.translatable("deathrewind.command.status.info", reason,
                status.intervalMinutes(), status.elapsedMinutes(), status.remainingMinutes());
    }

    void sendStatusWelcome(ServerPlayer player) {
        var status = timer.status(ownerWaitingForRespawn());
        var message = statusMessage(status);
        if (DeathRewindCommand.canUseCommand(player.createCommandSourceStack())) {
            DeathRewindCommand.appendWelcomeControls(message, status.holds().contains(CheckpointTimer.Hold.MANUAL));
        }
        player.sendSystemMessage(message);
    }

    private void submitBackup() {
        try {
            var handle = strategy.submit();
            activeBackup = handle;
            handle.completion().whenComplete((result, error) ->
                    server.executeIfPossible(() -> finishBackup(handle, result, error)));
        } catch (RuntimeException error) {
            activeBackup = null;
            timer.backupCompleted();
            notifier.completed(null, error);
        }
    }

    private void finishBackup(OperationHandle<BackupResult> handle, BackupResult result, Throwable error) {
        if (DeathRewindRuntime.session(server) == this && activeBackup == handle) {
            activeBackup = null;
            timer.backupCompleted();
            notifier.completed(result, error);
        }
    }

    void close() {
        activeBackup = null;
    }
}
