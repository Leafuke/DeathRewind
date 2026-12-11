package com.leafuke.deathrewind.runtime;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static com.leafuke.deathrewind.runtime.CheckpointTimer.Hold.BACKUP_IN_FLIGHT;
import static com.leafuke.deathrewind.runtime.CheckpointTimer.Hold.MANUAL;
import static com.leafuke.deathrewind.runtime.CheckpointTimer.Hold.OWNER_DEAD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CheckpointTimerTest {
    @Test
    void onlyTheOwnerResolvesTheDeathPause() {
        var owner = UUID.randomUUID();
        var guestOperator = UUID.randomUUID();
        var waitingForRespawn = new HashSet<UUID>();
        waitingForRespawn.add(guestOperator);
        var timer = new CheckpointTimer(1);

        assertFalse(CheckpointTimer.ownerWaitingForRespawn(owner, waitingForRespawn::contains));
        advanceWithoutBackup(timer, 1199, false);

        waitingForRespawn.add(owner);
        boolean ownerDead = CheckpointTimer.ownerWaitingForRespawn(owner, waitingForRespawn::contains);
        assertEquals(List.of(OWNER_DEAD), timer.status(ownerDead).holds());
        advanceWithoutBackup(timer, 20, ownerDead);
        waitingForRespawn.remove(guestOperator);
        assertTrue(CheckpointTimer.ownerWaitingForRespawn(owner, waitingForRespawn::contains));

        waitingForRespawn.remove(owner);
        assertTrue(timer.tick(CheckpointTimer.ownerWaitingForRespawn(owner, waitingForRespawn::contains)));
        assertFalse(CheckpointTimer.ownerWaitingForRespawn(null, waitingForRespawn::contains));
    }

    @Test
    void backupCompletionAndResumeEachReleaseOnlyTheirOwnHold() {
        var timer = new CheckpointTimer(1);
        advanceWithoutBackup(timer, 1199, false);
        assertTrue(timer.tick(false));

        assertTrue(timer.setManuallyPaused(true));
        assertEquals(List.of(MANUAL, OWNER_DEAD, BACKUP_IN_FLIGHT), timer.status(true).holds());
        advanceWithoutBackup(timer, 1300, false);
        timer.backupCompleted();
        assertEquals(List.of(MANUAL), timer.status(false).holds());

        assertTrue(timer.setManuallyPaused(false));
        assertFalse(timer.setManuallyPaused(false));
        assertEquals(List.of(OWNER_DEAD), timer.status(true).holds());
        advanceWithoutBackup(timer, 1300, true);
        advanceWithoutBackup(timer, 1199, false);
        assertTrue(timer.tick(false));
        assertEquals(List.of(BACKUP_IN_FLIGHT), timer.status(false).holds());
    }

    @Test
    void changingIntervalResetsElapsedTicksWithoutLiftingHolds() {
        var timer = new CheckpointTimer(2);
        advanceWithoutBackup(timer, 2150, false);
        assertEquals(1, timer.status(false).elapsedMinutes());
        assertEquals(1, timer.status(false).remainingMinutes());
        timer.setManuallyPaused(true);
        timer.setInterval(1);

        assertEquals(0, timer.status(false).elapsedMinutes());
        assertEquals(1, timer.status(false).remainingMinutes());
        assertEquals(List.of(MANUAL), timer.status(false).holds());
        timer.setManuallyPaused(false);
        advanceWithoutBackup(timer, 1199, false);
        assertTrue(timer.tick(false));
    }

    private static void advanceWithoutBackup(CheckpointTimer timer, int ticks, boolean ownerDead) {
        for (int tick = 0; tick < ticks; tick++) {
            assertFalse(timer.tick(ownerDead));
        }
    }
}
