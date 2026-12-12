package dev.travelboy.firmanets.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.item.SetNetItem;
import dev.travelboy.firmanets.network.ClearNetStartPayload;

/**
 * Punching (the attack key) while holding a Set Net with its first end picked drops that end instead of hitting or
 * breaking anything, at a block or in the air.
 */
@EventBusSubscriber(modid = FirmaNets.MOD_ID, value = Dist.CLIENT)
public final class PunchToCancel {
    private PunchToCancel() {}

    @SubscribeEvent
    static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack stack = mc.player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof SetNetItem) || SetNetItem.startOf(stack, mc.level) == null) return;
        PacketDistributor.sendToServer(new ClearNetStartPayload());
        event.setCanceled(true);
        event.setSwingHand(true);
    }
}
