package dev.travelboy.firmanets.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.entity.CastNetEntity;

public final class FNEntities {
    public static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, FirmaNets.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CastNetEntity>> CAST_NET = TYPES.register("cast_net",
        () -> EntityType.Builder.<CastNetEntity>of(CastNetEntity::new, MobCategory.MISC)
            .sized(0.5f, 0.25f)
            .clientTrackingRange(6)
            .updateInterval(2)
            .noSave()
            .build("cast_net"));

    private FNEntities() {}
}
