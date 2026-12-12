package dev.travelboy.firmanets.registry;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.item.CastNetItem;
import dev.travelboy.firmanets.item.SetNetItem;

/**
 * Items. Durability is fixed here (registration happens before configs load); a pack can change it with KubeJS
 * item modification ({@code maxDamage}).
 */
public final class FNItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(FirmaNets.MOD_ID);

    /** Catches each block of a placed set net takes before it is worn out (Set Nets stack, so this is not item durability). */
    public static final int SET_NET_DURABILITY = 64;
    public static final int CAST_NET_DURABILITY = 48;

    public static final DeferredItem<SetNetItem> SET_NET = ITEMS.register("set_net",
        () -> new SetNetItem(FNBlocks.SET_NET.get(), new Item.Properties().stacksTo(32)));
    public static final DeferredItem<CastNetItem> CAST_NET = ITEMS.register("cast_net",
        () -> new CastNetItem(new Item.Properties().durability(CAST_NET_DURABILITY)));

    private FNItems() {}
}
