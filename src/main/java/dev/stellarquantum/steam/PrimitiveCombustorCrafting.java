package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Consumer;

/**
 * Workbench recipes of the primitive combustor batch, taken verbatim from the GTSteam 1.9
 * {@code MiscRecipes.CasingRecipes} and {@code MachineRecipes.HeatMultiblockRecipes}
 * (source lines 163-194 and 151-173).
 *
 * <p>Casings:</p>
 * <ul>
 *     <li>{@code low_pressure_tank}: {@code PhP / QFQ / PwP} with iron screws, steel plates and
 *     a steel frame, one block;</li>
 *     <li>{@code high_pressure_tank}: the same pattern with galvanized steel plates and frame,
 *     one block;</li>
 *     <li>{@code item_firebox}: {@code PSP / SFS / PSP} with steel small gears, a galvanized
 *     steel frame and steel sticks, {@code casingsPerCraft} blocks;</li>
 *     <li>{@code fluid_firebox}: the same pattern with steel small fluid pipes,
 *     {@code casingsPerCraft} blocks.</li>
 * </ul>
 *
 * <p>Controllers use {@code PSP / SAS / PSP}: low pressure builds take steel plates and the
 * ULV circuit tag around their matching firebox, high pressure builds take galvanized steel
 * plates and the LV circuit tag around the matching low pressure controller (the source
 * "upgrade donor"). The heat hatch workbench recipes belong to the separate survival-access
 * batch, not to this class.</p>
 */
public final class PrimitiveCombustorCrafting {

    private PrimitiveCombustorCrafting() {}

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        VanillaRecipeHelper.addShapedRecipe(provider, id("low_pressure_tank"),
                PrimitiveCombustorBlocks.LOW_PRESSURE_TANK.asStack(),
                "PhP", "QFQ", "PwP",
                'P', material(TagPrefix.screw, GTMaterials.Iron),
                'Q', material(TagPrefix.plate, GTMaterials.Steel),
                'F', material(TagPrefix.frameGt, GTMaterials.Steel));

        VanillaRecipeHelper.addShapedRecipe(provider, id("high_pressure_tank"),
                PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.asStack(),
                "PhP", "QFQ", "PwP",
                'P', material(TagPrefix.screw, GTMaterials.Iron),
                'Q', material(TagPrefix.plate, SteamBasicMaterials.GALVANIZED_STEEL),
                'F', material(TagPrefix.frameGt, SteamBasicMaterials.GALVANIZED_STEEL));

        VanillaRecipeHelper.addShapedRecipe(provider, id("item_firebox"),
                new ItemStack(PrimitiveCombustorBlocks.ITEM_FIREBOX.get(),
                        ConfigHolder.INSTANCE.recipes.casingsPerCraft),
                "PSP", "SFS", "PSP",
                'P', material(TagPrefix.gearSmall, GTMaterials.Steel),
                'F', material(TagPrefix.frameGt, SteamBasicMaterials.GALVANIZED_STEEL),
                'S', material(TagPrefix.rod, GTMaterials.Steel));

        VanillaRecipeHelper.addShapedRecipe(provider, id("fluid_firebox"),
                new ItemStack(PrimitiveCombustorBlocks.FLUID_FIREBOX.get(),
                        ConfigHolder.INSTANCE.recipes.casingsPerCraft),
                "PSP", "SFS", "PSP",
                'P', material(TagPrefix.pipeSmallFluid, GTMaterials.Steel),
                'F', material(TagPrefix.frameGt, SteamBasicMaterials.GALVANIZED_STEEL),
                'S', material(TagPrefix.rod, GTMaterials.Steel));

        addController(provider, "low_pressure_solid_combustor", PrimitiveCombustors.LOW_PRESSURE_SOLID,
                GTMaterials.Steel, CustomTags.ULV_CIRCUITS,
                new ItemStack(PrimitiveCombustorBlocks.ITEM_FIREBOX.get()));
        addController(provider, "low_pressure_fluid_combustor", PrimitiveCombustors.LOW_PRESSURE_FLUID,
                GTMaterials.Steel, CustomTags.ULV_CIRCUITS,
                new ItemStack(PrimitiveCombustorBlocks.FLUID_FIREBOX.get()));
        addController(provider, "high_pressure_solid_combustor", PrimitiveCombustors.HIGH_PRESSURE_SOLID,
                SteamBasicMaterials.GALVANIZED_STEEL, CustomTags.LV_CIRCUITS,
                PrimitiveCombustors.LOW_PRESSURE_SOLID.asStack());
        addController(provider, "high_pressure_fluid_combustor", PrimitiveCombustors.HIGH_PRESSURE_FLUID,
                SteamBasicMaterials.GALVANIZED_STEEL, CustomTags.LV_CIRCUITS,
                PrimitiveCombustors.LOW_PRESSURE_FLUID.asStack());
    }

    private static void addController(Consumer<FinishedRecipe> provider, String id,
                                      MultiblockMachineDefinition controller,
                                      Material plateMaterial, Object circuitTag, ItemStack donor) {
        VanillaRecipeHelper.addShapedRecipe(provider, id(id),
                controller.asStack(),
                "PSP", "SAS", "PSP",
                'P', material(TagPrefix.plate, plateMaterial),
                'S', circuitTag,
                'A', donor);
    }

    private static Ingredient material(TagPrefix prefix, Material material) {
        var tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
