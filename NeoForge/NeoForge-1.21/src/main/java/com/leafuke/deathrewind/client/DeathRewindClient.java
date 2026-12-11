package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.DeathRewind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = DeathRewind.MOD_ID, value = Dist.CLIENT)
public final class DeathRewindClient {
    private DeathRewindClient() {
    }

    static boolean isCurrentScreen(Minecraft client, DeathScreen screen) {
        return client.screen == screen;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        DeathScreenController.clientTick(Minecraft.getInstance());
    }
}
