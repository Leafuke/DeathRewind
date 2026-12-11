package com.leafuke.deathrewind.command;

import com.leafuke.deathrewind.runtime.DeathRewindRuntime;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

public final class DeathRewindCommand {
    private DeathRewindCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("dr")
                .requires(PermissionPredicates.custom(DeathRewindCommand::canUseCommand, false))
                .then(Commands.literal("status")
                        .executes(DeathRewindCommand::executeStatus))
                .then(Commands.literal("pause")
                        .executes(context -> setManualPause(context.getSource(), true)))
                .then(Commands.literal("resume")
                        .executes(context -> setManualPause(context.getSource(), false)))
                .then(Commands.literal("interval")
                        .then(Commands.argument("minutes", IntegerArgument.integer(1, 1440))
                                .executes(DeathRewindCommand::executeInterval))));
    }

    private static int executeStatus(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var session = DeathRewindRuntime.session(source.getServer());
        if (session == null) {
            return noSession(source);
        }

        source.sendSuccess(session::statusMessage, false);
        return 1;
    }

    private static int setManualPause(CommandSourceStack source, boolean paused) {
        var session = DeathRewindRuntime.session(source.getServer());
        if (session == null) {
            return noSession(source);
        }

        boolean changed = paused ? session.pause() : session.resume();
        if (!changed) {
            source.sendFailure(Component.translatable(paused
                    ? "deathrewind.command.pause.already_paused" : "deathrewind.command.resume.already_running"));
            return 0;
        }

        source.sendSuccess(() -> Component.translatable(paused
                        ? "deathrewind.command.pause.success" : "deathrewind.command.resume.success")
                .append(" ").append(session.statusMessage()), true);
        return 1;
    }

    private static int executeInterval(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var session = DeathRewindRuntime.session(source.getServer());
        if (session == null) {
            return noSession(source);
        }

        int minutes = IntegerArgument.getInteger(context, "minutes");
        session.setInterval(minutes);
        source.sendSuccess(() -> Component.translatable("deathrewind.command.interval.success", minutes)
                .append(" ").append(session.statusMessage()), true);
        return 1;
    }

    private static int noSession(CommandSourceStack source) {
        source.sendFailure(Component.translatable("deathrewind.command.no_session"));
        return 0;
    }

    private static boolean canUseCommand(PermissionContext context) {
        Object source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
        if (source instanceof CommandSourceStack stack) {
            return canUseCommand(stack);
        }
        return context.get(PermissionContext.ENTITY) instanceof ServerPlayer player
                && canUseCommand(player.createCommandSourceStack());
    }

    public static boolean canUseCommand(CommandSourceStack source) {
        var player = source.getPlayer();
        return player == null || DeathRewindRuntime.isIntegratedOwner(source.getServer(), player.getUUID())
                || source.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
    }

    public static void appendWelcomeControls(MutableComponent message, boolean manuallyPaused) {
        if (manuallyPaused) {
            appendButton(message, "resume", "/dr resume", ChatFormatting.GREEN, false);
        } else {
            appendButton(message, "pause", "/dr pause", ChatFormatting.YELLOW, false);
        }
        appendButton(message, "config", "/dr interval ", ChatFormatting.AQUA, true);
    }

    private static void appendButton(MutableComponent message, String action, String command, ChatFormatting color,
                                     boolean suggest) {
        String key = "deathrewind.message.welcome.button." + action;
        message.append(" ").append(Component.translatable(key).withStyle(style -> style.withColor(color)
                .withClickEvent(suggest ? new ClickEvent.SuggestCommand(command) : new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.translatable(key + ".hover")))));
    }
}
