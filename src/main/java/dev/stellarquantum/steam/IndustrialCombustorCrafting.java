package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Consumer;

/**
 * Workbench recipes of the four sourced industrial combustors, taken verbatim from the GTSteam
 * 1.9 {@code MachineRecipes.HeatMultiblockRecipes} (source lines 175-205).
 *
 * <p>All four use {@code PSP / AXB / PSP}: the tier single cable on all four corners (two in the
 * top row, two in the bottom row), the tier circuit tag in the two middle slots of the top and
 * bottom rows, the matching high pressure solid and fluid combustors as the two donors in the
 * middle row and the matching native firebox in the centre.</p>
 *
 * <p>The two fluid-only combustors have no controller recipe in the pinned source archive, so no
 * recipe is invented here. The user approved modern compatibility recipes for them; those are
 * added separately by the root recipe registry, not by this class.</p>
 */
public final class IndustrialCombustorCrafting {

    private IndustrialCombustorCrafting() {}

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addLarge(provider, IndustrialCombustors.LARGE_BRONZE_COMBUSTOR,
                GTMaterials.Tin, CustomTags.LV_CIRCUITS, new ItemStack(GTBlocks.FIREBOX_BRONZE.get()));
        addLarge(provider, IndustrialCombustors.LARGE_STEEL_COMBUSTOR,
                GTMaterials.Copper, CustomTags.HV_CIRCUITS, new ItemStack(GTBlocks.FIREBOX_STEEL.get()));
        addLarge(provider, IndustrialCombustors.LARGE_TITANIUM_COMBUSTOR,
                GTMaterials.Gold, CustomTags.EV_CIRCUITS, new ItemStack(GTBlocks.FIREBOX_TITANIUM.get()));
        addLarge(provider, IndustrialCombustors.LARGE_TUNGSTENSTEEL_COMBUSTOR,
                GTMaterials.Aluminium, CustomTags.IV_CIRCUITS,
                new ItemStack(GTBlocks.FIREBOX_TUNGSTENSTEEL.get()));
    }

    private static void addLarge(Consumer<FinishedRecipe> provider,
                                 MultiblockMachineDefinition controller, Material cableMaterial,
                                 Object circuitTag, ItemStack firebox) {
        VanillaRecipeHelper.addShapedRecipe(provider, id(controller.getId().getPath()),
                controller.asStack(),
                "PSP", "AXB", "PSP",
                'P', material(TagPrefix.cableGtSingle, cableMaterial),
                'S', circuitTag,
                'A', PrimitiveCombustors.HIGH_PRESSURE_SOLID.asStack(),
                'B', PrimitiveCombustors.HIGH_PRESSURE_FLUID.asStack(),
                'X', firebox);
    }

    private static Ingredient material(TagPrefix prefix, Material material) {
        var tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
