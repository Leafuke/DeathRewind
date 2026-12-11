package com.leafuke.deathrewind;

import com.leafuke.deathrewind.runtime.DeathRewindEvents;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(DeathRewind.MOD_ID)
public final class DeathRewind {
    public static final String MOD_ID = "deathrewind";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public DeathRewind() {
        DeathRewindEvents.register();
    }
}
