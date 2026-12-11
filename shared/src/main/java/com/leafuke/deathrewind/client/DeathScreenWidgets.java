package com.leafuke.deathrewind.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;

public final class DeathScreenWidgets {
    private final DeathScreen screen;
    private final List<Button> vanillaButtons;
    private final Button rewindButton;

    private boolean lockedVanilla;
    private boolean checkMode;
    private Component tooltip;

    public DeathScreenWidgets(DeathScreen screen, List<Button> vanillaButtons) {
        this.screen = screen;
        this.vanillaButtons = List.copyOf(vanillaButtons);
        rewindButton = Button.builder(Component.translatable("deathrewind.button.rewind"),
                        button -> DeathScreenController.requestRewind(screen))
                .bounds(screen.width / 2 - 100, screen.height / 4 + 120, 200, 20)
                .build();
    }

    public Button rewindButton() {
        return rewindButton;
    }

    public boolean vanillaButtonsActive() {
        return vanillaButtons.stream().anyMatch(button -> button.active);
    }

    public void update(boolean delayElapsed) {
        var controls = DeathScreenController.controls(screen);
        rewindButton.active = delayElapsed && controls.canPress();
        if (checkMode != controls.checkMode()) {
            checkMode = controls.checkMode();
            rewindButton.setMessage(Component.translatable(checkMode ? "deathrewind.button.observe" : "deathrewind.button.rewind"));
        }
        if (!Objects.equals(tooltip, controls.tooltip())) {
            tooltip = controls.tooltip();
            rewindButton.setTooltip(tooltip == null ? null : Tooltip.create(tooltip));
        }
        if (controls.lockVanilla() || lockedVanilla) {
            for (Button button : vanillaButtons) {
                button.active = delayElapsed && !controls.lockVanilla();
            }
        }
        lockedVanilla = controls.lockVanilla();
    }
}
