package dev.travelboy.firmanets.catching;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.dries007.tfc.client.overworld.SolarCalculator;
import net.dries007.tfc.common.component.food.FoodCapability;
import net.dries007.tfc.common.entities.Fauna;
import net.dries007.tfc.util.calendar.Calendars;
import net.dries007.tfc.util.calendar.Month;
import net.dries007.tfc.util.climate.Climate;
import net.dries007.tfc.world.placement.ClimatePlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.jetbrains.annotations.Nullable;

import dev.travelboy.firmanets.FNConfig;

/**
 * Picks a catch from the {@link CatchTable} for one spot and works out the items.
 *
 * <p>An entry fits a spot when its method, water type, depth and climate all fit. Climate follows TFC's own
 * spawn rules for fish ({@code ClimatePlacement.isValid}): average temperature adjusted for elevation, and
 * groundwater, or plain average rainfall when the fauna says {@code ignore_rivers}. Months are checked by
 * hemisphere like TFC's {@code Faunas}; out of season an entry keeps {@code offSeasonMultiplier} of its weight.
 */
public final class CatchRoller {
    public static final String SET_NET = "set_net";
    public static final String CAST_NET = "cast_net";

    public static final GameProfile NET_PROFILE = new GameProfile(UUID.fromString("5c1f7f0e-3d0b-4b8e-9d55-6a1c0f2b7e11"), "[Firma Nets]");

    private CatchRoller() {}

    /**
     * One roll of the table. Returns the caught items (empty when nothing fits the spot).
     *
     * @param depth water blocks above the spot
     * @param player who gets the kill for entity loot tables (a fake player when null)
     */
    public static List<ItemStack> roll(ServerLevel level, BlockPos pos, String method, WaterType water, int depth,
                                       RandomSource random, @Nullable Player player) {
        List<CatchEntry> fitting = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        float total = 0;
        boolean north = SolarCalculator.getInNorthernHemisphere(pos, level);
        Month month = Calendars.SERVER.getHemispheralCalendarMonthOfYear(north);

        float inSeasonTotal = 0;
        for (Map.Entry<ResourceLocation, CatchEntry> e : CatchTable.entries()) {
            float base = weightAt(e.getValue(), level, pos, method, water, depth, null);
            if (base <= 0) continue;
            inSeasonTotal += base;
            float w = weightAt(e.getValue(), level, pos, method, water, depth, month);
            if (w > 0) {
                fitting.add(e.getValue());
                weights.add(w);
                total += w;
            }
        }
        if (total <= 0) return List.of();
        // Out-of-season fish lower the chance of any catch, not only the mix: with every fish out of season a
        // roll catches offSeasonMultiplier of the time (a cold lake in winter is slow, not full of off-season fish)
        if (random.nextFloat() * inSeasonTotal >= total) return List.of();

        float pick = random.nextFloat() * total;
        CatchEntry chosen = fitting.getLast();
        for (int i = 0; i < fitting.size(); i++) {
            pick -= weights.get(i);
            if (pick < 0) {
                chosen = fitting.get(i);
                break;
            }
        }
        return itemsFor(chosen, level, pos, player);
    }

    /** The weight an entry has at this spot this month (any month when {@code month} is null), 0 when it can't be caught here. */
    static float weightAt(CatchEntry entry, ServerLevel level, BlockPos pos, String method, WaterType water, int depth, @Nullable Month month) {
        if (!entry.allowsMethod(method) || !entry.allowsWater(water)) return 0;

        @Nullable Fauna fauna = entry.climateFrom().map(Fauna.MANAGER::get).orElse(null);
        @Nullable ClimatePlacement climate = fauna != null ? fauna.climate() : null;

        int minDepth = entry.minDepth().orElse(fauna != null ? Math.max(0, fauna.distanceBelowSeaLevel()) : 0);
        int maxDepth = entry.maxDepth().orElse(Integer.MAX_VALUE);
        if (depth < minDepth || depth > maxDepth) return 0;

        float temperature = Climate.getAverageTemperature(level, pos);
        float minT = entry.minTemperature().orElse(climate != null ? climate.getMinTemp() : -Float.MAX_VALUE);
        float maxT = entry.maxTemperature().orElse(climate != null ? climate.getMaxTemp() : Float.MAX_VALUE);
        if (temperature < minT || temperature > maxT) return 0;

        boolean useRainfall = climate != null && climate.ignoresRivers() && entry.minGroundwater().isEmpty() && entry.maxGroundwater().isEmpty();
        float wetness = useRainfall ? Climate.getAverageRainfall(level, pos) : Climate.getAverageGroundwater(level, pos);
        float minW = entry.minGroundwater().orElse(climate != null ? climate.getMinGroundwater() : -Float.MAX_VALUE);
        float maxW = entry.maxGroundwater().orElse(climate != null ? climate.getMaxGroundwater() : Float.MAX_VALUE);
        if (wetness < minW || wetness > maxW) return 0;

        float weight = entry.weight();
        List<Month> months = entry.months().orElse(fauna != null ? fauna.months() : List.of());
        if (month != null && !months.isEmpty() && !months.contains(month)) {
            weight *= FNConfig.OFF_SEASON_MULTIPLIER.get().floatValue();
        }
        return weight;
    }

    /** The items an entry gives: its result, or else one roll of its entity's loot table as a player kill. */
    public static List<ItemStack> itemsFor(CatchEntry entry, ServerLevel level, BlockPos pos, @Nullable Player player) {
        List<ItemStack> out = new ArrayList<>();
        if (entry.result().isPresent()) {
            out.add(entry.result().get().copy());
        } else if (entry.entity().isPresent()) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(entry.entity().get());
            Entity fish = type.create(level);
            if (fish instanceof LivingEntity living) {
                living.moveTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                out.addAll(lootOf(level, living, player != null ? player : FakePlayerFactory.get(level, NET_PROFILE)));
            }
            if (fish != null) fish.discard();
        }
        out.removeIf(ItemStack::isEmpty);
        out.forEach(FoodCapability::setCreatedNow);
        return out;
    }

    /**
     * How a catch is drawn in a net: "e:&lt;creature&gt;" for the creature it comes from when there is one (TFC's raw fish
     * items {@code tfc:food/<fish>} come from the {@code tfc:<fish>} creature), otherwise "i:&lt;item&gt;".
     */
    public static String shownFor(ItemStack stack) {
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        String path = key.getPath().startsWith("food/") ? key.getPath().substring(5) : key.getPath();
        var creature = ResourceLocation.fromNamespaceAndPath(key.getNamespace(), path);
        if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(creature)) return "e:" + creature;
        return "i:" + key;
    }

    /** Rolls a creature's loot table as if {@code killer} had killed it (TFC fish only drop to player kills). */
    public static List<ItemStack> lootOf(ServerLevel level, LivingEntity creature, Player killer) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(creature.getLootTable());
        DamageSource source = level.damageSources().playerAttack(killer);
        LootParams params = new LootParams.Builder(level)
            .withParameter(LootContextParams.ORIGIN, creature.position())
            .withParameter(LootContextParams.THIS_ENTITY, creature)
            .withParameter(LootContextParams.DAMAGE_SOURCE, source)
            .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, killer)
            .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, killer)
            .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, killer)
            .create(LootContextParamSets.ENTITY);
        List<ItemStack> drops = new ArrayList<>(table.getRandomItems(params));
        drops.removeIf(ItemStack::isEmpty);
        drops.forEach(FoodCapability::setCreatedNow);
        return drops;
    }
}
