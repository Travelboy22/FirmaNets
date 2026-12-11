package dev.travelboy.firmanets.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.registry.FNBlockEntities;
import dev.travelboy.firmanets.registry.FNEntities;

/** Client setup: the cast net and set net renderers (both draw their netting as moving cloth). */
@EventBusSubscriber(modid = FirmaNets.MOD_ID, value = Dist.CLIENT)
public final class FNClient {
    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FNEntities.CAST_NET.get(), CastNetRenderer::new);
        event.registerBlockEntityRenderer(FNBlockEntities.SET_NET.get(), SetNetRenderer::new);
    }

    private FNClient() {}
}
