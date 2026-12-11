package dev.travelboy.firmanets.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.registry.FNEntities;

/** Client setup: the cast net renderer. The set net block draws from its JSON model (cutout render type). */
@EventBusSubscriber(modid = FirmaNets.MOD_ID, value = Dist.CLIENT)
public final class FNClient {
    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FNEntities.CAST_NET.get(), CastNetRenderer::new);
    }

    private FNClient() {}
}
