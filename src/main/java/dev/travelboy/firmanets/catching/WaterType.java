package dev.travelboy.firmanets.catching;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import org.jetbrains.annotations.Nullable;

/**
 * The three kinds of water a catch entry can name. Salt is TFC's salt water fluid; river is fresh water in a
 * TFC river (the {@code tfc:river} biome, or next to TFC's flowing river water); everything else that is water is
 * fresh (lakes, ponds, springs).
 */
public enum WaterType implements StringRepresentable {
    FRESH, RIVER, SALT;

    public static final Codec<WaterType> CODEC = StringRepresentable.fromEnum(WaterType::values);

    private static final ResourceLocation SALT_WATER = ResourceLocation.fromNamespaceAndPath("tfc", "salt_water");
    private static final ResourceLocation RIVER_WATER = ResourceLocation.fromNamespaceAndPath("tfc", "river_water");
    private static final ResourceKey<Biome> RIVER_BIOME = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("tfc", "river"));

    @Override
    public String getSerializedName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The water type at {@code pos}, or null when there is no water there. */
    @Nullable
    public static WaterType at(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        if (!dev.travelboy.firmanets.FNTags.isNetWater(fluid)) return null;
        if (isFluid(fluid.getType(), SALT_WATER)) return SALT;
        if (isFluid(fluid.getType(), RIVER_WATER) || level.getBiome(pos).is(RIVER_BIOME)) return RIVER;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= 2; i++) {
                if (isFluid(level.getFluidState(pos.relative(d, i)).getType(), RIVER_WATER)) return RIVER;
            }
        }
        return FRESH;
    }

    private static boolean isFluid(Fluid fluid, ResourceLocation id) {
        ResourceLocation key = BuiltInRegistries.FLUID.getKey(fluid);
        // TFC registers source and flowing variants as <id> and flowing_<id>
        return key.getNamespace().equals(id.getNamespace())
            && (key.getPath().equals(id.getPath()) || key.getPath().equals("flowing_" + id.getPath()));
    }

    /** Water blocks straight above {@code pos} (not counting pos itself), up to {@code max}. */
    public static int depthAbove(Level level, BlockPos pos, int max) {
        int depth = 0;
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int i = 0; i < max; i++) {
            p.move(Direction.UP);
            if (!dev.travelboy.firmanets.FNTags.isNetWater(level.getFluidState(p))) break;
            depth++;
        }
        return depth;
    }
}
