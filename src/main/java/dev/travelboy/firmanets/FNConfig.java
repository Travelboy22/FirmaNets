package dev.travelboy.firmanets;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config ({@code <world>/serverconfig/firmanets-server.toml}): every rate and limit of both nets.
 * Read live, so a changed value takes effect at the next net check or throw.
 */
public final class FNConfig {
    public static final ModConfigSpec SERVER_SPEC;

    // Set net
    public static final ModConfigSpec.IntValue TICKS_PER_CATCH;
    public static final ModConfigSpec.IntValue CHECK_INTERVAL;
    public static final ModConfigSpec.IntValue CATCH_UP_CAP;
    public static final ModConfigSpec.IntValue MIN_WATER_ABOVE;
    public static final ModConfigSpec.IntValue FULL_DEPTH;
    public static final ModConfigSpec.DoubleValue SHALLOW_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SALT_WATER_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue ALONG_CURRENT_MULTIPLIER;
    public static final ModConfigSpec.IntValue SHARE_RADIUS;
    public static final ModConfigSpec.DoubleValue SAME_NET_CROWDING;
    public static final ModConfigSpec.IntValue MAX_LENGTH;
    public static final ModConfigSpec.IntValue MAX_HEIGHT;
    public static final ModConfigSpec.IntValue MAX_NET_BLOCKS;
    public static final ModConfigSpec.DoubleValue OFF_SEASON_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue KEEP_FRESH;
    public static final ModConfigSpec.IntValue MEND_PER_FIBER;

    // Cast net
    public static final ModConfigSpec.DoubleValue THROW_MIN_RANGE;
    public static final ModConfigSpec.DoubleValue THROW_MAX_RANGE;
    public static final ModConfigSpec.IntValue FULL_WIND_UP_TICKS;
    public static final ModConfigSpec.DoubleValue CAST_RADIUS;
    public static final ModConfigSpec.IntValue CAST_MAX_FISH;
    public static final ModConfigSpec.DoubleValue CAST_TABLE_CHANCE;
    public static final ModConfigSpec.IntValue CAST_SINK_TICKS;
    public static final ModConfigSpec.IntValue CAST_COOLDOWN;
    public static final ModConfigSpec.IntValue CAST_AUTO_HAUL_TICKS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Set Net: the placed net that catches fish over time").push("set_net");
        TICKS_PER_CATCH = b.comment("Average game ticks per fish for each block of set net in ideal water (full depth, no other nets nearby, in season). 24000 ticks is one day, so the default 12000 is two fish a day per block. Time slept through counts, as TFC's calendar moves on. Range 100 to 1000000.")
            .defineInRange("ticksPerCatch", 12000, 100, 1_000_000);
        CHECK_INTERVAL = b.comment("How often a net works out its catch, in ticks. Catches are the same at any interval; lower only makes them show up sooner. Default 200. Range 20 to 6000.")
            .defineInRange("checkInterval", 200, 20, 6000);
        CATCH_UP_CAP = b.comment("Longest stretch of time, in ticks, a net catches up on when its chunk loads again after you were away. Default 72000 (three days). 0 turns catch-up off. Range 0 to 10000000.")
            .defineInRange("catchUpCap", 72000, 0, 10_000_000);
        MIN_WATER_ABOVE = b.comment("Water blocks that must be above a net to place it, so it is always below the surface and boats pass over it. Default 1. Range 0 to 16.")
            .defineInRange("minWaterAbove", 1, 0, 16);
        FULL_DEPTH = b.comment("Water depth above the net (blocks) at which it catches at full speed. Shallower nets are slowed in steps down to shallowMultiplier. Default 3. Range 1 to 32.")
            .defineInRange("fullDepth", 3, 1, 32);
        SHALLOW_MULTIPLIER = b.comment("Catch speed of a net with only the minimum water above it, rising to full speed at fullDepth. Default 1.0 (depth does not slow a net; it still decides which fish come, such as cod only in deep water). Range 0.0 to 1.0.")
            .defineInRange("shallowMultiplier", 1.0, 0.0, 1.0);
        SALT_WATER_MULTIPLIER = b.comment("Catch speed in salt water, against lakes and rivers. Default 0.5: one fish a day per block where fresh water gives two. Range 0.0 to 4.0.")
            .defineInRange("saltWaterMultiplier", 0.5, 0.0, 4.0);
        ALONG_CURRENT_MULTIPLIER = b.comment("Catch speed of a net lying along a river's current instead of across it. Nets across the flow, or up to 45 degrees off it, catch in full; in between it eases down to this. Default 0.25. Range 0.0 to 1.0.")
            .defineInRange("alongCurrentMultiplier", 0.25, 0.0, 1.0);
        SHARE_RADIUS = b.comment("Net blocks within this many blocks share the fish: a block with n blocks of other nets nearby catches 1/(n+1) as fast. Default 4. 0 turns sharing off. Range 0 to 16.")
            .defineInRange("shareRadius", 4, 0, 16);
        SAME_NET_CROWDING = b.comment("How much the blocks of one long net crowd each other, compared with blocks of another net (1.0). Above 0, a bigger net catches less than its size. Default 0 (every block of a net catches in full). Range 0.0 to 1.0.")
            .defineInRange("sameNetCrowding", 0.0, 0.0, 1.0);
        MAX_LENGTH = b.comment("Longest piece of set net strung at once, in blocks, from one end to the other. Pieces that touch join into one net (see maxNetBlocks). Default 16. Range 1 to 64.")
            .defineInRange("maxLength", 16, 1, 64);
        MAX_HEIGHT = b.comment("Tallest piece of set net strung at once, in blocks: from one end up to the other when one is higher. Default 3. Range 1 to 8.")
            .defineInRange("maxHeight", 3, 1, 8);
        MAX_NET_BLOCKS = b.comment("Most blocks in one net. Nets that touch join into one, of any shape, up to this. Default 64. Range 1 to 256.")
            .defineInRange("maxNetBlocks", 64, 1, 256);
        OFF_SEASON_MULTIPLIER = b.comment("Weight of a fish outside its months (TFC freshwater fish run from May to October, by hemisphere). Default 0.25. 0 means none out of season. Range 0.0 to 1.0.")
            .defineInRange("offSeasonMultiplier", 0.25, 0.0, 1.0);
        KEEP_FRESH = b.comment("Fish in a set net are still alive and do not decay; TFC decay starts when they are taken out. Default true.")
            .define("keepFresh", true);
        MEND_PER_FIBER = b.comment("Durability one jute fiber restores, on a placed net or in the crafting grid (for both nets). Default 16. Range 1 to 1000.")
            .defineInRange("mendPerFiber", 16, 1, 1000);
        b.pop();

        b.comment("Cast Net: the thrown net").push("cast_net");
        THROW_MIN_RANGE = b.comment("Throw distance in blocks with the shortest wind-up. Default 4.0. Range 1.0 to 32.0.")
            .defineInRange("throwMinRange", 4.0, 1.0, 32.0);
        THROW_MAX_RANGE = b.comment("Throw distance in blocks with a full wind-up. Default 12.0. Range 1.0 to 48.0.")
            .defineInRange("throwMaxRange", 12.0, 1.0, 48.0);
        FULL_WIND_UP_TICKS = b.comment("Ticks of holding use for a full-range throw. Default 20. Range 1 to 200.")
            .defineInRange("fullWindUpTicks", 20, 1, 200);
        CAST_RADIUS = b.comment("Radius in blocks of the opened net in the water. Default 2.5. Range 0.5 to 8.0.")
            .defineInRange("radius", 2.5, 0.5, 8.0);
        CAST_MAX_FISH = b.comment("Most live fish one throw can take. Default 4. Range 0 to 64.")
            .defineInRange("maxFish", 4, 0, 64);
        CAST_TABLE_CHANCE = b.comment("Chance of one extra fish from the catch table per throw that lands in water, so a throw is not wasted where no fish swim. Default 0.5. Range 0.0 to 1.0.")
            .defineInRange("tableChance", 0.5, 0.0, 1.0);
        CAST_SINK_TICKS = b.comment("Ticks the net sinks before it closes on the fish. Default 30. Range 1 to 200.")
            .defineInRange("sinkTicks", 30, 1, 200);
        CAST_COOLDOWN = b.comment("Cooldown in ticks after hauling in, before the next throw. Default 40. Range 0 to 1200.")
            .defineInRange("cooldown", 40, 0, 1200);
        CAST_AUTO_HAUL_TICKS = b.comment("A thrown net left this many ticks is hauled in by itself. Default 1200. Range 100 to 72000.")
            .defineInRange("autoHaulTicks", 1200, 100, 72000);
        b.pop();

        SERVER_SPEC = b.build();
    }

    private FNConfig() {}
}
