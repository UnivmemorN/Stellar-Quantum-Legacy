package dev.stellarquantum.steam.clienttest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.LatexCollectorMachines;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UlvGenerators;
import dev.stellarquantum.steam.UlvMachines;
import dev.stellarquantum.steam.VulcanizingPresses;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.registry.EmiRecipes;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.RecipeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

@Mod.EventBusSubscriber(modid = "stellar_quantum_steam", value = Dist.CLIENT)
public final class EmiClientTest {
    private static final String NAMESPACE = "stellar_quantum_steam";
    private static final Path RESULT = Path.of("emi-test-result.txt");
    /**
     * The two utility controllers whose GTSteam 1.9 source registers no workbench recipe. Every
     * other controller must still show a crafting page; these two keep the model and multiblock
     * info page requirement.
     */
    private static final Set<String> NO_CRAFTING_CONTROLLERS = Set.of("steam_water_pump", "scalable_storage");
    /**
     * The native GTCEu rubber recipes that the 1.9 rubber entries replace in
     * {@code GTSteamAddon}. Their absence keeps each input on a single EMI entry.
     */
    private static final List<String> REPLACED_NATIVE_RUBBER_RECIPES = List.of(
            "gtceu:extractor/raw_rubber_from_resin",
            "gtceu:extractor/raw_rubber_from_leaves",
            "gtceu:extractor/raw_rubber_from_log",
            "gtceu:extractor/raw_rubber_from_sapling",
            "gtceu:extractor/raw_rubber_from_slime",
            "gtceu:centrifuge/sticky_resin_separation",
            "gtceu:centrifuge/rubber_log_separation");
    private static final long START = System.nanoTime();
    private static boolean finished;
    private static boolean windowHidden;
    private static Object readyManager;
    private static int readyTicks;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        var minecraft = Minecraft.getInstance();
        try {
            if (!windowHidden) {
                GLFW.glfwHideWindow(minecraft.getWindow().getWindow());
                windowHidden = true;
            }
            if (System.nanoTime() - START > 180_000_000_000L) {
                throw new AssertionError("Timed out waiting for a world and final EMI recipe manager");
            }
            var manager = EmiApi.getRecipeManager();
            if (minecraft.level == null || !EmiReloadManager.isLoaded()
                    || EmiRecipes.activeWorker != null || manager.getRecipes().isEmpty()) {
                readyTicks = 0;
                return;
            }
            // EMI publishes a provisional manager before asynchronous indexing finishes.
            if (readyManager != manager) {
                readyManager = manager;
                readyTicks = 0;
            }
            if (++readyTicks < 20) return;

            var byId = new TreeMap<String, List<EmiRecipe>>();
            for (var recipe : manager.getRecipes()) {
                var id = recipe.getId();
                if (id != null && NAMESPACE.equals(id.getNamespace())) {
                    byId.computeIfAbsent(id.toString(), key -> new ArrayList<>()).add(recipe);
                }
            }
            var diagnostics = new StringBuilder("Scanned ").append(manager.getRecipes().size())
                    .append(" final EMI recipes\n");
            boolean duplicate = false;
            for (var entry : byId.entrySet()) {
                if (entry.getValue().size() < 2) continue;
                duplicate = true;
                diagnostics.append("DUPLICATE ").append(entry.getKey()).append('\n');
                for (var recipe : entry.getValue()) {
                    diagnostics.append("  category=").append(recipe.getCategory().getId())
                            .append(" class=").append(recipe.getClass().getName()).append('\n');
                }
            }
            if (duplicate) throw new AssertionError(diagnostics.toString());

            for (var definition : SteamMachines.CONTROLLERS) {
                String machine = definition.getId().getPath();
                assertItemModel(minecraft, definition.asStack());
                var structure = manager.getRecipe(id(machine));
                if (structure == null || !structure.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                    throw new AssertionError("Missing multiblock page for " + machine);
                }
                openPage(minecraft, structure);
                if (NO_CRAFTING_CONTROLLERS.contains(machine)) {
                    diagnostics.append(machine).append(" source has no crafting recipe; ")
                            .append("model and structure pages opened\n");
                    continue;
                }
                // VanillaRecipeHelper stores both thermal controller recipes under shaped/.
                String craftingPath = (machine.equals("heat_furnace") || machine.equals("heat_alloy_furnace"))
                        ? "shaped/" : "crafting/";
                var crafting = manager.getRecipe(id(craftingPath + machine));
                if (crafting == null || crafting.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                    throw new AssertionError("Missing crafting page for " + machine);
                }
                openPage(minecraft, crafting);
                diagnostics.append(machine).append(" crafting and structure pages opened\n");
            }
            openCraftingForItem(minecraft, diagnostics, ThermalMachines.LEAD_COAL_COMBUSTOR.asStack());
            // All 36 source definitions need a real inventory model and a shaped crafting page.
            for (var group : List.of(ThermalMachines.COAL_COMBUSTOR,
                    ThermalMachines.DENSE_COAL_COMBUSTOR, ThermalMachines.LAVA_COMBUSTOR,
                    ThermalMachines.DENSE_LAVA_COMBUSTOR, ThermalMachines.SOLAR_COMBUSTOR,
                    ThermalMachines.DENSE_SOLAR_COMBUSTOR)) {
                for (var definition : group) {
                    assertItemModel(minecraft, definition.asStack());
                    var crafting = manager.getRecipe(id("shaped/" + definition.getId().getPath()));
                    if (crafting == null || crafting.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                        throw new AssertionError("Missing shaped crafting page for " + definition.getId());
                    }
                    openPage(minecraft, crafting);
                    diagnostics.append(definition.getId().getPath()).append(" crafting page opened\n");
                }
            }
            // All 18 heat hatch tiers need an inventory model only: the audited source registers no
            // hatch crafting recipe, so no crafting page may be required or invented.
            for (var group : List.of(ThermalMachines.HEAT_INPUT_HATCH,
                    ThermalMachines.HEAT_OUTPUT_HATCH)) {
                for (var definition : group) {
                    assertItemModel(minecraft, definition.asStack());
                }
            }
            diagnostics.append("36 source crafts/models and 18 hatch models verified\n");
            assertItemModel(minecraft, ThermalMachines.LV_HEAT_INPUT_HATCH.asStack());
            assertItemModel(minecraft, ThermalMachines.LV_HEAT_OUTPUT_HATCH.asStack());
            for (var group : List.of(UlvMachines.DEFINITIONS, UlvGenerators.DEFINITIONS,
                    LatexCollectorMachines.ALL, VulcanizingPresses.DEFINITIONS)) {
                for (var definition : group) {
                    openCraftingForItem(minecraft, diagnostics, definition.asStack());
                }
            }
            for (var part : List.of(SteamItems.ULV_EMITTER, SteamItems.ULV_SENSOR,
                    SteamItems.ULV_FIELD_GENERATOR)) {
                openCraftingForItem(minecraft, diagnostics, part.asStack());
            }
            assertItemModel(minecraft, SteamItems.VACUUM_TUBE_COMPONENTS.asStack());
            checkPages(minecraft, diagnostics, "gtceu:assembler",
                    "gtceu:assembler/vacuum_tube_red_alloy",
                    "gtceu:assembler/vacuum_tube_red_alloy_annealed");
            for (String deferred : List.of("vacuum_tube_components_copper", "vacuum_tube_components_annealed_copper")) {
                if (manager.getRecipe(id("assembler/" + deferred)) != null) {
                    throw new AssertionError("Phase two circuit replacement enabled too early: " + deferred);
                }
            }
            for (String upgrade : List.of("storage_upgrade_tier_1", "storage_upgrade_tier_2",
                    "storage_upgrade_tier_3", "void_upgrade")) {
                assertItemModel(minecraft, item(upgrade));
            }
            checkPages(minecraft, diagnostics, "gtceu:assembler",
                    "assembler/storage_upgrade_tier_1", "assembler/storage_upgrade_tier_2",
                    "assembler/storage_upgrade_tier_3", "assembler/void_upgrade");
            for (String casing : List.of("solar_collector", "tank_wall")) {
                assertItemModel(minecraft, item(casing));
                checkPages(minecraft, diagnostics, "minecraft:crafting", "crafting/" + casing);
            }
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:ulv_steam_turbine_fuels",
                    "ulv_steam_turbine_fuels/steam");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:ulv_gas_turbine_fuels",
                    "ulv_gas_turbine_fuels/natural_gas");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:ulv_combustion_generator_fuels",
                    "ulv_combustion_generator_fuels/raw_oil");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:ulv_semi_fluid_generator_fuels",
                    "ulv_semi_fluid_generator_fuels/biomass");
            checkPages(minecraft, diagnostics, "minecraft:crafting",
                    "ulv_electric_motor", "ulv_electric_pump", "ulv_electric_piston", "ulv_conveyor_module",
                    "ulv_robot_arm",
                    "crafting/unburned_ceramic_tiles", "crafting/galvanized_porcelain_tiles_a",
                    "crafting/galvanized_porcelain_tiles_b", "crafting/primitive_import_hatch",
                    "crafting/primitive_export_hatch");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:brick_kiln", "brick_kiln/bricks_from_charcoal");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:alloy_kiln",
                    "/alloy_kiln/stellar_quantum_steam/alloy_smelter/burned_ceramic_tiles");
            checkPages(minecraft, diagnostics, "gtceu:coke_oven", "coke_oven/cactus_charcoal", "coke_oven/sugar_coal",
                    "coke_oven/calcite_to_quicklime", "coke_oven/lignite_to_coke");
            checkPages(minecraft, diagnostics, "gtceu:primitive_blast_furnace",
                    "primitive_blast_furnace/steel_ingot_from_sugar_coal");
            checkPages(minecraft, diagnostics, "gtceu:mixer", "mixer/bone_ceramic_clay");
            checkPages(minecraft, diagnostics, "gtceu:sifter", "gtceu:sifter/gravel_sifting");
            checkPages(minecraft, diagnostics, "gtceu:lathe", "gtceu:lathe/lathe_planks");
            checkPages(minecraft, diagnostics, "gtceu:bender", "gtceu:bender/bucket");
            checkPages(minecraft, diagnostics, "gtceu:forge_hammer", "gtceu:forge_hammer/cobblestone_to_gravel");
            checkPages(minecraft, diagnostics, "gtceu:extractor", "gtceu:extractor/extract_coke_oven_bricks");
            checkPages(minecraft, diagnostics, "gtceu:alloy_smelter",
                    "alloy_smelter/burned_ceramic_tiles", "alloy_smelter/galvanized_ceramic_tile",
                    "gtceu:alloy_smelter/andesite");
            checkPages(minecraft, diagnostics, "gtceu:ingot_molding", "gtceu:alloy_smelter/glass_bottle");
            checkPages(minecraft, diagnostics, "gtceu:brewery",
                    "gtceu:brewery/biomass_from_potato", "gtceu:brewery/lubricant_from_creosote_and_redstone");
            checkPages(minecraft, diagnostics, "gtceu:extractor",
                    "extractor/rubber/sticky_resin_to_latex");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:coagulation",
                    "coagulation/rubber/latex_to_dust_acetic", "coagulation/rubber/latex_to_dust_sulfuric");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:sap_collector",
                    "sap_collector/latex_collector/latex", "sap_collector/latex_collector/resin_water",
                    "sap_collector/latex_collector/resin_lubricant");
            for (String catalyst : List.of("zincite", "magnesia")) {
                for (String form : List.of("ingot", "plate", "rod", "ring", "foil", "gear")) {
                    checkPages(minecraft, diagnostics, "stellar_quantum_steam:vulcanizing_press",
                            "vulcanizing_press/latex_" + form + "_" + catalyst);
                }
            }
            for (String replaced : REPLACED_NATIVE_RUBBER_RECIPES) {
                var stale = manager.getRecipe(ResourceLocation.parse(replaced));
                if (stale != null) {
                    throw new AssertionError("Replaced native rubber recipe still indexed " + replaced
                            + " in " + stale.getCategory().getId());
                }
            }
            diagnostics.append(REPLACED_NATIVE_RUBBER_RECIPES.size())
                    .append(" replaced native rubber recipes absent\n");
            for (String path : List.of("ulv_electric_pump", "ulv_electric_piston", "ulv_conveyor_module",
                    "ulv_robot_arm",
                    "bone_ceramic_clay_dust",
                    "unburned_ceramic_tiles", "burned_ceramic_tiles", "galvanized_ceramic_tile",
                    "galvanized_porcelain_tiles", "primitive_import_hatch", "primitive_export_hatch",
                    "sealed_wood_wall", "sealed_wood_bottom",
                    "cactus_charcoal", "cactus_coal", "sugar_charcoal", "sugar_coal")) {
                assertItemModel(minecraft, item(path));
            }
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.rotor, GTMaterials.WroughtIron));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.ingot, SteamBasicMaterials.GALVANIZED_STEEL));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.GALVANIZED_STEEL));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.gear, SteamBasicMaterials.GALVANIZED_STEEL));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.frameGt, SteamBasicMaterials.SEALED_WOOD));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.SEALED_WOOD));
            complete(minecraft, diagnostics + "PASS\n");
        } catch (Throwable failure) {
            complete(minecraft, "FAIL\n" + failure + "\n");
        }
    }

    private static void openCraftingForItem(Minecraft minecraft, StringBuilder diagnostics, ItemStack item) {
        assertItemModel(minecraft, item);
        var recipe = EmiApi.getRecipeManager().getRecipes().stream()
                .filter(candidate -> candidate.getCategory() == VanillaEmiRecipeCategories.CRAFTING)
                .filter(candidate -> candidate.getId() != null &&
                        NAMESPACE.equals(candidate.getId().getNamespace()))
                .filter(candidate -> candidate.getOutputs().stream()
                        .anyMatch(output -> output.getItemStack().is(item.getItem())))
                .findFirst().orElseThrow(() -> new AssertionError("Missing crafting page for " + item));
        openPage(minecraft, recipe);
        diagnostics.append(recipe.getId()).append(" crafting page opened\n");
    }

    private static void assertItemModel(Minecraft minecraft, ItemStack item) {
        var model = minecraft.getItemRenderer().getModel(item, minecraft.level, minecraft.player, 0);
        if (item.isEmpty() || model == minecraft.getModelManager().getMissingModel()) {
            throw new AssertionError("Missing inventory model for " + item);
        }
    }

    private static void checkPages(Minecraft minecraft, StringBuilder diagnostics, String category, String... paths) {
        for (String path : paths) {
            var page = path.indexOf(':') >= 0 ? ResourceLocation.parse(path) : id(path);
            var recipe = EmiApi.getRecipeManager().getRecipe(page);
            if (recipe == null) throw new AssertionError("Missing EMI recipe " + page);
            if (!recipe.getCategory().getId().toString().equals(category)) {
                throw new AssertionError(page + " expected " + category + ", found " + recipe.getCategory().getId());
            }
            openPage(minecraft, recipe);
            diagnostics.append(path).append(" opened\n");
        }
    }

    private static void openPage(Minecraft minecraft, EmiRecipe recipe) {
        EmiApi.displayRecipe(recipe);
        if (!(minecraft.screen instanceof RecipeScreen screen) || screen.getFocusedCategory() != recipe.getCategory()) {
            throw new AssertionError("Could not open EMI page " + recipe.getId());
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    private static ItemStack item(String path) {
        var location = id(path);
        var item = ForgeRegistries.ITEMS.getValue(location);
        if (item == null) {
            throw new AssertionError("Missing registered item " + location);
        }
        return new ItemStack(item);
    }

    private static void complete(Minecraft minecraft, String result) {
        finished = true;
        try {
            Files.writeString(RESULT, result);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write EMI client result", failure);
        } finally {
            minecraft.stop();
        }
    }
}
