package com.example.plashpalatka.client;

import com.example.plashpalatka.ModItems;
import com.example.plashpalatka.PlashPalatkaItem;
import com.example.plashpalatka.PlashPalatkaMod;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = PlashPalatkaMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {

    private ClientModEvents() {
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(PlashPalatkaModel.LAYER_LOCATION, PlashPalatkaModel::createBodyLayer);
        event.registerLayerDefinition(PilotkaModel.LAYER_LOCATION, PilotkaModel::createBodyLayer);
    }

    /** Tints the inventory icon with the dye colour (layer 0 only; the straps stay brown). */
    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> {
            if (tintIndex != 0 || !(stack.getItem() instanceof PlashPalatkaItem item)) {
                return -1;
            }
            int c = item.getColor(stack);
            int r = Math.min(255, (int) ((c >> 16 & 255) / PlashPalatkaModel.TEXTURE_LEVEL));
            int g = Math.min(255, (int) ((c >> 8 & 255) / PlashPalatkaModel.TEXTURE_LEVEL));
            int b = Math.min(255, (int) ((c & 255) / PlashPalatkaModel.TEXTURE_LEVEL));
            return r << 16 | g << 8 | b;
        }, ModItems.PLASH_PALATKA.get());
    }

    /** Fires after every (re)bake of entity models, so the cached instance never goes stale on F3+T. */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        PlashPalatkaModel.bake(event.getEntityModels());
        PilotkaModel.bake(event.getEntityModels());
    }
}
