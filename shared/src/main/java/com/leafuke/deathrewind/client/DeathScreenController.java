package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.DeathRewind;
import com.leafuke.deathrewind.feedback.OperationText;
import com.leafuke.deathrewind.runtime.DeathRewindRuntime;
import com.leafuke.deathrewind.runtime.DeathRewindSession;
import com.leafuke.minebackup.api.v2.MineBackupApi;
import com.leafuke.minebackup.api.v2.OperationFailure;
import com.leafuke.minebackup.api.v2.RuntimeEnvironment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;

public final class DeathScreenController {
    private static final RewindRequests REQUESTS = new RewindRequests();

    private DeathScreenController() {
    }

    public static void clientTick(Minecraft client) {
        var origin = origin(client);
        REQUESTS.updateOrigin(origin);
        var death = death(client, origin);
        if (death == null) {
            REQUESTS.closeDeath();
        } else {
            REQUESTS.show(death);
        }
        REQUESTS.tick();
    }

    public static boolean isSupported() {
        return origin(Minecraft.getInstance()) != null;
    }

    public static Controls controls(DeathScreen screen) {
        var current = currentDeath(Minecraft.getInstance(), screen);
        if (current == null) {
            return new Controls(false, false, false, OperationText.unavailable());
        }
        REQUESTS.show(current);
        boolean canSubmit = REQUESTS.canSubmit();
        var unavailable = canSubmit ? unavailable(MineBackupApi.getInstance()) : null;
        boolean canRewind = canSubmit && unavailable == null;
        boolean checkMode = REQUESTS.hasOperationToCheck();
        boolean force = ((DeathRewindSession) current.origin().session()).forceDeathRewind();
        var notice = REQUESTS.notice();
        Component hint = null;
        if (notice != null) {
            hint = tooltip(notice);
        } else if (REQUESTS.waiting()) {
            hint = Component.translatable("deathrewind.message.restore.waiting");
        } else if (unavailable != null) {
            hint = OperationText.describe(unavailable);
        }
        return new Controls(checkMode ? REQUESTS.canCheck() : canRewind, checkMode,
                force && REQUESTS.shouldLockVanilla(canRewind), hint);
    }

    public static void requestRewind(DeathScreen screen) {
        var client = Minecraft.getInstance();
        var current = currentDeath(client, screen);
        if (current == null) {
            return;
        }
        REQUESTS.show(current);
        if (REQUESTS.hasOperationToCheck()) {
            REQUESTS.check();
            return;
        }
        if (!REQUESTS.canSubmit()) {
            return;
        }
        var api = MineBackupApi.getInstance();
        var unavailable = unavailable(api);
        if (unavailable != null) {
            sendRejection(client, current, REQUESTS.reject(unavailable));
            return;
        }
        REQUESTS.submit(api, client::execute, notice -> sendRejection(client, current, notice));
    }

    private static RewindRequests.Origin origin(Minecraft client) {
        var server = client.getSingleplayerServer();
        var session = DeathRewindRuntime.session(server);
        var connection = client.getConnection();
        if (session == null || client.level == null || client.player == null || connection == null
                || !connection.isAcceptingMessages() || !session.isOwner(client.player.getUUID())) {
            return null;
        }
        return new RewindRequests.Origin(server, session, connection);
    }

    private static RewindRequests.Death currentDeath(Minecraft client, DeathScreen screen) {
        return DeathRewindClient.isCurrentScreen(client, screen) ? death(client, origin(client)) : null;
    }

    private static RewindRequests.Death death(Minecraft client, RewindRequests.Origin origin) {
        if (origin == null || !client.player.isDeadOrDying() || client.player.isSpectator()) {
            return null;
        }
        return new RewindRequests.Death(origin, client.player);
    }

    private static OperationFailure unavailable(MineBackupApi api) {
        try {
            var status = api.runtimeStatus();
            if (status.environment() != RuntimeEnvironment.INTEGRATED || !status.currentWorldAvailable()) {
                return new OperationFailure(OperationFailure.Code.NO_ACTIVE_SERVER, "");
            }
            if (status.activeOperation().isPresent()) {
                return new OperationFailure(OperationFailure.Code.BUSY, "");
            }
            return null;
        } catch (RuntimeException error) {
            DeathRewind.LOGGER.debug("Could not query MineBackup's runtime status.", error);
            return new OperationFailure(OperationFailure.Code.COMMUNICATION_ERROR, "");
        }
    }

    private static void sendRejection(Minecraft client, RewindRequests.Death current, RewindRequests.Notice notice) {
        if (notice.outcome() == RewindRequests.Outcome.REJECTED && current.matches(death(client, origin(client)))) {
            client.player.sendSystemMessage(tooltip(notice).copy().withStyle(ChatFormatting.RED));
        }
    }

    private static Component tooltip(RewindRequests.Notice notice) {
        var detail = notice.failure() == null ? OperationText.unavailable() : OperationText.describeRewind(notice.failure());
        return switch (notice.outcome()) {
            case REJECTED -> Component.translatable("deathrewind.message.restore.rejected", detail);
            case FAILED -> Component.translatable("deathrewind.message.restore.failed", notice.failure() != null ? detail
                    : OperationText.describe(new OperationFailure(OperationFailure.Code.RESTORE_FAILED, "")));
            case CANCELLED -> Component.translatable("deathrewind.message.restore.cancelled");
            case UNCONFIRMED -> notice.operationId() == null
                    ? Component.translatable("deathrewind.message.restore.unconfirmed_generic")
                    : Component.translatable("deathrewind.message.restore.unconfirmed", notice.operationId().toString());
            case RESTORED -> Component.translatable("deathrewind.message.restore.succeeded");
            case REJOIN_FAILED -> Component.translatable("deathrewind.message.restore.rejoin_failed");
            case HANDED_OFF -> Component.translatable("deathrewind.message.restore.handed_off");
        };
    }

    public record Controls(boolean canPress, boolean checkMode, boolean lockVanilla, Component tooltip) {
    }
}
