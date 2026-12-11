package dev.travelboy.firmanets.registry;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import dev.travelboy.firmanets.FirmaNets;
import dev.travelboy.firmanets.recipe.NetRepairRecipe;

/** The one special recipe: mending a worn net with jute fiber in the crafting grid ({@code firmanets:net_repair}). */
public final class FNRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, FirmaNets.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<NetRepairRecipe>> NET_REPAIR =
        SERIALIZERS.register("net_repair", () -> new SimpleCraftingRecipeSerializer<>(NetRepairRecipe::new));

    private FNRecipes() {}
}
