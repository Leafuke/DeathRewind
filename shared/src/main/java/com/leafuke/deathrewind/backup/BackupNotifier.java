package com.leafuke.deathrewind.backup;

import com.leafuke.deathrewind.DeathRewind;
import com.leafuke.deathrewind.feedback.OperationText;
import com.leafuke.minebackup.api.v2.BackupResult;
import com.leafuke.minebackup.api.v2.OperationFailure;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

public final class BackupNotifier {
    private final MinecraftServer server;
    private final boolean enabled;

    public BackupNotifier(MinecraftServer server, boolean enabled) {
        this.server = server;
        this.enabled = enabled;
    }

    public void completed(BackupResult result, Throwable error) {
        if (error != null || result == null) {
            DeathRewind.LOGGER.warn("Death Rewind checkpoint did not return a result.", error);
            broadcast(Component.translatable("deathrewind.message.backup.failed", OperationText.unavailable()),
                    ChatFormatting.RED);
            return;
        }

        var detail = result.failure().map(OperationText::describe).orElseGet(OperationText::unavailable);
        if (result.failure().map(OperationFailure::code).orElse(null)
                == OperationFailure.Code.CROSS_PROCESS_STATE_UNCERTAIN) {
            DeathRewind.LOGGER.warn("Death Rewind checkpoint result is unconfirmed: {}", result.failure());
            broadcast(Component.translatable("deathrewind.message.backup.unconfirmed"), ChatFormatting.YELLOW);
            return;
        }

        switch (result.outcome()) {
            case CREATED -> broadcast(Component.translatable("deathrewind.message.backup.created"), ChatFormatting.GREEN);
            case COPIED -> broadcast(Component.translatable("deathrewind.message.backup.copied"), ChatFormatting.GREEN);
            case NO_CHANGES -> broadcast(Component.translatable("deathrewind.message.backup.no_changes"), ChatFormatting.GRAY);
            case CANCELLED -> broadcast(Component.translatable("deathrewind.message.backup.cancelled", detail), ChatFormatting.YELLOW);
            case REJECTED -> broadcast(Component.translatable("deathrewind.message.backup.rejected", detail), ChatFormatting.RED);
            case FAILED -> broadcast(Component.translatable("deathrewind.message.backup.failed", detail), ChatFormatting.RED);
        }
        if (result.failure().isPresent()) {
            DeathRewind.LOGGER.warn("Death Rewind checkpoint ended with {}: {}", result.outcome(), result.failure().get());
        } else {
            DeathRewind.LOGGER.info("Death Rewind checkpoint ended with {}: {}", result.outcome(), result.backupId());
        }
    }

    private void broadcast(Component message, ChatFormatting color) {
        if (enabled) {
            server.getPlayerList().broadcastSystemMessage(message.copy().withStyle(color), false);
        }
    }
}
