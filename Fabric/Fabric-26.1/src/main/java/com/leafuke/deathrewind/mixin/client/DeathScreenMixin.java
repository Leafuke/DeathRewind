package com.leafuke.deathrewind.mixin.client;

import com.leafuke.deathrewind.client.DeathScreenController;
import com.leafuke.deathrewind.client.DeathScreenWidgets;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin extends Screen {
    @Shadow
    private int delayTicker;

    @Shadow
    @Final
    private List<Button> exitButtons;

    @Unique
    private DeathScreenWidgets deathrewind$widgets;

    protected DeathScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void deathrewind$onInit(CallbackInfo callbackInfo) {
        deathrewind$widgets = null;
        if (DeathScreenController.isSupported()) {
            deathrewind$widgets = new DeathScreenWidgets((DeathScreen) (Object) this, exitButtons);
            addRenderableWidget(deathrewind$widgets.rewindButton());
            deathrewind$widgets.update(delayTicker >= 20);
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void deathrewind$onTick(CallbackInfo callbackInfo) {
        if (deathrewind$widgets != null) {
            deathrewind$widgets.update(delayTicker >= 20);
        }
    }
}
