package dev.travelboy.firmanets;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

/** Tags a pack can edit. */
public final class FNTags {
    /** Items that mend a net (default: tfc:jute_fiber). */
    public static final TagKey<Item> NET_MENDING = TagKey.create(Registries.ITEM, FirmaNets.id("net_mending"));
    /** Nets that the crafting-grid mending recipe accepts. */
    public static final TagKey<Item> MENDABLE_NETS = TagKey.create(Registries.ITEM, FirmaNets.id("mendable_nets"));
    /** Live creatures a Cast Net takes (default: #tfc:small_fish). */
    public static final TagKey<EntityType<?>> CAST_NET_CATCHABLE = TagKey.create(Registries.ENTITY_TYPE, FirmaNets.id("cast_net_catchable"));

    /** Live creatures a Set Net takes when they swim into it (default: #firmanets:cast_net_catchable). */
    public static final TagKey<EntityType<?>> SET_NET_CATCHABLE = TagKey.create(Registries.ENTITY_TYPE, FirmaNets.id("set_net_catchable"));

    /** Water a set net can sit in and a cast net opens in (default: #tfc:any_infinite_water, i.e. fresh, river, salt and spring). */
    public static final TagKey<Fluid> NET_WATER = TagKey.create(Registries.FLUID, FirmaNets.id("net_water"));

    public static boolean isNetWater(net.minecraft.world.level.material.FluidState fluid) {
        return !fluid.isEmpty() && fluid.is(NET_WATER);
    }

    private FNTags() {}
}
