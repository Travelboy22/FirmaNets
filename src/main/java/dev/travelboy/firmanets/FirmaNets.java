package dev.travelboy.firmanets;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

import dev.travelboy.firmanets.catching.CatchTable;
import dev.travelboy.firmanets.registry.FNBlockEntities;
import dev.travelboy.firmanets.registry.FNBlocks;
import dev.travelboy.firmanets.registry.FNCreativeTab;
import dev.travelboy.firmanets.registry.FNEntities;
import dev.travelboy.firmanets.registry.FNItems;
import dev.travelboy.firmanets.registry.FNRecipes;

/**
 * Firma Nets: fishing nets for TerraFirmaCraft.
 *
 * <p>Two nets:
 * <ul>
 *   <li>The Set Net ({@link dev.travelboy.firmanets.block.SetNetBlock}), a waterlogged block with no collision that
 *       sits below the surface and catches fish over time from the catch table, so boats pass over it.</li>
 *   <li>The Cast Net ({@link dev.travelboy.firmanets.item.CastNetItem} and
 *       {@link dev.travelboy.firmanets.entity.CastNetEntity}), thrown into water to take the live fish where it
 *       lands plus a chance at a catch-table roll.</li>
 * </ul>
 *
 * <p>What can be caught where is data: {@code data/<any namespace>/tfc_catch/*.json}, loaded by
 * {@link CatchTable}. The format is shared with Hands-On TFC Fishing. Entries can take their climate straight from
 * TFC's own fauna data ({@code climate_from}), so a pack's fauna edits carry over.
 */
@Mod(FirmaNets.MOD_ID)
public class FirmaNets {
    public static final String MOD_ID = "firmanets";
    public static final Logger LOGGER = LogUtils.getLogger();

    public FirmaNets(IEventBus modBus, ModContainer container) {
        FNBlocks.BLOCKS.register(modBus);
        FNItems.ITEMS.register(modBus);
        FNBlockEntities.TYPES.register(modBus);
        FNEntities.TYPES.register(modBus);
        FNRecipes.SERIALIZERS.register(modBus);
        FNCreativeTab.TABS.register(modBus);

        container.registerConfig(ModConfig.Type.SERVER, FNConfig.SERVER_SPEC);

        NeoForge.EVENT_BUS.addListener(this::addReloadListeners);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new CatchTable());
    }
}
