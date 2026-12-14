package com.example.plashpalatka.client;

import com.example.plashpalatka.PlashPalatkaMod;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = PlashPalatkaMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {

    private ClientModEvents() {
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(PlashPalatkaModel.LAYER_LOCATION, PlashPalatkaModel::createBodyLayer);
    }

    /** Fires after every (re)bake of entity models, so the cached instance never goes stale on F3+T. */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        PlashPalatkaModel.bake(event.getEntityModels());
    }
}
