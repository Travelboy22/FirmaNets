package dev.travelboy.firmanets.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.item.SetNetItem;

/**
 * Client to server: the player punched while holding a Set Net with its first end picked, so the first end is
 * dropped. Punching air never reaches the server on its own, hence the packet.
 */
@EventBusSubscriber(modid = FirmaNets.MOD_ID)
public record ClearNetStartPayload() implements CustomPacketPayload {
    public static final Type<ClearNetStartPayload> TYPE = new Type<>(FirmaNets.id("clear_net_start"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClearNetStartPayload> CODEC = StreamCodec.unit(new ClearNetStartPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, ClearNetStartPayload::handle);
    }

    private static void handle(ClearNetStartPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            SetNetItem.clearStart(player);
        });
    }
}
