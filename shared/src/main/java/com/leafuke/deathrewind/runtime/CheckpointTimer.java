package com.leafuke.deathrewind.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Used on the server thread for the lifetime of one integrated server. */
final class CheckpointTimer {
    private static final long TICKS_PER_MINUTE = 60L * 20L;

    private long intervalTicks;
    private long elapsedTicks;
    private boolean manuallyPaused;
    private boolean backupInFlight;

    CheckpointTimer(int minutes) {
        setInterval(minutes);
    }

    static boolean ownerWaitingForRespawn(UUID ownerId, Predicate<UUID> waitingForRespawn) {
        return ownerId != null && waitingForRespawn.test(ownerId);
    }

    boolean tick(boolean ownerWaitingForRespawn) {
        if (manuallyPaused || ownerWaitingForRespawn || backupInFlight) {
            return false;
        }
        elapsedTicks++;
        if (elapsedTicks < intervalTicks) {
            return false;
        }
        elapsedTicks = 0L;
        backupInFlight = true;
        return true;
    }

    void backupCompleted() {
        backupInFlight = false;
    }

    boolean setManuallyPaused(boolean paused) {
        if (manuallyPaused == paused) {
            return false;
        }
        manuallyPaused = paused;
        return true;
    }

    void setInterval(int minutes) {
        intervalTicks = minutes * TICKS_PER_MINUTE;
        elapsedTicks = 0L;
    }

    Status status(boolean ownerWaitingForRespawn) {
        List<Hold> holds = new ArrayList<>(3);
        if (manuallyPaused) {
            holds.add(Hold.MANUAL);
        }
        if (ownerWaitingForRespawn) {
            holds.add(Hold.OWNER_DEAD);
        }
        if (backupInFlight) {
            holds.add(Hold.BACKUP_IN_FLIGHT);
        }
        return new Status(
                (int) (intervalTicks / TICKS_PER_MINUTE),
                (int) (elapsedTicks / TICKS_PER_MINUTE),
                (int) ((intervalTicks - elapsedTicks + TICKS_PER_MINUTE - 1) / TICKS_PER_MINUTE),
                List.copyOf(holds));
    }

    enum Hold {
        MANUAL("deathrewind.status.manual_pause"),
        OWNER_DEAD("deathrewind.status.owner_dead"),
        BACKUP_IN_FLIGHT("deathrewind.status.backup_in_flight");

        final String translationKey;

        Hold(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    record Status(int intervalMinutes, int elapsedMinutes, int remainingMinutes, List<Hold> holds) {
    }
}
