package dev.travelboy.firmanets.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.catching.WaterType;

/**
 * The Set Net item. It places only into water with at least {@code minWaterAbove} water blocks above, so the net
 * is always below the surface and boats pass over it.
 */
public class SetNetItem extends BlockItem {
    public SetNetItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Level level = context.getLevel();
        if (!level.getFluidState(context.getClickedPos()).is(FluidTags.WATER)) {
            message(context, "firmanets.message.needs_water");
            return InteractionResult.FAIL;
        }
        int need = FNConfig.MIN_WATER_ABOVE.get();
        if (WaterType.depthAbove(level, context.getClickedPos(), need) < need) {
            message(context, "firmanets.message.too_shallow");
            return InteractionResult.FAIL;
        }
        return super.place(context);
    }

    private static void message(BlockPlaceContext context, String key) {
        if (context.getPlayer() != null && !context.getLevel().isClientSide) {
            context.getPlayer().displayClientMessage(Component.translatable(key), true);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.firmanets.set_net.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
