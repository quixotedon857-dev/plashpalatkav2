package com.example.plashpalatka;

import net.minecraftforge.common.ForgeConfigSpec;

/** Common config: config/plashpalatka-common.toml */
public final class PlashConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue STORM_HUNGER_PENALTY;
    public static final ForgeConfigSpec.DoubleValue STORM_EXHAUSTION_PER_TICK;
    public static final ForgeConfigSpec.DoubleValue RECON_DETECTION_REDUCTION;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("survival");

        STORM_HUNGER_PENALTY = b
                .comment("Vanilla has no storm hunger. When true, players standing in rain WITHOUT a Plash-Palatka",
                        "burn extra hunger (cold and wet), and the cape is what prevents it.",
                        "Set to false to leave hunger completely vanilla for everyone.")
                .define("stormHungerPenalty", true);

        STORM_EXHAUSTION_PER_TICK = b
                .comment("Extra exhaustion per tick for an unprotected player standing in the rain.",
                        "4.0 exhaustion = 1 hunger point. Default 0.002 is roughly 1 hunger point per 100 seconds.")
                .defineInRange("stormExhaustionPerTick", 0.002D, 0.0D, 1.0D);

        RECON_DETECTION_REDUCTION = b
                .comment("How much the cape shrinks the range at which mobs notice a sneaking wearer in",
                        "forests, taigas and swamps. 0.30 = 30% shorter detection range.")
                .defineInRange("reconDetectionReduction", 0.30D, 0.0D, 1.0D);

        b.pop();

        SPEC = b.build();
    }

    private PlashConfig() {
    }
}
