package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Real workbench-recipe validation of the primitive combustor batch and the heat chemical
 * reactor. Every recipe is assembled through the live recipe manager with the audited 1.9
 * material forms and tool keys. The eighteen heat hatch tiers are no longer an audited gap:
 * the survival-access batch added one shaped workbench recipe per tier, so the former absence
 * scan is replaced by an exact presence check against the loaded crafting manager.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalChemistryCraftingTest {

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 200)
    public static void fourControllersFourCasingsAndTheReactorCraftThroughTheRealRecipeManager(
            GameTestHelper helper) {
        ItemStack ironScrew = ChemicalHelper.get(TagPrefix.screw, GTMaterials.Iron);
        ItemStack steelPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel);
        ItemStack steelFrame = ChemicalHelper.get(TagPrefix.frameGt, GTMaterials.Steel);
        ItemStack galvanizedPlate = ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.GALVANIZED_STEEL);
        ItemStack galvanizedFrame = ChemicalHelper.get(TagPrefix.frameGt, SteamBasicMaterials.GALVANIZED_STEEL);
        ItemStack steelGearSmall = ChemicalHelper.get(TagPrefix.gearSmall, GTMaterials.Steel);
        ItemStack steelRod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Steel);
        ItemStack steelSmallPipe = ChemicalHelper.get(TagPrefix.pipeSmallFluid, GTMaterials.Steel);
        ItemStack ulvCircuit = circuit(CustomTags.ULV_CIRCUITS);
        ItemStack lvCircuit = circuit(CustomTags.LV_CIRCUITS);
        ItemStack hammer = gtItem("steel_hammer");
        ItemStack wrench = gtItem("steel_wrench");
        int casingsPerCraft = ConfigHolder.INSTANCE.recipes.casingsPerCraft;

        // Casing source layout PhP / QFQ / PwP: the hammer and wrench are returned as damaged tools.
        assertCraft(helper, grid(ironScrew, hammer, ironScrew,
                steelPlate, steelFrame, steelPlate,
                ironScrew, wrench, ironScrew), "low_pressure_tank",
                PrimitiveCombustorBlocks.LOW_PRESSURE_TANK.asStack(), 1, true);
        assertCraft(helper, grid(ironScrew, hammer, ironScrew,
                galvanizedPlate, galvanizedFrame, galvanizedPlate,
                ironScrew, wrench, ironScrew), "high_pressure_tank",
                PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.asStack(), 1, true);
        // Firebox source layout PSP / SFS / PSP, no tool keys, casingsPerCraft output.
        assertCraft(helper, grid(steelGearSmall, steelRod, steelGearSmall,
                steelRod, galvanizedFrame, steelRod,
                steelGearSmall, steelRod, steelGearSmall), "item_firebox",
                PrimitiveCombustorBlocks.ITEM_FIREBOX.asStack(), casingsPerCraft, false);
        assertCraft(helper, grid(steelSmallPipe, steelRod, steelSmallPipe,
                steelRod, galvanizedFrame, steelRod,
                steelSmallPipe, steelRod, steelSmallPipe), "fluid_firebox",
                PrimitiveCombustorBlocks.FLUID_FIREBOX.asStack(), casingsPerCraft, false);

        // Controller source layout PSP / SAS / PSP with material plate and circuit tags.
        assertCraft(helper, grid(steelPlate, ulvCircuit, steelPlate,
                ulvCircuit, new ItemStack(PrimitiveCombustorBlocks.ITEM_FIREBOX.get()), ulvCircuit,
                steelPlate, ulvCircuit, steelPlate), "low_pressure_solid_combustor",
                PrimitiveCombustors.LOW_PRESSURE_SOLID.asStack(), 1, false);
        assertCraft(helper, grid(steelPlate, ulvCircuit, steelPlate,
                ulvCircuit, new ItemStack(PrimitiveCombustorBlocks.FLUID_FIREBOX.get()), ulvCircuit,
                steelPlate, ulvCircuit, steelPlate), "low_pressure_fluid_combustor",
                PrimitiveCombustors.LOW_PRESSURE_FLUID.asStack(), 1, false);
        assertCraft(helper, grid(galvanizedPlate, lvCircuit, galvanizedPlate,
                lvCircuit, PrimitiveCombustors.LOW_PRESSURE_SOLID.asStack(), lvCircuit,
                galvanizedPlate, lvCircuit, galvanizedPlate), "high_pressure_solid_combustor",
                PrimitiveCombustors.HIGH_PRESSURE_SOLID.asStack(), 1, false);
        assertCraft(helper, grid(galvanizedPlate, lvCircuit, galvanizedPlate,
                lvCircuit, PrimitiveCombustors.LOW_PRESSURE_FLUID.asStack(), lvCircuit,
                galvanizedPlate, lvCircuit, galvanizedPlate), "high_pressure_fluid_combustor",
                PrimitiveCombustors.HIGH_PRESSURE_FLUID.asStack(), 1, false);

        // Heat chemical reactor: CRC / PMP / CHC, four ULV circuits as two column pairs.
        assertCraft(helper, grid(ulvCircuit, ChemicalHelper.get(TagPrefix.rotor, GTMaterials.Steel),
                ulvCircuit,
                ChemicalHelper.get(TagPrefix.pipeLargeFluid, GTMaterials.Steel), SteamItems.ULV_ELECTRIC_PUMP.asStack(),
                ChemicalHelper.get(TagPrefix.pipeLargeFluid, GTMaterials.Steel),
                ulvCircuit, new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()), ulvCircuit),
                "heat_chemical_reactor", ThermalMachines.HEAT_CHEMICAL_REACTOR.asStack(), 1, false);
        helper.succeed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE)
    public static void permanentLvCircuitsComponentsResistorsAndAssemblersRemainAvailable(
            GameTestHelper helper) {
        helper.assertTrue(Ingredient.of(CustomTags.LV_CIRCUITS).getItems().length > 0,
                "The LV circuit tag must still resolve");
        helper.assertTrue(Ingredient.of(CustomTags.ULV_CIRCUITS).getItems().length > 0,
                "The ULV circuit tag must still resolve");
        helper.assertFalse(helper.getLevel().getRecipeManager()
                        .getAllRecipesFor(GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES).isEmpty(),
                "The circuit assembler recipes must stay registered");
        // The permanent replacement swaps the two native red-alloy tube routes for the addon
        // component routes; the old finals must be absent and the components present.
        helper.assertTrue(helper.getLevel().getRecipeManager()
                        .byKey(GTCEu.id("assembler/vacuum_tube_red_alloy")).isEmpty(),
                "The replaced red-alloy vacuum-tube assembler recipe must be absent");
        helper.assertTrue(helper.getLevel().getRecipeManager()
                        .byKey(ResourceLocation.fromNamespaceAndPath(
                                dev.stellarquantum.steam.GTSteamModern.MOD_ID,
                                "assembler/vacuum_tube_components_copper"))
                        .isPresent(),
                "The permanent component assembler recipe must be present");
        // GTM 7.5.3 registers its default resistor assembler entries as resistor_coal /
        // resistor_charcoal / resistor_carbon (plus _annealed variants), not a red-alloy id.
        helper.assertTrue(helper.getLevel().getRecipeManager()
                        .byKey(GTCEu.id("assembler/resistor_coal")).isPresent(),
                "The default resistor assembler recipe must stay registered");
        // The former audited hatch gap is closed: the survival-access batch now provides one
        // shaped workbench recipe for every heat port. Reuse the shared presence contract instead
        // of the stale absence scan, while keeping all unrelated default-entry assertions above.
        ThermalSeriesCraftingTest.assertEveryHeatPortHasOneShapedCraft(helper);
        helper.succeed();
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid,
                                    String path, ItemStack expected, int count, boolean tools) {
        var found = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid,
                helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing real crafting recipe for " + path);
        CraftingRecipe recipe = found.orElseThrow();
        ResourceLocation expectedId = ResourceLocation.fromNamespaceAndPath(
                dev.stellarquantum.steam.GTSteamModern.MOD_ID, "shaped/" + path);
        helper.assertTrue(recipe.getId().equals(expectedId),
                "Expected " + expectedId + " but the recipe manager matched " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected.getItem()) && result.getCount() == count,
                "The " + path + " recipe must output " + count + "x" + expected.getItem() + ", got " + result);
        var remaining = recipe.getRemainingItems(grid);
        if (tools) {
            helper.assertTrue(remaining.get(1).is(grid.getItem(1).getItem()) &&
                            remaining.get(7).is(grid.getItem(7).getItem()),
                    "The " + path + " recipe must return the hammer and wrench tools");
            for (int slot : new int[] { 0, 2, 3, 4, 5, 6, 8 }) {
                helper.assertTrue(remaining.get(slot).isEmpty(),
                        "The " + path + " recipe must consume its material slot " + slot);
            }
        } else {
            for (int slot = 0; slot < remaining.size(); slot++) {
                helper.assertTrue(remaining.get(slot).isEmpty(),
                        "The " + path + " recipe must consume every slot, leftover in " + slot + ": " +
                                remaining.get(slot));
            }
        }
    }

    private static TransientCraftingContainer grid(ItemStack... ingredients) {
        TransientCraftingContainer grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid, ingredients);
        return grid;
    }

    private static ItemStack circuit(net.minecraft.tags.TagKey<Item> tag) {
        return Ingredient.of(tag).getItems()[0].copyWithCount(1);
    }

    private static ItemStack gtItem(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        if (item == null) throw new IllegalStateException("Missing gtceu:" + path);
        return new ItemStack(item);
    }
}
