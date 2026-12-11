package dev.travelboy.firmanets.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.block.SetNetBlockEntity;

public final class FNBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, FirmaNets.MOD_ID);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SetNetBlockEntity>> SET_NET = TYPES.register("set_net",
        () -> BlockEntityType.Builder.of(SetNetBlockEntity::new, FNBlocks.SET_NET.get()).build(null));

    private FNBlockEntities() {}
}
