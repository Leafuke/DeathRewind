package com.leafuke.deathrewind.feedback;

import com.leafuke.minebackup.api.v2.OperationFailure;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class OperationText {
    private OperationText() {
    }

    public static Component unavailable() {
        return Component.translatable("deathrewind.message.operation_unavailable");
    }

    public static Component describe(OperationFailure failure) {
        return switch (failure.message()) {
            case "target_not_found" -> Component.translatable("minebackup.interop.target_not_found",
                    Component.translatable("minebackup.message.backup_software"));
            case "stale_binding" -> Component.translatable("minebackup.interop.stale_binding");
            default -> Component.translatable("minebackup.message.failure." + failure.code().name().toLowerCase(Locale.ROOT));
        };
    }

    public static Component describeRewind(OperationFailure failure) {
        return "stale_ref".equals(failure.message())
                ? Component.translatable("deathrewind.message.restore.backup_unavailable")
                : describe(failure);
    }
}
