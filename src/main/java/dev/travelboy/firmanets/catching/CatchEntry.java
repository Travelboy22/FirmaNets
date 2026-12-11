package dev.travelboy.firmanets.catching;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.dries007.tfc.util.calendar.Month;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * One entry of the shared TFC catch table ({@code data/<namespace>/tfc_catch/<name>.json}). The same format is
 * read by Hands-On TFC Fishing; each mod ignores the {@code methods} it does not know.
 *
 * <pre>{@code
 * {
 *   "entity": "tfc:salmon",              // optional: live fish this entry stands for (loot table, rod leading)
 *   "result": {"id": "tfc:food/salmon"}, // optional: the item caught; without it the entity's loot table is rolled
 *   "weight": 10,
 *   "water": ["fresh", "river"],        // optional, default all
 *   "climate_from": "tfc:salmon",        // optional: TFC fauna whose temperature, rainfall, months and depth apply
 *   "min_temperature": -8, "max_temperature": 12,   // optional, override climate_from (TFC average, C)
 *   "min_groundwater": 250, "max_groundwater": 500, // optional, override climate_from
 *   "months": ["may", "june"],           // optional, override climate_from; empty or missing = all year
 *   "min_depth": 0, "max_depth": 64,     // optional: water blocks above the spot
 *   "bait": "none",                      // rod only: none, small or large; nets ignore it
 *   "methods": ["set_net", "cast_net", "rod"] // optional, default all
 * }
 * }</pre>
 */
public record CatchEntry(
    Optional<ResourceLocation> entity,
    Optional<ItemStack> result,
    int weight,
    List<WaterType> water,
    Optional<ResourceLocation> climateFrom,
    Optional<Float> minTemperature,
    Optional<Float> maxTemperature,
    Optional<Float> minGroundwater,
    Optional<Float> maxGroundwater,
    Optional<List<Month>> months,
    Optional<Integer> minDepth,
    Optional<Integer> maxDepth,
    String bait,
    List<String> methods
) {
    public static final Codec<CatchEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
        ResourceLocation.CODEC.optionalFieldOf("entity").forGetter(CatchEntry::entity),
        ItemStack.CODEC.optionalFieldOf("result").forGetter(CatchEntry::result),
        Codec.INT.optionalFieldOf("weight", 10).forGetter(CatchEntry::weight),
        WaterType.CODEC.listOf().optionalFieldOf("water", List.of()).forGetter(CatchEntry::water),
        ResourceLocation.CODEC.optionalFieldOf("climate_from").forGetter(CatchEntry::climateFrom),
        Codec.FLOAT.optionalFieldOf("min_temperature").forGetter(CatchEntry::minTemperature),
        Codec.FLOAT.optionalFieldOf("max_temperature").forGetter(CatchEntry::maxTemperature),
        Codec.FLOAT.optionalFieldOf("min_groundwater").forGetter(CatchEntry::minGroundwater),
        Codec.FLOAT.optionalFieldOf("max_groundwater").forGetter(CatchEntry::maxGroundwater),
        Month.CODEC.listOf().optionalFieldOf("months").forGetter(CatchEntry::months),
        Codec.INT.optionalFieldOf("min_depth").forGetter(CatchEntry::minDepth),
        Codec.INT.optionalFieldOf("max_depth").forGetter(CatchEntry::maxDepth),
        Codec.STRING.optionalFieldOf("bait", "none").forGetter(CatchEntry::bait),
        Codec.STRING.listOf().optionalFieldOf("methods", List.of()).forGetter(CatchEntry::methods)
    ).apply(i, CatchEntry::new));

    public boolean allowsMethod(String method) {
        return methods.isEmpty() || methods.contains(method);
    }

    public boolean allowsWater(WaterType type) {
        return water.isEmpty() || water.contains(type);
    }
}
