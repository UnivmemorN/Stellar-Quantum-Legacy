package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.function.Consumer;

/**
 * Opt-in trial for the GTSteam 1.9 electronic circuit replacement.
 *
 * <p>When {@code stellar_quantum_steam.circuitReplacement} is {@code true},
 * {@link GTSteamAddon#addRecipes} adds the two component assembler recipes and five bootstrap
 * workbench crafts, and {@link GTSteamAddon#removeRecipes} removes the thirteen native routes they
 * replace. The four ULV bootstrap crafts are the GTQT-Core {@code 7ab5b236}
 * {@code MetaTileEntityLoader.java:222-240} handcrafts; the fifth is a port-designed, trial-only
 * LV input-bus upgrade. The default recipe set and port tiers stay untouched.</p>
 */
public final class CircuitReplacementTrial {

    private static final String PROPERTY = "stellar_quantum_steam.circuitReplacement";

    /** The eleven native workbench routes and two red-alloy assembler routes the trial replaces. */
    public static final List<ResourceLocation> REPLACED_NATIVE_RECIPES = List.of(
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

    /** {@code true} only when the trial property is set to {@code true} on the JVM. */
    public static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    /**
     * Registers the five bootstrap workbench crafts: four GTQT-Core {@code 7ab5b236}
     * {@code MetaTileEntityLoader.java:222-240} handcrafts and one port-designed, trial-only LV
     * input-bus upgrade.
     *
     * @param provider the recipe data provider
     */
    public static void addBootstrapCrafting(Consumer<FinishedRecipe> provider) {
        ItemStack ulvHull = GTMachines.HULL[GTValues.ULV].asStack();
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
