package com.example.plashpalatka;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

/** WWII survival mechanics granted by wearing the Plash-Palatka. */
@Mod.EventBusSubscriber(modid = PlashPalatkaMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SurvivalEvents {

    private static final int RESISTANCE_TICKS = 40;   // refreshed every 10 ticks while it rains
    private static final int REFRESH_INTERVAL = 10;

    private SurvivalEvents() {
    }

    private static boolean isWearingCape(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.PLASH_PALATKA.get());
    }

    /**
     * Weather protection.
     * Wearer in the rain: Resistance I, and no storm hunger.
     * Everyone else standing in the rain: extra exhaustion (if enabled in the config).
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side != LogicalSide.SERVER) {
            return;
        }

        Player player = event.player;
        if (player.isSpectator() || !player.level().isRainingAt(player.blockPosition())) {
            return;
        }

        if (isWearingCape(player)) {
            if (player.tickCount % REFRESH_INTERVAL == 0) {
                // Resistance I (amplifier 0), ambient, no particles, with HUD icon.
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, RESISTANCE_TICKS, 0, true, false, true));
            }
        } else if (PlashConfig.STORM_HUNGER_PENALTY.get() && !player.isCreative()) {
            player.causeFoodExhaustion(PlashConfig.STORM_EXHAUSTION_PER_TICK.get().floatValue());
        }
    }

    /**
     * Recon camouflage.
     * Mobs scale their detection range by the target's visibility, so a 0.7 multiplier is a 30% shorter range.
     * Stacks with vanilla sneaking (x0.8).
     */
    @SubscribeEvent
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!player.isShiftKeyDown() || !isWearingCape(player)) {
            return;
        }

        Holder<Biome> biome = player.level().getBiome(player.blockPosition());
        if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(Tags.Biomes.IS_SWAMP)) {
            event.modifyVisibility(1.0D - PlashConfig.RECON_DETECTION_REDUCTION.get());
        }
    }
}
