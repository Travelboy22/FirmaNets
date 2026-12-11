package dev.travelboy.firmanets.recipe;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

import dev.travelboy.firmanets.FNConfig;
import dev.travelboy.firmanets.FNTags;
import dev.travelboy.firmanets.registry.FNRecipes;

/**
 * Mending in the crafting grid: one worn net ({@code #firmanets:mendable_nets}) plus one to eight mending items
 * ({@code #firmanets:net_mending}, jute fiber by default). Each restores {@code mendPerFiber} durability.
 * Recipe file: {@code {"type": "firmanets:net_repair"}}.
 */
public class NetRepairRecipe extends CustomRecipe {
    public NetRepairRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return result(input).isPresent();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return result(input).orElse(ItemStack.EMPTY);
    }

    private static java.util.Optional<ItemStack> result(CraftingInput input) {
        ItemStack net = ItemStack.EMPTY;
        int fibers = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack s = input.getItem(i);
            if (s.isEmpty()) continue;
            if (s.is(FNTags.MENDABLE_NETS)) {
                if (!net.isEmpty()) return java.util.Optional.empty();
                net = s;
            } else if (s.is(FNTags.NET_MENDING)) {
                fibers++;
            } else {
                return java.util.Optional.empty();
            }
        }
        if (net.isEmpty() || fibers == 0 || net.getDamageValue() <= 0) return java.util.Optional.empty();
        ItemStack out = net.copyWithCount(1);
        out.setDamageValue(Math.max(0, net.getDamageValue() - fibers * FNConfig.MEND_PER_FIBER.get()));
        return java.util.Optional.of(out);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return FNRecipes.NET_REPAIR.get();
    }
}
