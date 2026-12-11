package dev.travelboy.firmanets.api;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Posted on {@code NeoForge.EVENT_BUS} (server side) whenever a net is about to take a catch: a Set Net's catch
 * ({@code method} "set_net") or a Cast Net hauling in ({@code method} "cast_net"). The item list can be changed
 * in place (add, remove, replace). Cancel it to take nothing; a cancelled set-net catch costs no durability.
 *
 * <p>KubeJS (server script):
 * <pre>{@code
 * NativeEvents.onEvent('dev.travelboy.firmanets.api.NetCatchEvent', e => {
 *   if (e.getMethod() == 'set_net' && e.getPos().getY() < 40) e.setCanceled(true)
 *   e.getItems().add(Item.of('minecraft:kelp'))
 * })
 * }</pre>
 */
public class NetCatchEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final BlockPos pos;
    private final String method;
    @Nullable private final Player player;
    private final List<ItemStack> items;

    public NetCatchEvent(ServerLevel level, BlockPos pos, String method, @Nullable Player player, List<ItemStack> items) {
        this.level = level;
        this.pos = pos;
        this.method = method;
        this.player = player;
        this.items = items;
    }

    public ServerLevel getLevel() { return level; }
    public BlockPos getPos() { return pos; }
    /** "set_net" or "cast_net". */
    public String getMethod() { return method; }
    /** The thrower for a cast net; null for a set net. */
    @Nullable public Player getPlayer() { return player; }
    /** The caught items; a mutable list. */
    public List<ItemStack> getItems() { return items; }
}
