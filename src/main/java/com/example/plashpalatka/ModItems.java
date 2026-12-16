package com.example.plashpalatka;

import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, PlashPalatkaMod.MODID);

    public static final RegistryObject<Item> PLASH_PALATKA =
            ITEMS.register("plash_palatka", () -> new PlashPalatkaItem(new Item.Properties()));

    public static final RegistryObject<Item> PILOTKA =
            ITEMS.register("pilotka", () -> new PilotkaItem(new Item.Properties()));

    private ModItems() {
    }
}
