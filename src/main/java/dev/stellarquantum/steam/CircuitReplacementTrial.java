package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.function.Consumer;

/**
 * The permanent GTSteam 1.9 electronic circuit replacement.
 *
 * <p>The replacement is part of the shipped progression instead of an opt-in trial. Every server
 * adds the two component assembler recipes and five bootstrap workbench crafts through
 * {@link GTSteamAddon#addRecipes} and removes the thirteen native routes they supersede through
 * {@link GTSteamAddon#removeRecipes}. No JVM switch can turn it off: the former
 * {@code stellar_quantum_steam.circuitReplacement} flag is retired and {@link #enabled()} always
 * returns {@code true}.</p>
 *
 * <p>The four ULV bootstrap crafts are the GTQT-Core {@code 7ab5b236}
 * {@code MetaTileEntityLoader.java:222-240} handcrafts; the fifth is a port-designed LV input-bus
 * upgrade. The default recipe set and port tiers stay untouched outside the replacement epoch.</p>
 *
 * <p>The Gradle selectors {@code -PcircuitTrial=true} and {@code -PbronzePressureTrial=true} are
 * still accepted, but only to create the isolated GameTest namespace, world and wall-clock budget
 * used by the historical trial suites. They select a test launch, not the production recipes, and
 * they set no JVM product property.</p>
 */
public final class CircuitReplacementTrial {

    /** The eleven native workbench routes and two red-alloy assembler routes the replacement supersedes. */
    public static final List<ResourceLocation> REPLACED_NATIVE_RECIPES = List.of(
            gtceu("shaped/ulv_machine_hull"),
            gtceu("shaped/coated_board"),
            gtceu("shapeless/coated_board_1x"),
            gtceu("shaped/basic_circuit_board"),
            gtceu("shaped/electronic_circuit_lv"),
            gtceu("shaped/electronic_circuit_mv"),
            gtceu("shaped/resistor_wire"),
            gtceu("shaped/resistor_wire_fine"),
            gtceu("shaped/resistor_wire_charcoal"),
            gtceu("shaped/resistor_wire_fine_charcoal"),
            gtceu("shaped/resistor_wire_carbon"),
            gtceu("shaped/resistor_wire_fine_carbon"),
            gtceu("assembler/vacuum_tube_red_alloy"),
            gtceu("assembler/vacuum_tube_red_alloy_annealed"));

    private CircuitReplacementTrial() {}

    /**
     * The permanent replacement epoch is always active. Retained as a stable query for callers;
     * there is no property or configuration value that can make it return {@code false}.
     */
    public static boolean enabled() {
        return true;
    }

    /**
     * Registers the five bootstrap workbench crafts: four GTQT-Core {@code 7ab5b236}
     * {@code MetaTileEntityLoader.java:222-240} handcrafts and one port-designed LV input-bus
     * upgrade.
     *
     * @param provider the recipe data provider
     */
    public static void addBootstrapCrafting(Consumer<FinishedRecipe> provider) {
        ItemStack ulvHull = GTMachines.HULL[GTValues.ULV].asStack();
        // GTQT 1.8.7 player reference: bare red-alloy wires allow the first rubber machines.
        VanillaRecipeHelper.addShapedRecipe(provider, addon("ulv_machine_hull"), ulvHull,
                "RIR", "WMW", "RIR",
                'R', ChemicalHelper.get(TagPrefix.plate, GTMaterials.RedAlloy),
                'I', ChemicalHelper.get(TagPrefix.plate, GTMaterials.Iron),
                'W', ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.RedAlloy),
                'M', GTBlocks.MACHINE_CASING_ULV.asStack());
        ItemStack chest = new ItemStack(Blocks.CHEST);
        ItemStack glass = new ItemStack(Blocks.GLASS);

        // Source patterns "MC"/"hc" and "MC"/"ch": h = hard hammer, c = crowbar.
        VanillaRecipeHelper.addShapedRecipe(provider, addon("trial_ulv_item_import_bus"),
                GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack(),
                "MC", "hc",
                'M', ulvHull,
                'C', chest);
        VanillaRecipeHelper.addShapedRecipe(provider, addon("trial_ulv_item_export_bus"),
                GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack(),
                "MC", "ch",
                'M', ulvHull,
                'C', chest);
        VanillaRecipeHelper.addShapedRecipe(provider, addon("trial_ulv_fluid_import_hatch"),
                GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV].asStack(),
                "MC", "hc",
                'M', ulvHull,
                'C', glass);
        VanillaRecipeHelper.addShapedRecipe(provider, addon("trial_ulv_fluid_export_hatch"),
                GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV].asStack(),
                "MC", "ch",
                'M', ulvHull,
                'C', glass);
        VanillaRecipeHelper.addShapedRecipe(provider, addon("trial_lv_item_import_bus"),
                GTMachines.ITEM_IMPORT_BUS[GTValues.LV].asStack(),
                "BHw",
                'B', GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack(),
                'H', GTBlocks.MACHINE_CASING_LV.asStack());
    }

    private static ResourceLocation addon(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }
}
