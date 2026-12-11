package com.leafuke.deathrewind.client;

import com.leafuke.deathrewind.DeathRewind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = DeathRewind.MOD_ID, value = Dist.CLIENT)
public final class DeathRewindClient {
    private DeathRewindClient() {
    }

    static boolean isCurrentScreen(Minecraft client, DeathScreen screen) {
        return client.screen == screen;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            var client = Minecraft.getInstance();
            DeathScreenController.clientTick(client);
            DeathScreenEvents.tick(client);
        }
    }
}
