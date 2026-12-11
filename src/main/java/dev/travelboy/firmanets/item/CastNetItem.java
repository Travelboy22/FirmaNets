package dev.travelboy.firmanets.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.entity.CastNetEntity;

/**
 * The Cast Net. Hold use to wind up, let go to throw ({@link CastNetEntity}); the longer the wind-up, the
 * farther it flies, from {@code throwMinRange} to {@code throwMaxRange} blocks. With a net out, use again to haul
 * it in. The net never breaks: at one durability from the end it is torn and has to be mended with jute fiber in
 * the crafting grid.
 */
public class CastNetItem extends Item {
    public CastNetItem(Properties properties) {
        super(properties);
    }

    public static boolean isTorn(ItemStack stack) {
        return stack.getDamageValue() >= stack.getMaxDamage() - 1;
    }

    /** The net this player has out, if any (works on both sides: the entity is synced with its owner). */
    @Nullable
    public static CastNetEntity netOf(Player player) {
        List<CastNetEntity> nets = player.level().getEntitiesOfClass(CastNetEntity.class, player.getBoundingBox().inflate(64),
            n -> n.isAlive() && n.getOwner() == player);
        return nets.isEmpty() ? null : nets.getFirst();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        CastNetEntity out = netOf(player);
        if (out != null) {
            if (!level.isClientSide) out.haul();
            player.swing(hand);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (isTorn(stack)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("firmanets.message.cast_torn"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
        if (!(user instanceof Player player)) return;
        int held = getUseDuration(stack, user) - timeLeft;
        if (held < 3) return;
        float power = Math.min(1f, held / (float) FNConfig.FULL_WIND_UP_TICKS.get());
        if (!level.isClientSide) {
            double min = FNConfig.THROW_MIN_RANGE.get();
            double max = Math.max(min, FNConfig.THROW_MAX_RANGE.get());
            CastNetEntity net = new CastNetEntity(level, player);
            net.throwToward(player.getYRot(), min + (max - min) * power);
            level.addFreshEntity(net);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.6f, 0.6f);
        player.swing(player.getUsedItemHand());
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.firmanets.cast_net.tooltip").withStyle(ChatFormatting.GRAY));
        if (isTorn(stack)) tooltip.add(Component.translatable("firmanets.tooltip.torn").withStyle(ChatFormatting.RED));
    }
}
