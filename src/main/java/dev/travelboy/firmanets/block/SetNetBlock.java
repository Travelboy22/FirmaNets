package dev.travelboy.firmanets.block;

import com.mojang.serialization.MapCodec;
import net.dries007.tfc.common.blocks.TFCBlockStateProperties;
import net.dries007.tfc.common.fluids.FluidProperty;
import net.dries007.tfc.common.fluids.IFluidLoggable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import dev.travelboy.firmanets.FNTags;
import dev.travelboy.firmanets.registry.FNBlockEntities;

/**
 * The placed Set Net: a curtain of netting with wooden floats along the top, stone sinkers along the bottom and a
 * stake at each end.
 *
 * <p>Boat clearance: the block has no collision shape and keeps the water it was placed in (TFC fluid-logging,
 * fresh or salt), so to boats and swimmers the spot is plain water; {@link dev.travelboy.firmanets.item.SetNetItem}
 * only places it with water above, so it is never at the surface.
 *
 * <p>A net is a straight line of these blocks between two ends ({@link SetNetBlockEntity} holds its shape). Use on
 * any block of it opens the whole net's catch, sneak-use hauls it all into your inventory, and use with jute fiber
 * ({@code #firmanets:net_mending}) mends it. Breaking any block takes down the whole net.
 */
public class SetNetBlock extends BaseEntityBlock implements IFluidLoggable {
    public static final MapCodec<SetNetBlock> CODEC = simpleCodec(SetNetBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final FluidProperty FLUID = TFCBlockStateProperties.WATER;

    // Selection only (the panel); collision is always empty
    private static final VoxelShape SHAPE_NS = Block.box(0, 0, 7, 16, 16, 9);
    private static final VoxelShape SHAPE_EW = Block.box(7, 0, 0, 9, 16, 16);

    public SetNetBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FLUID, FLUID.keyFor(Fluids.EMPTY)));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLUID);
    }

    @Override
    public FluidProperty getFluidProperty() {
        return FLUID;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return defaultBlockState()
            .setValue(FACING, context.getHorizontalDirection())
            .setValue(FLUID, FLUID.keyFor(waterFor(fluid)));
    }

    /** The water to keep in the block: salt stays salt, any other water (river, spring) becomes plain fresh water. */
    public static Fluid waterFor(FluidState fluid) {
        if (!FNTags.isNetWater(fluid)) return Fluids.EMPTY;
        Fluid source = fluid.getType();
        if (source instanceof net.minecraft.world.level.material.FlowingFluid flowing) source = flowing.getSource();
        return FLUID.canContain(source) ? source : Fluids.WATER;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return IFluidLoggable.super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Fluid fluid = state.getValue(FLUID).getFluid();
        if (fluid != Fluids.EMPTY) level.scheduleTick(pos, fluid, fluid.getTickDelay(level));
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE_NS : SHAPE_EW;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SetNetBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, FNBlockEntities.SET_NET.get(), SetNetBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(FNTags.NET_MENDING)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        SetNetBlockEntity net = headAt(level, pos);
        if (net == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (net.getDamage() <= 0) {
            player.displayClientMessage(Component.translatable("firmanets.message.not_worn"), true);
            return ItemInteractionResult.CONSUME;
        }
        net.mend();
        stack.consume(1, player);
        level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1.2f);
        return ItemInteractionResult.CONSUME;
    }

    /** The head of the net the block at pos belongs to (server side holds the catch), or null. */
    @Nullable
    private static SetNetBlockEntity headAt(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof SetNetBlockEntity part ? part.head() : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SetNetBlockEntity)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        SetNetBlockEntity net = headAt(level, pos);
        if (net == null) return InteractionResult.CONSUME;
        if (player.isShiftKeyDown()) {
            int count = net.haulInto(player);
            player.displayClientMessage(count > 0
                ? Component.translatable("firmanets.message.hauled", count)
                : Component.translatable("firmanets.message.empty"), true);
            if (count > 0) level.playSound(null, pos, SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.BLOCKS, 1f, 1f);
        } else if (player instanceof ServerPlayer sp) {
            net.refreshFreshness();
            int rows = net.rows();
            MenuType<?> type = SetNetBlockEntity.menuFor(rows);
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(type, id, inv, net.container(), rows),
                Component.translatable("container.firmanets.set_net")));
            if (net.isTorn()) player.displayClientMessage(Component.translatable("firmanets.message.torn"), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.getAbilities().instabuild) {
            SetNetBlockEntity net = headAt(level, pos);
            if (net != null) net.noItemDrop = true;
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /**
     * Taking down any block takes down the whole net: the catch and the Set Net item (with its wear) drop where the
     * block was broken, and every other block of the net goes back to the water it was in.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            SetNetBlockEntity net = headAt(level, pos);
            if (net != null && !net.dismantling) {
                net.dismantling = true;
                net.refreshFreshness();
                Containers.dropContents(level, pos, net.container());
                if (!net.noItemDrop) net.toItems().forEach(stack -> Block.popResource(level, pos, stack));
                for (BlockPos p : net.parts()) {
                    if (p.equals(pos)) continue;
                    BlockState there = level.getBlockState(p);
                    if (!there.is(this)) continue;
                    if (!(level.getBlockEntity(p) instanceof SetNetBlockEntity part) || !part.headPos().equals(net.getBlockPos())) continue;
                    Fluid fluid = there.getValue(FLUID).getFluid();
                    level.setBlock(p, fluid == Fluids.EMPTY ? Blocks.AIR.defaultBlockState() : fluid.defaultFluidState().createLegacyBlock(), Block.UPDATE_ALL);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
