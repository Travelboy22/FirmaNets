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
 * the other end, in a straight line east-west or north-south. It is one layer high when both ends are at the same
 * height; when one end is higher (picked on the side of a bank or wall) it reaches up to it, at most {@code maxHeight}
 * blocks, always with {@code minWaterAbove} water above it (so boats pass over it). It is at most {@code maxLength}
 * blocks long and takes one Set Net per block. Using it on the first end again makes a one-block net; sneak-use in the air drops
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
        if (state.getBlock() instanceof SetNetBlock) return "firmanets.message.net_here";
        if (!FNTags.isNetWater(level.getFluidState(pos)) || !state.canBeReplaced()) return "firmanets.message.needs_water";
        int need = FNConfig.MIN_WATER_ABOVE.get();
        if (WaterType.depthAbove(level, pos, need) < need) return "firmanets.message.too_shallow";
        return null;
    }

    /** How tall a net can hang at the bottom block pos: as many water blocks up as fit with water still above, up to max. */
    public static int heightAt(Level level, BlockPos pos, int max) {
        int need = FNConfig.MIN_WATER_ABOVE.get();
        int best = 0;
        for (int k = 1; k <= max; k++) {
            BlockPos top = pos.above(k - 1);
            if (!FNTags.isNetWater(level.getFluidState(top)) || !level.getBlockState(top).canBeReplaced()) break;
            if (WaterType.depthAbove(level, top, need) >= need) best = k;
        }
        return best;
    }

    /**
     * Where the net would hang from start to a spot the player points at: its blocks (bottom row first), length,
     * height and direction, or a problem. It runs at the first end's height and hangs as tall as the water lets it
     * everywhere along the line, up to {@code maxHeight}, always with {@code minWaterAbove} water left above it.
     */
    public record Span(List<BlockPos> blocks, int length, int height, @Nullable Direction along, @Nullable Component problem) {}

    /** Set Nets the player can use: every one in their inventory, or no limit in creative. */
    public static int netsAvailable(@Nullable Player player) {
        if (player == null || player.getAbilities().instabuild) return Integer.MAX_VALUE;
        int count = 0;
        for (ItemStack s : player.getInventory().items) if (s.getItem() instanceof SetNetItem) count += s.getCount();
        for (ItemStack s : player.getInventory().offhand) if (s.getItem() instanceof SetNetItem) count += s.getCount();
        return count;
    }

    /**
     * Takes count Set Nets from the player (the one in hand first) and returns their summed wear. In creative
     * nothing is taken and the hand's wear is used.
     */
    private static int takeNets(Player player, ItemStack hand, int count) {
        if (player.getAbilities().instabuild) return hand.getDamageValue();
        int wear = 0;
        List<ItemStack> sources = new ArrayList<>();
        sources.add(hand);
        for (ItemStack s : player.getInventory().items) if (s != hand) sources.add(s);
        for (ItemStack s : player.getInventory().offhand) if (s != hand) sources.add(s);
        for (ItemStack s : sources) {
            while (count > 0 && !s.isEmpty() && s.getItem() instanceof SetNetItem) {
                wear += s.getDamageValue();
                s.shrink(1);
                count--;
            }
            if (count == 0) break;
        }
        return wear;
    }

    public static Span spanFor(Level level, BlockPos start, BlockPos target) {
        return spanFor(level, start, target, Integer.MAX_VALUE);
    }

    /** As {@link #spanFor(Level, BlockPos, BlockPos)}, no taller than the player's Set Nets cover: one per block. */
    public static Span spanFor(Level level, BlockPos start, BlockPos target, int nets) {
        int dx = target.getX() - start.getX(), dz = target.getZ() - start.getZ();
        if (dx != 0 && dz != 0) return new Span(List.of(), 0, 0, null, Component.translatable("firmanets.message.not_straight"));
        int length = Math.max(Math.abs(dx), Math.abs(dz)) + 1;
        int max = FNConfig.MAX_LENGTH.get();
        if (length > max) return new Span(List.of(), 0, 0, null, Component.translatable("firmanets.message.too_long", max));
        // one layer, unless one end is higher (picked up a bank or wall): then it reaches up to it
        int height = Math.abs(target.getY() - start.getY()) + 1;
        int maxHeight = FNConfig.MAX_HEIGHT.get();
        if (height > maxHeight) return new Span(List.of(), 0, 0, null, Component.translatable("firmanets.message.too_tall", maxHeight));
        if (nets < length * height) return new Span(List.of(), 0, 0, null, Component.translatable("firmanets.message.need_nets", length * height, nets));
        Direction along = dx != 0 ? Direction.EAST : dz != 0 ? Direction.SOUTH : null;
        // the head is the bottom block at the west or north end
        int bottom = Math.min(start.getY(), target.getY());
        BlockPos west = dx < 0 || dz < 0 ? target : start;
        BlockPos head = new BlockPos(west.getX(), bottom, west.getZ());
        Direction step = along == null ? Direction.EAST : along;
        List<BlockPos> blocks = new ArrayList<>(length * height);
        for (int y = 0; y < height; y++) {
            for (int i = 0; i < length; i++) blocks.add(head.relative(step, i).above(y));
        }
        // nets never pass through one another
        for (BlockPos b : blocks) {
            if (level.getBlockState(b).getBlock() instanceof SetNetBlock) {
                return new Span(blocks, length, height, along, Component.translatable("firmanets.message.net_in_way"));
            }
        }
        for (int i = 0; i < length; i++) {
            BlockPos p = head.relative(step, i);
            if (heightAt(level, p, height) < height) {
                return new Span(blocks, length, height, along, Component.translatable("firmanets.message.blocked_at", p.getX(), p.getY(), p.getZ()));
            }
        }
        return new Span(blocks, length, height, along, null);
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
                message(player, level, Component.translatable("firmanets.message.start_set"));
                level.playSound(null, target, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.6f, 1.4f);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        Span span = spanFor(level, start, target, netsAvailable(player));
        if (span.problem() != null) {
            message(player, level, span.problem());
            return InteractionResult.FAIL;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;

        Direction along = span.along() == null ? acrossView(player) : span.along();
        // the panel faces across the net
        Direction facing = along.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
        BlockPos head = span.blocks().getFirst();
        for (BlockPos p : span.blocks()) {
            BlockState state = getBlock().defaultBlockState()
                .setValue(SetNetBlock.FACING, facing)
                .setValue(SetNetBlock.FLUID, SetNetBlock.FLUID.keyFor(SetNetBlock.waterFor(level.getFluidState(p))));
            level.setBlock(p, state, Block.UPDATE_ALL);
        }
        int damage = player == null ? stack.getDamageValue() : takeNets(player, stack, span.blocks().size());
        for (BlockPos p : span.blocks()) {
            if (!(level.getBlockEntity(p) instanceof SetNetBlockEntity net)) continue;
            if (p.equals(head)) net.setupHead(span.blocks(), damage);
            else net.setupPart(head);
        }
        setStart(stack, level, null);
        level.playSound(null, head, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
        // a net strung end to end with another joins it
        SetNetBlockEntity joined = level.getBlockEntity(head) instanceof SetNetBlockEntity net ? net.joinNeighbours() : null;
        if (player != null) {
            message(player, level, joined != null && joined.blocks() > span.blocks().size()
                ? Component.translatable("firmanets.message.net_joined", joined.blocks())
                : Component.translatable("firmanets.message.net_set", span.length(), span.height()));
        }
        if (player == null) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    /** The way a one-block net runs: across the player's view, so it faces them. */
    public static Direction acrossView(@Nullable Player player) {
        return player != null && player.getDirection().getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    /** Drops the first end picked with the Set Net in either hand, telling the player. Returns whether there was one. */
    public static boolean clearStart(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof SetNetItem && startOf(stack, player.level()) != null) {
                setStart(stack, player.level(), null);
                message(player, player.level(), Component.translatable("firmanets.message.start_cleared"));
                return true;
            }
        }
        return false;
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
