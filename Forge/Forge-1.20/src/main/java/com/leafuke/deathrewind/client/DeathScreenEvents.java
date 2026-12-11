package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.DeathRewind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = DeathRewind.MOD_ID,
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeathScreenEvents {
    private static DeathScreen screen;
    private static DeathScreenWidgets widgets;
    private static boolean vanillaDelayElapsed;

    private DeathScreenEvents() {
    }

    @SubscribeEvent
    public static void onInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof DeathScreen deathScreen)) {
            return;
        }
        clearWidgets();
        if (!DeathScreenController.isSupported()) {
            return;
        }

        var vanillaButtons = event.getListenersList().stream()
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(DeathScreenEvents::isVanillaDeathButton)
                .toList();
        screen = deathScreen;
        widgets = new DeathScreenWidgets(deathScreen, vanillaButtons);
        event.addListener(widgets.rewindButton());
        widgets.update(false);
    }

    @SubscribeEvent
    public static void onClosing(ScreenEvent.Closing event) {
        if (event.getScreen() == screen) {
            clearWidgets();
        }
    }

    static void tick(Minecraft client) {
        if (screen == null) {
            return;
        }
        if (!DeathRewindClient.isCurrentScreen(client, screen)) {
            clearWidgets();
            return;
        }

        // Vanilla activates these fresh widgets on their twentieth screen tick, including after resize.
        vanillaDelayElapsed |= widgets.vanillaButtonsActive();
        widgets.update(vanillaDelayElapsed);
    }

    private static boolean isVanillaDeathButton(Button button) {
        if (!(button.getMessage().getContents() instanceof TranslatableContents text)) {
            return false;
        }
        return switch (text.getKey()) {
            case "deathScreen.respawn", "deathScreen.spectate", "deathScreen.titleScreen" -> true;
            default -> false;
        };
    }

    private static void clearWidgets() {
        screen = null;
        widgets = null;
        vanillaDelayElapsed = false;
    }
}
