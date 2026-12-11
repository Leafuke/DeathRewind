package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.client.RewindRequests.Outcome;
import com.leafuke.minebackup.api.v2.BackupCatalogRequest;
import com.leafuke.minebackup.api.v2.BackupCatalogResult;
import com.leafuke.minebackup.api.v2.BackupRequest;
import com.leafuke.minebackup.api.v2.BackupResult;
import com.leafuke.minebackup.api.v2.FeedbackPolicy;
import com.leafuke.minebackup.api.v2.LinkedOperationStatus;
import com.leafuke.minebackup.api.v2.MineBackupApi;
import com.leafuke.minebackup.api.v2.OperationFailure;
import com.leafuke.minebackup.api.v2.OperationHandle;
import com.leafuke.minebackup.api.v2.OperationPhase;
import com.leafuke.minebackup.api.v2.RestoreExecutionPolicy;
import com.leafuke.minebackup.api.v2.RestoreRequest;
import com.leafuke.minebackup.api.v2.RestoreResult;
import com.leafuke.minebackup.api.v2.RuntimeStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RewindRequestsTest {
    private final RewindRequests requests = new RewindRequests();
    private final ControlledApi api = new ControlledApi();
    private final ArrayDeque<Runnable> clientTasks = new ArrayDeque<>();
    private final List<RewindRequests.Notice> notices = new ArrayList<>();
    private final RewindRequests.Origin origin = new RewindRequests.Origin(new Object(), new Object(), new Object());
    private final RewindRequests.Death death = new RewindRequests.Death(origin, new Object());

    @Test
    void submitsLatestWithDefaultFeedbackAndUnlocksSameDeathAfterRejectionAndResize() {
        requests.show(death);
        assertTrue(requests.shouldLockVanilla(true));
        api.nextPhase = OperationPhase.REJECTED;
        submit();
        submit();

        assertEquals(1, api.writes.size());
        var write = api.writes.getFirst();
        assertEquals("deathrewind:death_screen", write.callerId());
        assertTrue(write.backupId().isEmpty());
        assertEquals(RestoreExecutionPolicy.IMMEDIATE, write.executionPolicy());
        assertEquals(FeedbackPolicy.DEFAULT, write.presentation().feedbackPolicy());
        var busy = new OperationFailure(OperationFailure.Code.BUSY, "busy");
        api.lastHandle.completion().complete(result(RestoreResult.Outcome.REJECTED, busy));
        assertTrue(requests.waiting());
        assertTrue(notices.isEmpty());
        runClientTasks();

        assertEquals(Outcome.REJECTED, requests.notice().outcome());
        assertEquals(busy, requests.notice().failure());
        assertTrue(requests.canSubmit());
        // A rebuilt or replaced screen presents the same player and death cycle.
        requests.show(new RewindRequests.Death(origin, death.player()));
        assertFalse(requests.shouldLockVanilla(true));
    }

    @Test
    void aLateResultFromAnOldConnectionCannotUnlockOrFinishTheNewDeath() {
        requests.show(death);
        submit();
        var originalHandle = api.lastHandle;

        var nextOrigin = new RewindRequests.Origin(origin.server(), origin.session(), new Object());
        requests.show(new RewindRequests.Death(nextOrigin, new Object()));
        submit();
        var nextHandle = api.lastHandle;
        originalHandle.completion().complete(result(RestoreResult.Outcome.FAILED,
                new OperationFailure(OperationFailure.Code.RESTORE_FAILED, "old world")));
        runClientTasks();

        assertTrue(notices.isEmpty());
        assertTrue(requests.waiting());
        assertTrue(requests.shouldLockVanilla(false));
        nextHandle.completion().complete(result(RestoreResult.Outcome.RESTORED_REJOIN_FAILED,
                new OperationFailure(OperationFailure.Code.REJOIN_FAILED, "rejoin_failed")));
        runClientTasks();
        assertEquals(Outcome.REJOIN_FAILED, requests.notice().outcome());
        assertFalse(requests.canSubmit());
        assertFalse(requests.shouldLockVanilla(false));
    }

    @Test
    void respawnStartsANewDeathEvenIfMinecraftReusesThePlayerObject() {
        requests.show(death);
        submit();
        var originalHandle = api.lastHandle;
        requests.closeDeath();
        requests.show(death);
        assertFalse(requests.canSubmit());
        assertFalse(requests.shouldLockVanilla(false));

        originalHandle.completion().complete(result(RestoreResult.Outcome.FAILED,
                new OperationFailure(OperationFailure.Code.RESTORE_FAILED, "previous death")));
        runClientTasks();

        assertTrue(notices.isEmpty());
        assertTrue(requests.canSubmit());
        assertTrue(requests.shouldLockVanilla(true));
    }

    @Test
    void unavailableLatestBackupUnlocksTheDeathWithoutObservingAnUnsubmittedRestore() {
        requests.show(death);
        submit();
        var unavailable = new OperationFailure(OperationFailure.Code.BACKEND_REJECTED, "stale_ref");
        api.lastHandle.completion().complete(result(RestoreResult.Outcome.FAILED, unavailable));
        runClientTasks();

        assertEquals(Outcome.FAILED, requests.notice().outcome());
        assertEquals(unavailable, requests.notice().failure());
        assertFalse(requests.shouldLockVanilla(true));
        assertEquals(0, api.observationCalls);
        assertEquals(1, api.writes.size());
    }

    @Test
    void unconfirmedCompletionReadsOriginalIdsAndNeverResubmits() {
        requests.show(death);
        var originalDomain = api.domain;
        submit();
        var operationId = api.lastHandle.id();
        api.domain = UUID.randomUUID();
        api.lastHandle.completion().completeExceptionally(new IllegalStateException("transport interrupted"));
        assertNull(api.observedOperation);
        runClientTasks();

        assertEquals(originalDomain, api.observedDomain);
        assertEquals(operationId, api.observedOperation);
        assertEquals(Outcome.UNCONFIRMED, requests.notice().outcome());
        assertFalse(requests.shouldLockVanilla(false));
        assertFalse(requests.canSubmit());
        submit();
        assertEquals(1, api.writes.size());

        api.observation.complete(receipt(originalDomain, operationId, "succeeded", "committed", "eligible", "openFailed"));
        assertEquals(Outcome.UNCONFIRMED, requests.notice().outcome());
        runClientTasks();
        assertEquals(Outcome.REJOIN_FAILED, requests.notice().outcome());
        assertFalse(requests.canSubmit());
        assertEquals(1, api.writes.size());
    }

    @Test
    void unrelatedOrStillWaitingObservationDoesNotResolveUncertainty() {
        requests.show(death);
        submit();
        api.lastHandle.completion().complete(result(RestoreResult.Outcome.FAILED,
                new OperationFailure(OperationFailure.Code.CROSS_PROCESS_STATE_UNCERTAIN, "result_unknown")));
        runClientTasks();
        api.observation.complete(receipt(api.domain, UUID.randomUUID(), "failed", "untouched", "notRequested", null));
        runClientTasks();

        assertEquals(Outcome.UNCONFIRMED, requests.notice().outcome());
        assertFalse(requests.canSubmit());

        requests.updateOrigin(null);
        var reopened = new RewindRequests.Origin(new Object(), new Object(), new Object());
        requests.show(new RewindRequests.Death(reopened, new Object()));
        api.observation = new CompletableFuture<>();
        submit();
        api.lastHandle.completion().complete(null);
        runClientTasks();
        api.observation.complete(receipt(api.domain, api.lastHandle.id(), "succeeded", "committed", "eligible", "waiting"));
        runClientTasks();

        assertEquals(Outcome.UNCONFIRMED, requests.notice().outcome());
        assertFalse(requests.canSubmit());
        assertEquals(2, api.writes.size());
    }

    @Test
    void runningReceiptIsCheckedAgainAndOnlyTheOriginalIdsAreUsed() {
        requests.show(death);
        submit();
        var domain = api.domain;
        var operation = api.lastHandle.id();
        api.lastHandle.completion().complete(null);
        runClientTasks();
        advanceTicks(120);
        assertEquals(1, api.observationCalls);
        assertFalse(requests.check());
        api.observation.complete(receipt(domain, operation, "succeeded", "committed", "eligible", "waiting"));
        runClientTasks();
        api.observation = new CompletableFuture<>();
        api.domain = UUID.randomUUID();

        advanceTicks(39);
        assertEquals(1, api.observationCalls);
        advanceTicks(1);
        assertEquals(2, api.observationCalls);
        assertEquals(domain, api.observedDomain);
        assertEquals(operation, api.observedOperation);
        api.observation.complete(receipt(domain, operation, "failed", "rolledBack", "notRequested", null));
        runClientTasks();

        assertEquals(Outcome.FAILED, requests.notice().outcome());
        assertTrue(requests.canSubmit());
        assertEquals(1, api.writes.size());
    }

    @Test
    void manualCheckCanResolveUncertaintyAfterBoundedAutomaticChecks() {
        requests.show(death);
        submit();
        var operation = api.lastHandle.id();
        api.lastHandle.completion().complete(null);
        runClientTasks();
        for (int automaticAttempts = 1; automaticAttempts <= 4; automaticAttempts++) {
            assertEquals(automaticAttempts, api.observationCalls);
            api.observation.completeExceptionally(new IllegalStateException("link offline"));
            runClientTasks();
            api.observation = new CompletableFuture<>();
            advanceTicks(40);
        }
        advanceTicks(400);
        assertEquals(4, api.observationCalls);
        assertFalse(requests.canSubmit());
        assertTrue(requests.canCheck());
        assertTrue(requests.check());
        assertFalse(requests.check());
        api.observation.complete(receipt(api.domain, operation, "succeeded", "committed", "eligible", "opened"));
        runClientTasks();

        assertEquals(Outcome.RESTORED, requests.notice().outcome());
        assertEquals(5, api.observationCalls);
        assertEquals(1, api.writes.size());
        assertFalse(requests.canCheck());
    }

    @Test
    void aKnownFailureFromTheReadOnlyReceiptAllowsOnlyAnExplicitNewClick() {
        requests.show(death);
        submit();
        var operationId = api.lastHandle.id();
        api.lastHandle.completion().complete(result(RestoreResult.Outcome.FAILED,
                new OperationFailure(OperationFailure.Code.RESPONSE_TIMEOUT, "response_timeout")));
        runClientTasks();
        api.observation.complete(receipt(api.domain, operationId, "failed", "rolledBack", "notRequested", null));
        runClientTasks();

        assertEquals(Outcome.FAILED, requests.notice().outcome());
        assertEquals(1, api.writes.size());
        assertTrue(requests.canSubmit());
        submit();
        assertEquals(2, api.writes.size());
        assertFalse(requests.shouldLockVanilla(false));
    }

    private void submit() {
        requests.submit(api, clientTasks::addLast, notices::add);
    }

    private void runClientTasks() {
        while (!clientTasks.isEmpty()) {
            clientTasks.removeFirst().run();
        }
    }

    private void advanceTicks(int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            requests.tick();
        }
    }

    private static RestoreResult result(RestoreResult.Outcome outcome, OperationFailure failure) {
        return new RestoreResult(outcome, Optional.empty(), Optional.of(failure));
    }

    private static LinkedOperationStatus receipt(UUID domain, UUID operation, String outcome, String disk,
                                                 String reopen, String followUp) {
        return new LinkedOperationStatus(domain, operation, Optional.of(new LinkedOperationStatus.Snapshot(
                "restore", "world", 4L, "finished", Optional.of(outcome), Optional.of(disk), false,
                Optional.of(reopen), Optional.ofNullable(followUp))), Optional.empty());
    }

    private record ControlledHandle(UUID id, OperationPhase phase, CompletableFuture<RestoreResult> completion)
            implements OperationHandle<RestoreResult> {
        @Override
        public String callerId() {
            return "deathrewind:death_screen";
        }
    }

    private static final class ControlledApi implements MineBackupApi {
        private UUID domain = UUID.randomUUID();
        private final List<RestoreRequest> writes = new ArrayList<>();
        private OperationPhase nextPhase = OperationPhase.SUBMITTING;
        private ControlledHandle lastHandle;
        private CompletableFuture<LinkedOperationStatus> observation = new CompletableFuture<>();
        private UUID observedDomain;
        private UUID observedOperation;
        private int observationCalls;

        @Override
        public int apiVersion() {
            return API_VERSION;
        }

        @Override
        public Optional<UUID> linkedDomainId() {
            return Optional.of(domain);
        }

        @Override
        public CompletionStage<LinkedOperationStatus> observeOperation(UUID domainId, UUID operationId) {
            observationCalls++;
            observedDomain = domainId;
            observedOperation = operationId;
            return observation;
        }

        @Override
        public OperationHandle<RestoreResult> restoreCurrent(RestoreRequest request) {
            writes.add(request);
            lastHandle = new ControlledHandle(UUID.randomUUID(), nextPhase, new CompletableFuture<>());
            return lastHandle;
        }

        @Override
        public OperationHandle<BackupResult> backupCurrent(BackupRequest request) {
            throw new AssertionError("Unexpected checkpoint");
        }

        @Override
        public CompletionStage<BackupCatalogResult> listCurrentBackups(BackupCatalogRequest request) {
            throw new AssertionError("Unexpected catalog request");
        }

        @Override
        public RuntimeStatus runtimeStatus() {
            throw new AssertionError("The screen checks availability before it submits");
        }
    }
}
