package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * The two LV assembler recipes that produce vacuum tube components in GTSteam 1.9's ULVCircuitChain.
 *
 * <p>Both entries are ordinary assembler recipes: a glass tube, two steel bolts, two wires of the
 * respective copper grade and 144 mB of red alloy yield the component item. The annealed copper
 * variant is the cheaper-per-component path because it returns four components instead of two.
 * The component item itself comes from {@link SteamItems} and is supplied by the caller so this
 * class does not own or register any item.
 *
 * <p>Phase two only: GTM's input lookup ignores ingredient quantities, so these entries collide
 * with the native vacuum tube recipes. They stay disabled until the thermal circuit replacement
 * can also turn the components into usable tubes.
 */
public final class VacuumComponentRecipes {
    private VacuumComponentRecipes() {}

    /**
     * Adds both vacuum tube component recipes.
     *
     * @param provider   the recipe data provider
     * @param components the vacuum tube component item to produce
     */
    public static void addRecipes(Consumer<FinishedRecipe> provider, Item components) {
        // Copper wire variant: 2 components per craft.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("vacuum_tube_components_copper"))
                .inputItems(GTItems.GLASS_TUBE.asStack())
                .inputItems(TagPrefix.bolt, GTMaterials.Steel, 2)
                .inputItems(TagPrefix.wireGtSingle, GTMaterials.Copper, 2)
                .inputFluids(GTMaterials.RedAlloy.getFluid(144))
                .outputItems(new ItemStack(components, 2))
                .duration(200).EUt(30).save(provider);

        // Annealed copper wire variant: same inputs, 4 components per craft.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("vacuum_tube_components_annealed_copper"))
                .inputItems(GTItems.GLASS_TUBE.asStack())
                .inputItems(TagPrefix.bolt, GTMaterials.Steel, 2)
                .inputItems(TagPrefix.wireGtSingle, GTMaterials.AnnealedCopper, 2)
                .inputFluids(GTMaterials.RedAlloy.getFluid(144))
                .outputItems(new ItemStack(components, 4))
                .duration(200).EUt(30).save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
