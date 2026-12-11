package dev.travelboy.firmanets;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/** Tags a pack can edit. */
public final class FNTags {
    /** Items that mend a net (default: tfc:jute_fiber). */
    public static final TagKey<Item> NET_MENDING = TagKey.create(Registries.ITEM, FirmaNets.id("net_mending"));
    /** Nets that the crafting-grid mending recipe accepts. */
    public static final TagKey<Item> MENDABLE_NETS = TagKey.create(Registries.ITEM, FirmaNets.id("mendable_nets"));
    /** Live creatures a Cast Net takes (default: #tfc:small_fish). */
    public static final TagKey<EntityType<?>> CAST_NET_CATCHABLE = TagKey.create(Registries.ENTITY_TYPE, FirmaNets.id("cast_net_catchable"));

    private FNTags() {}
}
