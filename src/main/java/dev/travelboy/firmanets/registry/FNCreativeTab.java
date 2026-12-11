package dev.travelboy.firmanets.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;

public final class FNCreativeTab {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, FirmaNets.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("nets", () -> CreativeModeTab.builder()
        .title(Component.translatable("itemGroup.firmanets"))
        .icon(() -> FNItems.SET_NET.get().getDefaultInstance())
        .displayItems((params, out) -> {
            out.accept(FNItems.SET_NET.get());
            out.accept(FNItems.CAST_NET.get());
        })
        .build());

    private FNCreativeTab() {}
}
