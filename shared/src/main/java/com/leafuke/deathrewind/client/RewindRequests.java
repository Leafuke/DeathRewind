package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.DeathRewind;
import com.leafuke.minebackup.api.v2.LinkedOperationStatus;
import com.leafuke.minebackup.api.v2.MineBackupApi;
import com.leafuke.minebackup.api.v2.OperationFailure;
import com.leafuke.minebackup.api.v2.OperationPhase;
import com.leafuke.minebackup.api.v2.RestoreRequest;
import com.leafuke.minebackup.api.v2.RestoreResult;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Client-thread state. A widget rebuild keeps the same death and never starts another operation. */
final class RewindRequests {
    private static final long OBSERVATION_INTERVAL_TICKS = 40;
    private static final int AUTOMATIC_OBSERVATIONS = 4;

    private Death death;
    private Attempt pending;
    private Notice notice;
    private boolean vanillaUnlocked;
    private long deathSequence;
    private long clientTicks;

    record Origin(Object server, Object session, Object connection) {
        boolean matches(Origin other) {
            return other != null && server == other.server && session == other.session && connection == other.connection;
        }
    }

    record Death(Origin origin, Object player) {
        boolean matches(Death other) {
            return other != null && origin.matches(other.origin) && player == other.player;
        }
    }

    enum Outcome {
        REJECTED, FAILED, CANCELLED, UNCONFIRMED, RESTORED, REJOIN_FAILED, HANDED_OFF;

        boolean restoredOrHandedOff() {
            return this == RESTORED || this == REJOIN_FAILED || this == HANDED_OFF;
        }
    }

    record Notice(Outcome outcome, OperationFailure failure, UUID operationId) {
    }

    private static final class Attempt {
        final Origin origin;
        final long deathSequence;
        final MineBackupApi api;
        final Executor clientThread;
        final Consumer<Notice> onNotice;
        UUID domainId;
        UUID operationId;
        boolean unconfirmed;
        boolean observing;
        int automaticObservations = AUTOMATIC_OBSERVATIONS;
        long nextObservationTick;

        Attempt(Origin origin, long deathSequence, MineBackupApi api, Executor clientThread, Consumer<Notice> onNotice) {
            this.origin = origin;
            this.deathSequence = deathSequence;
            this.api = api;
            this.clientThread = clientThread;
            this.onNotice = onNotice;
        }
    }

    void updateOrigin(Origin origin) {
        if (pending != null && !pending.origin.matches(origin)) {
            pending = null;
        }
        if (death != null && !death.origin().matches(origin)) {
            closeDeath();
        }
    }

    void show(Death current) {
        updateOrigin(current.origin());
        if (!current.matches(death)) {
            closeDeath();
            death = current;
            deathSequence++;
        }
    }

    void closeDeath() {
        death = null;
        notice = null;
        vanillaUnlocked = false;
    }

    boolean canSubmit() {
        return death != null && pending == null && (notice == null || !notice.outcome().restoredOrHandedOff());
    }

    boolean waiting() {
        return pending != null;
    }

    boolean hasOperationToCheck() {
        return pending != null && pending.unconfirmed && pending.domainId != null && pending.operationId != null;
    }

    boolean canCheck() {
        return hasOperationToCheck() && !pending.observing && clientTicks >= pending.nextObservationTick;
    }

    void tick() {
        clientTicks++;
        if (canCheck() && pending.automaticObservations > 0) {
            observeAutomatically(pending);
        }
    }

    boolean check() {
        if (!canCheck()) {
            return false;
        }
        observe(pending);
        return true;
    }

    boolean shouldLockVanilla(boolean canRewind) {
        return !vanillaUnlocked && (canRewind || pending != null && !pending.unconfirmed && owns(pending));
    }

    Notice notice() {
        if (pending != null && pending.unconfirmed) {
            return new Notice(Outcome.UNCONFIRMED, null, pending.operationId);
        }
        return notice;
    }

    Notice reject(OperationFailure failure) {
        vanillaUnlocked = true;
        notice = new Notice(Outcome.REJECTED, failure, null);
        return notice;
    }

    void submit(MineBackupApi api, Executor clientThread, Consumer<Notice> onNotice) {
        if (!canSubmit()) {
            return;
        }

        var attempt = new Attempt(death.origin(), deathSequence, api, clientThread, onNotice);
        pending = attempt;
        notice = null;
        try {
            attempt.domainId = api.linkedDomainId().orElse(null);
        } catch (RuntimeException error) {
            DeathRewind.LOGGER.warn("Could not capture the linked domain for Death Rewind.", error);
            finish(attempt, Outcome.REJECTED, null);
            return;
        }

        try {
            var handle = api.restoreCurrent(RestoreRequest.latest("deathrewind:death_screen").immediate());
            attempt.operationId = handle.id();
            boolean rejected = handle.phase() == OperationPhase.REJECTED;
            handle.completion().whenComplete((result, error) -> clientThread.execute(() ->
                    complete(attempt, rejected, result, error)));
        } catch (RuntimeException error) {
            complete(attempt, false, null, error);
        }
    }

    private void complete(Attempt attempt, boolean rejected, RestoreResult result, Throwable error) {
        if (error != null) {
            DeathRewind.LOGGER.warn("Death Rewind could not obtain the receipt for {}.", attempt.operationId, error);
        }
        var failure = result == null ? null : result.failure().orElse(null);
        Outcome outcome = rejected ? Outcome.REJECTED : handleOutcome(result, failure);
        finish(attempt, outcome, failure);
        if (outcome == Outcome.UNCONFIRMED && attempt.domainId != null && attempt.operationId != null) {
            observeAutomatically(attempt);
        }
    }

    private static Outcome handleOutcome(RestoreResult result, OperationFailure failure) {
        if (result == null) {
            return Outcome.UNCONFIRMED;
        }
        return switch (result.outcome()) {
            case RESTORED -> Outcome.RESTORED;
            case RESTORED_REJOIN_FAILED -> Outcome.REJOIN_FAILED;
            case RESTART_HANDOFF_ACCEPTED -> Outcome.HANDED_OFF;
            case CANCELLED -> Outcome.CANCELLED;
            case REJECTED -> Outcome.REJECTED;
            case FAILED -> isUnconfirmed(failure) ? Outcome.UNCONFIRMED : Outcome.FAILED;
        };
    }

    private static boolean isUnconfirmed(OperationFailure failure) {
        if (failure == null) {
            return true;
        }
        return switch (failure.code()) {
            case CROSS_PROCESS_STATE_UNCERTAIN, RESPONSE_TIMEOUT, CONNECTION_CLOSED, CLIENT_CLOSED,
                    SERVER_STOPPED, PROTOCOL_ERROR -> true;
            default -> false;
        };
    }

    private void observeAutomatically(Attempt attempt) {
        attempt.automaticObservations--;
        observe(attempt);
    }

    private void observe(Attempt attempt) {
        attempt.observing = true;
        try {
            attempt.api.observeOperation(attempt.domainId, attempt.operationId).whenComplete((status, error) ->
                    attempt.clientThread.execute(() -> observationCompleted(attempt, status, error)));
        } catch (RuntimeException error) {
            observationCompleted(attempt, null, error);
        }
    }

    private void observationCompleted(Attempt attempt, LinkedOperationStatus status, Throwable error) {
        attempt.observing = false;
        attempt.nextObservationTick = clientTicks + OBSERVATION_INTERVAL_TICKS;
        if (error != null) {
            DeathRewind.LOGGER.debug("Could not check Death Rewind operation {}.", attempt.operationId, error);
            return;
        }
        Outcome observed = observedOutcome(attempt, status);
        if (observed != Outcome.UNCONFIRMED) {
            finish(attempt, observed, null);
        }
    }

    private static Outcome observedOutcome(Attempt attempt, LinkedOperationStatus status) {
        if (status == null || !attempt.domainId.equals(status.domainId()) || !attempt.operationId.equals(status.operationId())
                || status.failure().isPresent() || status.snapshot().isEmpty()) {
            return Outcome.UNCONFIRMED;
        }
        var receipt = status.snapshot().get();
        String disk = receipt.disk().orElse("unknown");
        if (!"restore".equals(receipt.kind()) || !"finished".equals(receipt.state())
                || receipt.recoveryPending() || "unknown".equals(disk)) {
            return Outcome.UNCONFIRMED;
        }
        String followUp = receipt.followUp().orElse("");
        if ("waiting".equals(followUp) || ("eligible".equals(receipt.reopen().orElse("")) && followUp.isEmpty())) {
            return Outcome.UNCONFIRMED;
        }
        return switch (receipt.outcome().orElse("")) {
            case "succeeded" -> !"committed".equals(disk) ? Outcome.UNCONFIRMED : switch (followUp) {
                case "openFailed", "abandoned", "unconfirmed" -> Outcome.REJOIN_FAILED;
                case "opened", "" -> Outcome.RESTORED;
                default -> Outcome.UNCONFIRMED;
            };
            case "failed" -> untouchedOrRolledBack(disk) ? Outcome.FAILED : Outcome.UNCONFIRMED;
            case "cancelled" -> untouchedOrRolledBack(disk) ? Outcome.CANCELLED : Outcome.UNCONFIRMED;
            default -> Outcome.UNCONFIRMED;
        };
    }

    private static boolean untouchedOrRolledBack(String disk) {
        return "untouched".equals(disk) || "rolledBack".equals(disk);
    }

    private boolean owns(Attempt attempt) {
        return death != null && deathSequence == attempt.deathSequence;
    }

    private void finish(Attempt attempt, Outcome outcome, OperationFailure failure) {
        if (outcome == Outcome.UNCONFIRMED || failure != null) {
            DeathRewind.LOGGER.warn("Death Rewind operation {} ended with {}: {}", attempt.operationId, outcome, failure);
        } else {
            DeathRewind.LOGGER.info("Death Rewind operation {} ended with {}", attempt.operationId, outcome);
        }
        if (pending != attempt) {
            return;
        }
        attempt.unconfirmed = outcome == Outcome.UNCONFIRMED;
        if (!attempt.unconfirmed) {
            pending = null;
        }
        if (owns(attempt)) {
            vanillaUnlocked = true;
            notice = new Notice(outcome, failure, attempt.operationId);
            attempt.onNotice.accept(notice);
        }
    }
}
