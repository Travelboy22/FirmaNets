package dev.travelboy.firmanets.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import net.dries007.tfc.common.blocks.TFCBlockStateProperties;
import net.dries007.tfc.util.calendar.Calendars;
import net.dries007.tfc.util.calendar.Month;
import net.dries007.tfc.util.climate.Climate;
import net.dries007.tfc.client.overworld.SolarCalculator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.block.SetNetBlock;
import dev.travelboy.firmanets.block.SetNetBlockEntity;
import dev.travelboy.firmanets.item.SetNetItem;
import dev.travelboy.firmanets.catching.CatchEntry;
import dev.travelboy.firmanets.catching.CatchRoller;
import dev.travelboy.firmanets.catching.CatchTable;
import dev.travelboy.firmanets.catching.WaterType;
import dev.travelboy.firmanets.entity.CastNetEntity;
import dev.travelboy.firmanets.recipe.NetRepairRecipe;
import dev.travelboy.firmanets.registry.FNBlocks;
import dev.travelboy.firmanets.registry.FNItems;

/**
 * Dev-only tests (not in the mod jar). Each builds a stone pool of the water it needs in an empty 32 x 16 x 32
 * template and checks one behaviour against the real code. Run with {@code gradlew runGameTestServer}.
 */
@GameTestHolder(FirmaNets.MOD_ID)
@PrefixGameTestTemplate(false)
public class NetGameTests {
    private static final String T = "floor";

    // ---------- helpers ----------

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    /** A stone basin with water from y=2 to y=5 over x, z in [x0, x0+w) x [z0, z0+w); floor at y=1. */
    private static void pool(GameTestHelper h, Block water, int x0, int z0, int w) {
        for (int x = x0 - 1; x <= x0 + w; x++) {
            for (int z = z0 - 1; z <= z0 + w; z++) {
                h.setBlock(x, 1, z, Blocks.STONE);
                boolean wall = x < x0 || z < z0 || x >= x0 + w || z >= z0 + w;
                for (int y = 2; y <= 6; y++) {
                    h.setBlock(x, y, z, wall ? Blocks.STONE.defaultBlockState() : (y <= 5 ? water.defaultBlockState() : Blocks.AIR.defaultBlockState()));
                }
            }
        }
    }

    private static void check(GameTestHelper h, boolean ok, String what) {
        if (!ok) h.fail(what);
    }

    private static Object call(Object target, Class<?> type, String name, Class<?>[] params, Object... args) throws Exception {
        Method m = type.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    private static Object get(Object target, Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static float weightAt(CatchEntry e, ServerLevel level, BlockPos pos, String method, WaterType water, int depth, Month month) throws Exception {
        return (float) call(null, CatchRoller.class, "weightAt",
            new Class<?>[] {CatchEntry.class, ServerLevel.class, BlockPos.class, String.class, WaterType.class, int.class, Month.class},
            e, level, pos, method, water, depth, month);
    }

    private static void runCommand(GameTestHelper h, String command) {
        var server = h.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    // ---------- catch table ----------

    /** The 21 default entries load: the 19 shared fish at data/tfc/tfc_catch plus crayfish and lobster. */
    @GameTest(template = T)
    public static void catchTableLoads(GameTestHelper h) {
        List<Map.Entry<ResourceLocation, CatchEntry>> entries = CatchTable.entries();
        check(h, entries.size() >= 21, "expected at least 21 catch entries, got " + entries.size());
        check(h, entries.stream().anyMatch(e -> e.getKey().toString().equals("tfc:salmon")), "tfc:salmon entry missing");
        check(h, entries.stream().anyMatch(e -> e.getKey().toString().equals("firmanets:crayfish")), "firmanets:crayfish entry missing");
        h.succeed();
    }

    // ---------- set net ----------

    /** Placement: needs water above it; refused on land and in the top layer of water. */
    @GameTest(template = T)
    public static void setNetPlacement(GameTestHelper h) {
        pool(h, Blocks.WATER, 4, 4, 3);
        h.setBlock(12, 1, 12, Blocks.STONE);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // bottom of the pool, 3 water blocks above: allowed
        place(h, player, new BlockPos(5, 1, 5));
        check(h, h.getBlockState(new BlockPos(5, 2, 5)).is(FNBlocks.SET_NET.get()), "set net not placed at the bottom of a pool");
        check(h, h.getBlockState(new BlockPos(5, 2, 5)).getValue(TFCBlockStateProperties.WATER).toString().contains("water"), "placed net is not water-logged");
        // on land: refused
        place(h, player, new BlockPos(12, 1, 12));
        check(h, !h.getBlockState(new BlockPos(12, 2, 12)).is(FNBlocks.SET_NET.get()), "set net was placed on land");
        // top layer of water (no water above): refused
        h.setBlock(4, 4, 4, Blocks.STONE);
        place(h, player, new BlockPos(4, 4, 4));
        check(h, !h.getBlockState(new BlockPos(4, 5, 4)).is(FNBlocks.SET_NET.get()), "set net was placed in the top layer of water");
        h.succeed();
    }

    /** A one-block net: both ends on the same spot. */
    private static void place(GameTestHelper h, Player player, BlockPos onTopOf) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));
        click(h, player, onTopOf);
        click(h, player, onTopOf);
    }

    /** Uses the held Set Net on one face of a block (the side of a wall, say). */
    private static void clickFace(GameTestHelper h, Player player, BlockPos block, Direction face) {
        BlockPos abs = h.absolutePos(block);
        Vec3 hit = Vec3.atCenterOf(abs).relative(face, 0.5);
        FNItems.SET_NET.get().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, abs, false)));
    }

    /** Puts count more Set Nets in the player's inventory. */
    private static void giveNets(Player player, int count) {
        for (int i = 0; i < count; i++) player.getInventory().add(new ItemStack(FNItems.SET_NET.get()));
    }

    private static int netsIn(Player player) {
        int n = 0;
        for (ItemStack s : player.getInventory().items) if (s.is(FNItems.SET_NET.get())) n += s.getCount();
        return n;
    }

    /** Uses the held Set Net on the top face of a block. */
    private static void click(GameTestHelper h, Player player, BlockPos onTopOf) {
        BlockPos abs = h.absolutePos(onTopOf);
        Vec3 hit = Vec3.atCenterOf(abs).relative(Direction.UP, 0.5);
        FNItems.SET_NET.get().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, abs, false)));
    }

    /**
     * A net strung between two ends is one net: every block between them, the head at the west end however it was
     * strung, one catch for the whole net sized by its length, and breaking any block takes all of it down and gives
     * back one Set Net. A diagonal second end is refused.
     */
    @GameTest(template = T)
    public static void setNetSpansTwoEnds(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 7);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));

        // diagonal: refused, the first end stays picked and nothing is placed
        click(h, player, new BlockPos(3, 1, 7));
        click(h, player, new BlockPos(5, 1, 8));
        check(h, !h.getBlockState(new BlockPos(3, 2, 7)).is(FNBlocks.SET_NET.get()), "a diagonal net was placed");
        check(h, SetNetItem.startOf(player.getMainHandItem(), h.getLevel()) != null, "the first end was lost after a refused second end");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));

        // with only 6 nets a 6-long net can only be 1 high: here it gets 18 for the full 3
        giveNets(player, 17);
        // east end first, picked up the side of the east wall 3 blocks high, then the west end on the bed
        clickFace(h, player, new BlockPos(9, 4, 5), Direction.WEST);
        click(h, player, new BlockPos(3, 1, 5));
        // it reaches from the bed up to the end picked on the wall: 3 high, one block of water above it
        for (int x = 3; x <= 8; x++) {
            for (int y = 2; y <= 4; y++) check(h, h.getBlockState(new BlockPos(x, y, 5)).is(FNBlocks.SET_NET.get()), "no net block at x=" + x + " y=" + y);
            check(h, !h.getBlockState(new BlockPos(x, 5, 5)).is(FNBlocks.SET_NET.get()), "the net reaches the surface at x=" + x);
        }
        check(h, netsIn(player) == 0, "an 18-block net should use 18 Set Nets, " + netsIn(player) + " left");
        SetNetBlockEntity head = h.getBlockEntity(new BlockPos(3, 2, 5));
        check(h, head.isHead() && head.length() == 6 && head.height() == 3, "the west end is not the head of a 6 by 3 net");
        check(h, head.container().getContainerSize() == 54, "an 18-block net should hold 6 rows, got " + head.container().getContainerSize());
        SetNetBlockEntity part = h.getBlockEntity(new BlockPos(7, 4, 5));
        check(h, !part.isHead() && part.head() == head, "a middle block does not lead to the head");

        check(h, new ItemStack(FNItems.SET_NET.get()).getMaxStackSize() == 32, "Set Nets should stack to 32");
        // one block's worth of wear and a bit (70 catches): one Set Net is used up
        try {
            Field wear = SetNetBlockEntity.class.getDeclaredField("damage");
            wear.setAccessible(true);
            wear.setInt(head, SetNetBlockEntity.maxDamage() + 6);
        } catch (ReflectiveOperationException e) {
            h.fail(e.toString());
        }
        // break the middle: the whole net comes down, water comes back, its Set Nets drop
        h.getLevel().destroyBlock(h.absolutePos(new BlockPos(6, 3, 5)), true);
        for (int x = 3; x <= 8; x++) {
            for (int y = 2; y <= 4; y++) check(h, !h.getBlockState(new BlockPos(x, y, 5)).is(FNBlocks.SET_NET.get()), "net block left at x=" + x + " y=" + y);
        }
        check(h, h.getBlockState(new BlockPos(3, 2, 5)).getFluidState().isSource(), "water did not come back at the end");
        int nets = 0;
        for (ItemEntity item : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(0, 0, 0))).inflate(16))) {
            if (item.getItem().is(FNItems.SET_NET.get())) nets += item.getItem().getCount();
        }
        check(h, nets == 17, "expected 17 Set Nets back (18 less one worn out), got " + nets);
        h.succeed();
    }

    /** A net strung end to end with another joins it: one net, one catch, both catches kept. */
    @GameTest(template = T)
    public static void setNetsJoinEndToEnd(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 8);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));
        giveNets(player, 30);
        // the east half first
        click(h, player, new BlockPos(6, 1, 5));
        click(h, player, new BlockPos(8, 1, 5));
        SetNetBlockEntity east = h.getBlockEntity(new BlockPos(6, 2, 5));
        check(h, east.isHead() && east.length() == 3, "the first net should be 3 long");
        east.container().addItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tfc:food/bluegill")), 2));
        // then the west half, ending right where the first one starts
        click(h, player, new BlockPos(3, 1, 5));
        click(h, player, new BlockPos(5, 1, 5));
        SetNetBlockEntity head = h.getBlockEntity(new BlockPos(3, 2, 5));
        check(h, head.isHead() && head.length() == 6 && head.height() == 1, "the two nets did not join into one 6 long net");
        SetNetBlockEntity old = h.getBlockEntity(new BlockPos(6, 2, 5));
        check(h, !old.isHead() && old.head() == head, "the first net's head does not lead to the joined net");
        int fish = 0;
        for (int i = 0; i < head.container().getContainerSize(); i++) fish += head.container().getItem(i).getCount();
        check(h, fish == 2, "the first net's catch was lost in the join, " + fish + " left");
        h.succeed();
    }

    /** Nets join whatever their shapes: a low piece and a tall piece beside it make one net of both. */
    @GameTest(template = T)
    public static void setNetsJoinIntoAnyShape(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 7);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));
        giveNets(player, 20);
        // a low piece, 3 long and 1 high, on the bed
        click(h, player, new BlockPos(3, 1, 5));
        click(h, player, new BlockPos(5, 1, 5));
        // a tall piece beside it, from the bed up the side of the east wall: 3 long and 3 high
        click(h, player, new BlockPos(6, 1, 5));
        clickFace(h, player, new BlockPos(9, 4, 5), Direction.WEST);
        SetNetBlockEntity head = h.getBlockEntity(new BlockPos(3, 2, 5));
        check(h, head.isHead() && head.blocks() == 12, "the low and tall pieces should be one net of 12 blocks, the head has " + head.blocks());
        SetNetBlockEntity corner = h.getBlockEntity(new BlockPos(8, 4, 5));
        check(h, corner.head() == head, "the tall piece's top corner is not part of the joined net");
        check(h, !h.getBlockState(new BlockPos(4, 3, 5)).is(FNBlocks.SET_NET.get()), "the low piece grew taller");
        h.succeed();
    }

    /** A net can't be strung through another: the second one is refused and the first is left as it was. */
    @GameTest(template = T)
    public static void setNetsDoNotOverlap(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 8);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));
        giveNets(player, 20);
        // one net running north-south
        click(h, player, new BlockPos(5, 1, 3));
        click(h, player, new BlockPos(5, 1, 8));
        SetNetBlockEntity first = h.getBlockEntity(new BlockPos(5, 2, 3));
        int before = netsIn(player);
        // one running east-west straight across it
        click(h, player, new BlockPos(3, 1, 5));
        click(h, player, new BlockPos(8, 1, 5));
        check(h, netsIn(player) == before, "a net was strung through another one");
        check(h, first.blocks() == 6, "the first net changed: " + first.blocks() + " blocks");
        check(h, !h.getBlockState(new BlockPos(3, 2, 5)).is(FNBlocks.SET_NET.get()), "part of the crossing net was placed");
        h.succeed();
    }

    /** In a river, a net across the current catches in full, a slanted one too, and one along it far less. */
    @GameTest(template = T)
    public static void setNetFacesTheCurrent(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 8);
        BlockPos lo = h.absolutePos(new BlockPos(2, 2, 2)), hi = h.absolutePos(new BlockPos(9, 5, 9));
        runCommand(h, "fill " + lo.getX() + " " + lo.getY() + " " + lo.getZ() + " " + hi.getX() + " " + hi.getY() + " " + hi.getZ()
            + " tfc:fluid/river_water[flow=s]");
        BlockPos at = new BlockPos(5, 2, 5);
        // running east-west, across a current flowing south
        h.setBlock(at, FNBlocks.SET_NET.get().defaultBlockState().setValue(SetNetBlock.FACING, Direction.NORTH));
        double across = SetNetBlockEntity.currentFactor(h.getLevel(), h.absolutePos(at), h.getBlockState(at));
        // running north-south, along it
        h.setBlock(at, FNBlocks.SET_NET.get().defaultBlockState().setValue(SetNetBlock.FACING, Direction.EAST));
        double along = SetNetBlockEntity.currentFactor(h.getLevel(), h.absolutePos(at), h.getBlockState(at));
        check(h, across > 0.99, "a net across the current should catch in full, got " + across);
        check(h, Math.abs(along - FNConfig.ALONG_CURRENT_MULTIPLIER.get()) < 0.01, "a net along the current should catch at alongCurrentMultiplier, got " + along);
        // a slanted current (south-east): either way the net catches in full
        runCommand(h, "fill " + lo.getX() + " " + lo.getY() + " " + lo.getZ() + " " + hi.getX() + " " + hi.getY() + " " + hi.getZ()
            + " tfc:fluid/river_water[flow=se] replace tfc:fluid/river_water");
        double slant = SetNetBlockEntity.currentFactor(h.getLevel(), h.absolutePos(at), h.getBlockState(at));
        check(h, slant > 0.99, "a net 45 degrees to the current should catch in full, got " + slant);
        h.succeed();
    }

    /**
     * Fish don't treat a net as a wall: with a net filling the pool from bed to surface, a fish on one side still
     * finds a path to the other (and with stone in its place it can't, so the check means something).
     */
    @GameTest(template = T)
    public static void fishSwimThroughNets(GameTestHelper h) {
        pool(h, Blocks.WATER, 2, 2, 8);
        for (int z = 2; z <= 9; z++) {
            for (int y = 2; y <= 5; y++) {
                h.setBlock(new BlockPos(5, y, z), FNBlocks.SET_NET.get().defaultBlockState()
                    .setValue(SetNetBlock.FACING, Direction.EAST).setValue(SetNetBlock.FLUID, SetNetBlock.FLUID.keyFor(net.minecraft.world.level.material.Fluids.WATER)));
            }
        }
        EntityType<?> bluegill = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("tfc:bluegill"));
        net.minecraft.world.entity.Mob fish = (net.minecraft.world.entity.Mob) h.spawn(bluegill, new Vec3(3.5, 3.5, 5.5));
        fish.setNoAi(true);
        BlockPos target = h.absolutePos(new BlockPos(8, 3, 5));
        // a few ticks first: a fish's navigation only plans once it knows it is in water
        h.runAfterDelay(5, () -> {
            net.minecraft.world.level.pathfinder.Path path = fish.getNavigation().createPath(target, 0);
            check(h, path != null && path.canReach(), "a fish found no way through the nets: " + path);
            // the same wall in stone: no way through
            for (int z = 2; z <= 9; z++) {
                for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(5, y, z), Blocks.STONE);
            }
            net.minecraft.world.level.pathfinder.Path blocked = fish.getNavigation().createPath(target, 0);
            check(h, blocked == null || !blocked.canReach(), "the stone check found a way through, so the test proves nothing");
            fish.discard();
            h.succeed();
        });
    }

    /** A live fish that swims into a set net is caught in it, and the net draws it. */
    @GameTest(template = T)
    public static void setNetCatchesSwimmingFish(GameTestHelper h) throws Exception {
        pool(h, Blocks.WATER, 2, 2, 8);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FNItems.SET_NET.get()));
        giveNets(player, 9);
        click(h, player, new BlockPos(3, 1, 5));
        click(h, player, new BlockPos(7, 1, 5));
        SetNetBlockEntity head = h.getBlockEntity(new BlockPos(3, 2, 5));
        EntityType<?> bluegill = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("tfc:bluegill"));
        Entity fish = h.spawn(bluegill, new Vec3(5.5, 2.4, 5.5));
        call(head, SetNetBlockEntity.class, "catchSwimmers", new Class<?>[] {ServerLevel.class}, h.getLevel());
        check(h, fish.isRemoved(), "a bluegill in the netting swam free");
        int caught = 0;
        for (int i = 0; i < head.container().getContainerSize(); i++) caught += head.container().getItem(i).getCount();
        check(h, caught > 0, "the net took the bluegill but holds nothing");
        check(h, head.shownList().contains("e:tfc:bluegill"), "the net does not draw the bluegill it caught: " + head.shownList());
        h.succeed();
    }

    /** Boats and swimmers pass: the placed net has no collision in any water. */
    @GameTest(template = T)
    public static void setNetHasNoCollision(GameTestHelper h) {
        pool(h, Blocks.WATER, 4, 4, 3);
        BlockState state = FNBlocks.SET_NET.get().defaultBlockState();
        h.setBlock(5, 2, 5, state);
        BlockPos abs = h.absolutePos(new BlockPos(5, 2, 5));
        check(h, h.getLevel().getBlockState(abs).getCollisionShape(h.getLevel(), abs).isEmpty(), "set net has a collision shape");
        h.succeed();
    }

    /** Time spent away counts: a net that last checked long ago catches several fish and wears for each. */
    @GameTest(template = T)
    public static void setNetCatchesUp(GameTestHelper h) throws Exception {
        pool(h, Blocks.WATER, 4, 4, 5);
        place(h, h.makeMockPlayer(GameType.SURVIVAL), new BlockPos(6, 1, 6));
        check(h, h.getBlockState(new BlockPos(6, 2, 6)).is(FNBlocks.SET_NET.get()), "set net not placed");
        SetNetBlockEntity net = h.getBlockEntity(new BlockPos(6, 2, 6));
        BlockPos abs = h.absolutePos(new BlockPos(6, 2, 6));

        float fits = 0;
        for (var e : CatchTable.entries()) fits += weightAt(e.getValue(), h.getLevel(), abs, CatchRoller.SET_NET, WaterType.FRESH, 3, null);
        check(h, fits > 0, "no catch entry fits fresh water at the test spot (climate there: "
            + Climate.getAverageTemperature(h.getLevel(), abs) + " C)");

        Field last = SetNetBlockEntity.class.getDeclaredField("lastTick");
        last.setAccessible(true);
        last.setLong(net, Calendars.SERVER.getTicks() - FNConfig.CATCH_UP_CAP.get());
        // seasons are another test's job: with them off, the count depends only on the rate
        double offSeason = FNConfig.OFF_SEASON_MULTIPLIER.get();
        FNConfig.OFF_SEASON_MULTIPLIER.set(1.0);
        try {
            call(net, SetNetBlockEntity.class, "check", new Class<?>[] {ServerLevel.class}, h.getLevel());
        } finally {
            FNConfig.OFF_SEASON_MULTIPLIER.set(offSeason);
        }

        int fish = 0;
        for (int i = 0; i < net.container().getContainerSize(); i++) fish += net.container().getItem(i).getCount();
        // one block for three days at two a day: about 6, and one catch-up check spreads that 0.5 to 1.5 times
        check(h, fish >= 3 && fish <= 9, "expected about 6 fish from one block over three days, got " + fish);
        check(h, net.getDamage() > 0, "net did not wear while catching");
        h.succeed();
    }

    // ---------- seasons ----------

    /** An entry out of season keeps offSeasonMultiplier of its weight; in season it keeps all of it. */
    @GameTest(template = T)
    public static void offSeasonWeight(GameTestHelper h) throws Exception {
        BlockPos abs = h.absolutePos(new BlockPos(4, 2, 4));
        float mult = FNConfig.OFF_SEASON_MULTIPLIER.get().floatValue();
        int seasonal = 0;
        for (var e : CatchTable.entries()) {
            CatchEntry entry = e.getValue();
            for (WaterType water : WaterType.values()) {
                float any = weightAt(entry, h.getLevel(), abs, CatchRoller.SET_NET, water, 10, null);
                if (any <= 0) continue;
                float july = weightAt(entry, h.getLevel(), abs, CatchRoller.SET_NET, water, 10, Month.JULY);
                float january = weightAt(entry, h.getLevel(), abs, CatchRoller.SET_NET, water, 10, Month.JANUARY);
                boolean inJuly = Math.abs(july - any) < 1e-4f, inJan = Math.abs(january - any) < 1e-4f;
                check(h, inJuly || Math.abs(july - any * mult) < 1e-4f, e.getKey() + ": July weight " + july + " is neither full nor off-season");
                check(h, inJan || Math.abs(january - any * mult) < 1e-4f, e.getKey() + ": January weight " + january + " is neither full nor off-season");
                if (inJuly != inJan) seasonal++;
            }
        }
        check(h, seasonal > 0, "no entry fitting the test spot changes with the season, so nothing was tested");
        h.succeed();
    }

    /**
     * Over many rolls, the share of rolls that catch anything matches the in-season share of the fitting weight
     * (all of it in season, offSeasonMultiplier with every fish out of season). Checked in two months half a
     * year apart, so at least one of them has fish out of season.
     */
    @GameTest(template = T, timeoutTicks = 400)
    public static void offSeasonCatchRate(GameTestHelper h) throws Exception {
        pool(h, Blocks.WATER, 4, 4, 5);
        BlockPos abs = h.absolutePos(new BlockPos(6, 2, 6));
        ServerLevel level = h.getLevel();
        RandomSource random = RandomSource.create(42);
        boolean north = SolarCalculator.getInNorthernHemisphere(abs, level);
        StringBuilder report = new StringBuilder();
        boolean sawOffSeason = false;
        for (int half = 0; half < 2; half++) {
            if (half == 1) runCommand(h, "time add months 6");
            Month month = Calendars.SERVER.getHemispheralCalendarMonthOfYear(north);
            float in = 0, now = 0;
            for (var e : CatchTable.entries()) {
                in += weightAt(e.getValue(), level, abs, CatchRoller.SET_NET, WaterType.FRESH, 3, null);
                now += weightAt(e.getValue(), level, abs, CatchRoller.SET_NET, WaterType.FRESH, 3, month);
            }
            check(h, in > 0, "no catch entry fits fresh water at the test spot");
            double expected = now / in;
            if (expected < 0.999) sawOffSeason = true;
            int n = 4000, caught = 0;
            for (int i = 0; i < n; i++) {
                if (!CatchRoller.roll(level, abs, CatchRoller.SET_NET, WaterType.FRESH, 3, random, null).isEmpty()) caught++;
            }
            double got = caught / (double) n;
            double sigma = Math.sqrt(Math.max(1e-6, expected * (1 - expected) / n));
            report.append(month).append(": expected ").append(String.format("%.3f", expected)).append(" got ").append(String.format("%.3f", got)).append("; ");
            check(h, Math.abs(got - expected) < 4 * sigma + 0.005, "catch rate off: " + report);
        }
        runCommand(h, "time add months 6");
        check(h, sawOffSeason, "neither month had fish out of season: " + report);
        h.succeed();
    }

    // ---------- cast net ----------

    /** The cast net takes live fish swimming in fresh, river and salt water (fresh and river were missed before 1.0.1). */
    @GameTest(template = T)
    public static void castNetCatchesFreshWaterFish(GameTestHelper h) throws Exception {
        castNetCatches(h, Blocks.WATER, "tfc:bluegill");
    }

    @GameTest(template = T)
    public static void castNetCatchesRiverFish(GameTestHelper h) throws Exception {
        castNetCatches(h, block("tfc:fluid/river_water"), "tfc:bluegill");
    }

    @GameTest(template = T)
    public static void castNetCatchesSaltWaterFish(GameTestHelper h) throws Exception {
        castNetCatches(h, block("tfc:fluid/salt_water"), "tfc:cod");
    }

    @SuppressWarnings("unchecked")
    /** Two kinds of fish caught in one throw: both are in the catch and both are drawn in the net. */
    @GameTest(template = T)
    public static void castNetShowsMixedCatch(GameTestHelper h) {
        pool(h, Blocks.WATER, 4, 4, 7);
        EntityType<?> bluegill = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("tfc:bluegill"));
        EntityType<?> crappie = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("tfc:crappie"));
        h.spawn(bluegill, new Vec3(7.5, 3, 7.5));
        h.spawn(crappie, new Vec3(8.5, 3, 7.0));
        h.runAfterDelay(5, () -> {
            try {
                Player player = h.makeMockPlayer(GameType.SURVIVAL);
                CastNetEntity net = new CastNetEntity(h.getLevel(), player);
                Vec3 at = Vec3.atCenterOf(h.absolutePos(new BlockPos(8, 4, 7)));
                net.setPos(at.x, at.y, at.z);
                h.getLevel().addFreshEntity(net);
                call(net, CastNetEntity.class, "close", new Class<?>[0]);
                List<String> shown = net.getShown();
                check(h, shown.contains("e:tfc:bluegill") && shown.contains("e:tfc:crappie"), "both fish should show in the net, shows " + shown);
                net.discard();
                h.succeed();
            } catch (Exception e) {
                h.fail(e.toString());
            }
        });
    }

    private static void castNetCatches(GameTestHelper h, Block water, String fishId) throws Exception {
        pool(h, water, 4, 4, 7);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(fishId));
        Entity a = h.spawn(type, new Vec3(7.5, 3, 7.5));
        Entity b = h.spawn(type, new Vec3(8.5, 3, 7.0));
        h.runAfterDelay(5, () -> {
            try {
                Player player = h.makeMockPlayer(GameType.SURVIVAL);
                CastNetEntity net = new CastNetEntity(h.getLevel(), player);
                Vec3 at = Vec3.atCenterOf(h.absolutePos(new BlockPos(8, 4, 7)));
                net.setPos(at.x, at.y, at.z);
                h.getLevel().addFreshEntity(net);
                call(net, CastNetEntity.class, "close", new Class<?>[0]);
                List<ItemStack> caught = (List<ItemStack>) get(net, CastNetEntity.class, "caught");
                check(h, a.isRemoved() && b.isRemoved(), "the net left " + fishId + " swimming in " + BuiltInRegistries.BLOCK.getKey(water));
                check(h, !caught.isEmpty(), "the net closed on " + fishId + " but holds nothing");
                check(h, net.getShown().stream().filter(e -> e.equals("e:" + fishId)).count() == 2, "the closed net should show two " + fishId + ", shows " + net.getShown());
                net.discard();
                h.succeed();
            } catch (Exception e) {
                h.fail(e.toString());
            }
        });
    }

    // ---------- mending ----------

    /** One worn net plus jute fiber mends mendPerFiber per fiber. */
    @GameTest(template = T)
    public static void netRepairRecipe(GameTestHelper h) {
        ItemStack net = new ItemStack(FNItems.CAST_NET.get());
        net.set(DataComponents.DAMAGE, 40);
        ItemStack fiber = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tfc:jute_fiber")), 2);
        CraftingInput input = CraftingInput.of(2, 1, List.of(net, new ItemStack(fiber.getItem(), 1)));
        NetRepairRecipe recipe = new NetRepairRecipe(CraftingBookCategory.MISC);
        check(h, recipe.matches(input, h.getLevel()), "net plus fiber does not match the repair recipe");
        ItemStack out = recipe.assemble(input, h.getLevel().registryAccess());
        int expected = 40 - FNConfig.MEND_PER_FIBER.get();
        check(h, out.getDamageValue() == expected, "mended damage " + out.getDamageValue() + ", expected " + expected);
        h.succeed();
    }
}
