package dev.travelboy.firmanets.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FNTags;
import dev.travelboy.firmanets.block.SetNetBlock;
import dev.travelboy.firmanets.block.SetNetBlockEntity;
import dev.travelboy.firmanets.catching.WaterType;

/**
 * The Set Net item. A net is strung between two ends: use the item on the spot for one end, then on the spot for
 * the other end, in a straight line east-west or north-south. The net runs at the first end's height, every block
 * of it has to be water with at least {@code minWaterAbove} water above (so boats pass over it), and it is at most
 * {@code maxLength} blocks long. Using it on the first end again makes a one-block net; sneak-use in the air drops
 * the first end. The first end is kept on the item ({@code minecraft:custom_data}, key {@value #START}).
 */
public class SetNetItem extends BlockItem {
    public static final String START = "firmanets_net_start";

    public SetNetItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** The first end picked with this stack, if it is in this dimension. */
    @Nullable
    public static BlockPos startOf(ItemStack stack, Level level) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        if (!tag.contains(START)) return null;
        CompoundTag start = tag.getCompound(START);
        if (!level.dimension().location().toString().equals(start.getString("Dim"))) return null;
        int[] p = start.getIntArray("Pos");
        return p.length == 3 ? new BlockPos(p[0], p[1], p[2]) : null;
    }

    private static void setStart(ItemStack stack, Level level, @Nullable BlockPos pos) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (pos == null) {
                tag.remove(START);
            } else {
                CompoundTag start = new CompoundTag();
                start.putIntArray("Pos", new int[] {pos.getX(), pos.getY(), pos.getZ()});
                start.putString("Dim", level.dimension().location().toString());
                tag.put(START, start);
            }
        });
    }

    /** Why a net block can't go at pos (a message key), or null if it can. */
    @Nullable
    public static String problemAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!FNTags.isNetWater(level.getFluidState(pos)) || !state.canBeReplaced()) return "firmanets.message.needs_water";
        int need = FNConfig.MIN_WATER_ABOVE.get();
        if (WaterType.depthAbove(level, pos, need) < need) return "firmanets.message.too_shallow";
        return null;
    }

    /** Where the net would run from start to a spot the player points at: the blocks, or null with a problem. */
    public record Span(List<BlockPos> blocks, @Nullable Direction along, @Nullable Component problem) {}

    public static Span spanFor(Level level, BlockPos start, BlockPos target) {
        int dx = target.getX() - start.getX(), dz = target.getZ() - start.getZ();
        if (dx != 0 && dz != 0) return new Span(List.of(), null, Component.translatable("firmanets.message.not_straight"));
        int length = Math.max(Math.abs(dx), Math.abs(dz)) + 1;
        int max = FNConfig.MAX_LENGTH.get();
        if (length > max) return new Span(List.of(), null, Component.translatable("firmanets.message.too_long", max));
        Direction along = dx != 0 ? Direction.EAST : dz != 0 ? Direction.SOUTH : null;
        // the head is the west or north end
        BlockPos head = dx < 0 || dz < 0 ? new BlockPos(target.getX(), start.getY(), target.getZ()) : start;
        Direction step = along == null ? Direction.EAST : along;
        List<BlockPos> blocks = new ArrayList<>(length);
        for (int i = 0; i < length; i++) blocks.add(head.relative(step, i));
        for (BlockPos p : blocks) {
            String problem = problemAt(level, p);
            if (problem != null) {
                return new Span(blocks, along, Component.translatable("firmanets.message.blocked_at", p.getX(), p.getY(), p.getZ(),
                    Component.translatable(problem)));
            }
        }
        return new Span(blocks, along, null);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockPos target = new BlockPlaceContext(context).getClickedPos();
        BlockPos start = startOf(stack, level);

        if (start == null) {
            String problem = problemAt(level, target);
            if (problem != null) {
                message(player, level, Component.translatable(problem));
                return InteractionResult.FAIL;
            }
            if (!level.isClientSide) {
                setStart(stack, level, target);
                message(player, level, Component.translatable("firmanets.message.start_set", FNConfig.MAX_LENGTH.get()));
                level.playSound(null, target, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        Span span = spanFor(level, start, target);
        if (span.problem() != null) {
            message(player, level, span.problem());
            return InteractionResult.FAIL;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;

        Direction along = span.along() == null ? Direction.EAST : span.along();
        // the panel faces across the net
        Direction facing = along.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
        BlockPos head = span.blocks().getFirst();
        for (BlockPos p : span.blocks()) {
            BlockState state = getBlock().defaultBlockState()
                .setValue(SetNetBlock.FACING, facing)
                .setValue(SetNetBlock.FLUID, SetNetBlock.FLUID.keyFor(SetNetBlock.waterFor(level.getFluidState(p))));
            level.setBlock(p, state, Block.UPDATE_ALL);
        }
        int damage = stack.getDamageValue();
        for (BlockPos p : span.blocks()) {
            if (!(level.getBlockEntity(p) instanceof SetNetBlockEntity net)) continue;
            if (p.equals(head)) net.setupHead(span.blocks().size(), along, damage);
            else net.setupPart(head);
        }
        setStart(stack, level, null);
        level.playSound(null, head, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
        if (player != null) message(player, level, Component.translatable("firmanets.message.net_set", span.blocks().size()));
        if (player == null || !player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    /** Sneak-use in the air forgets the first end. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && startOf(stack, level) != null) {
            if (!level.isClientSide) {
                setStart(stack, level, null);
                message(player, level, Component.translatable("firmanets.message.start_cleared"));
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    private static void message(@Nullable Player player, Level level, Component text) {
        if (player != null && !level.isClientSide) player.displayClientMessage(text, true);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.firmanets.set_net.tooltip").withStyle(ChatFormatting.GRAY));
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.copyTag().contains(START)) {
            int[] p = data.copyTag().getCompound(START).getIntArray("Pos");
            if (p.length == 3) tooltip.add(Component.translatable("item.firmanets.set_net.start", p[0], p[1], p[2]).withStyle(ChatFormatting.AQUA));
        }
    }
}
