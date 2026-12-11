package com.leafuke.deathrewind.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;

public final class DeathRewindClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(DeathScreenController::clientTick);
    }

    static boolean isCurrentScreen(Minecraft client, DeathScreen screen) {
        return client.gui.screen() == screen;
    }
}
