package com.example.plashpalatka;

import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * WWII Plash-Palatka: a Soviet Army canvas rain cape worn in the chestplate slot.
 * Survival mechanics live in {@link SurvivalEvents}.
 */
@Mod(PlashPalatkaMod.MODID)
public class PlashPalatkaMod {
    public static final String MODID = "plashpalatka";

    public PlashPalatkaMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModItems.ITEMS.register(modBus);
        modBus.addListener(this::addToCreativeTab);
        modBus.addListener(this::commonSetup);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PlashConfig.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // a water cauldron washes the dye out, as with leather armor
        event.enqueueWork(() -> CauldronInteraction.WATER.put(ModItems.PLASH_PALATKA.get(), CauldronInteraction.DYED_ITEM));
    }

    private void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.PLASH_PALATKA);
            event.accept(ModItems.PILOTKA);
        }
    }
}
