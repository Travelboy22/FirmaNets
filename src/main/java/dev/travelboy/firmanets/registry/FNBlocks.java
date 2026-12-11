package dev.travelboy.firmanets.registry;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.block.SetNetBlock;

/** Blocks: only the placed Set Net. */
public final class FNBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(FirmaNets.MOD_ID);

    public static final DeferredBlock<SetNetBlock> SET_NET = BLOCKS.register("set_net", () -> new SetNetBlock(
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOL)
            .strength(0.5f)
            .sound(SoundType.WOOL)
            .noOcclusion()
            .noCollission()
            .pushReaction(PushReaction.DESTROY)));

    private FNBlocks() {}
}
