package dev.stellarquantum.steam.clienttest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.integration.xei.widgets.GTRecipeWidget;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzePressureRecipes;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.LatexCollectorMachines;
import dev.stellarquantum.steam.HeatUtilityBlocks;
import dev.stellarquantum.steam.IndustrialCombustors;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.SteamProcessHatches;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UlvGenerators;
import dev.stellarquantum.steam.UlvMachines;
import dev.stellarquantum.steam.VulcanizingPresses;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.registry.EmiRecipes;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.RecipeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Mod.EventBusSubscriber(modid = "stellar_quantum_steam", value = Dist.CLIENT)
public final class EmiClientTest {
    private static final String NAMESPACE = "stellar_quantum_steam";
    private static final Path RESULT = Path.of("emi-test-result.txt");
    /**
     * The utility controllers whose GTSteam 1.9 source registers no workbench recipe. They are now
     * part of the twenty-six-recipe survival-access batch, but the recipe may live under either the
     * data-driven {@code crafting/} folder or the Java builder's {@code shaped/} prefix. The test
     * therefore never guesses that path: it finds the page by the real output item.
     */
    private static final Set<String> SURVIVAL_CRAFT_CONTROLLERS = Set.of(
            "steam_water_pump", "scalable_storage",
            "heat_steam_boiler", "heat_radiator", "heat_fluid_drill");
    /**
     * Every controller whose workbench recipe is stored by {@code VanillaRecipeHelper} under the
     * {@code shaped/} id prefix (the thermal controllers and the whole new thermal-chemistry batch).
     */
    private static final Set<String> SHAPED_CONTROLLERS = Set.of(
            "heat_furnace", "heat_alloy_furnace", "heat_chemical_reactor",
            "heat_distillation_tower", "heat_cracking_unit", "heat_brewing_vat", "heat_fermenter",
            "heat_coke_oven", "heat_thermal_centrifuge",
            "low_pressure_solid_combustor", "low_pressure_fluid_combustor",
            "high_pressure_solid_combustor", "high_pressure_fluid_combustor",
            "heat_evaporation_pond", "heat_lava_furnace", "steam_lava_furnace",
            "heat_electronic_processor");
    /**
     * The four primitive combustors are controllers without a GT recipe map; the work order only
     * requires their inventory models and shaped crafts, not a multiblock-info page.
     */
    private static final Set<String> NO_STRUCTURE_PAGE = Set.of(
            "low_pressure_solid_combustor", "low_pressure_fluid_combustor",
            "high_pressure_solid_combustor", "high_pressure_fluid_combustor");
    /**
     * The native GTCEu rubber recipes that {@code GTSteamAddon} removes: the entries the 1.9
     * rubber recipes replace, plus the two generated reverse dust-to-fluid recycling pages for
     * latex and resin that would bypass the forward chain. Their absence keeps each input on a
     * single EMI entry and proves the client recipe list is as scoped as the server one.
     */
    private static final List<String> REPLACED_NATIVE_RUBBER_RECIPES = List.of(
            "gtceu:extractor/raw_rubber_from_resin",
            "gtceu:extractor/raw_rubber_from_leaves",
            "gtceu:extractor/raw_rubber_from_log",
            "gtceu:extractor/raw_rubber_from_sapling",
            "gtceu:extractor/raw_rubber_from_slime",
            "gtceu:centrifuge/sticky_resin_separation",
            "gtceu:centrifuge/rubber_log_separation",
            "gtceu:macerator/macerate_raw_rubber_precipitate_ingot",
            "gtceu:extractor/extract_latex_dust",
            "gtceu:extractor/extract_resin_dust");
    /**
     * The native routes the permanent circuit replacement and bronze pressure line supersede. The
     * previous default run asserted several of them as still-loaded defaults; the shipped default
     * recipe set now removes all of them, so the client list must not index any of them.
     */
    private static final List<String> REPLACED_NATIVE_DEFAULT_RECIPES = List.of(
            "gtceu:shaped/vacuum_tube",
            "gtceu:assembler/vacuum_tube_red_alloy",
            "gtceu:assembler/vacuum_tube_red_alloy_annealed",
            "gtceu:shaped/coated_board",
            "gtceu:shapeless/coated_board_1x",
            "gtceu:assembler/phenolic_board",
            "stellar_quantum_steam:assembler/phenolic/board_from_wood");
    /** The two finished-tube heat conversions the permanent pressure line replaces. */
    private static final List<String> REPLACED_ELECTRONIC_HEAT_PAGES = List.of(
            "heat_electronic_processor/vacuum_tube_copper",
            "heat_electronic_processor/vacuum_tube_annealed_copper");
    /**
     * Fixed audited law of every native HU page: HU/t and declared temperature. The client test
     * asserts these literal values instead of copying the production recipe formulas, keyed by the
     * type-prefixed recipe id (the same ids the recipe manager and the data pack use). The two
     * finished-tube heat conversions are not registered: the permanent pressure line owns the
     * finished vacuum tube.
     */
    private static final Map<String, long[]> NATIVE_PAGE_LAWS = Map.ofEntries(
            Map.entry("heat_chemical/sticky_resin_to_pulp", new long[] { 14, 573 }),
            Map.entry("heat_chemical/pulp_to_whey", new long[] { 14, 573 }),
            Map.entry("heat_chemical/sticky_resin_acid_to_whey", new long[] { 30, 673 }),
            Map.entry("heat_chemical/latex_to_dust_sulfuric", new long[] { 30, 673 }),
            Map.entry("heat_chemical/latex_to_dust_acetic", new long[] { 30, 673 }),
            Map.entry("heat_chemical/resin_to_dust_sulfuric", new long[] { 30, 673 }),
            Map.entry("heat_chemical/resin_to_dust_acetic", new long[] { 30, 673 }),
            Map.entry("heat_chemical/raw_coal_gas_desulfurization", new long[] { 10, 573 }),
            Map.entry("heat_chemical/raw_coal_tar_purification", new long[] { 10, 573 }),
            Map.entry("heat_distillation/coal_dry_distillation", new long[] { 15, 573 }),
            Map.entry("heat_distillation/lignite_dry_distillation", new long[] { 15, 573 }),
            Map.entry("heat_distillation/sulfuric_waste_recovery", new long[] { 20, 623 }),
            Map.entry("heat_distillation/coal_tar_to_creosote", new long[] { 20, 598 }),
            Map.entry("heat_distillation/coal_gas_fractionation", new long[] { 10, 573 }),
            Map.entry("heat_distillation/synthesis_gas_fractionation", new long[] { 20, 573 }),
            Map.entry("heat_distillation/methane_rich_gas_fractionation", new long[] { 25, 598 }),
            Map.entry("heat_distillation/ethylene_rich_gas_fractionation", new long[] { 25, 598 }),
            Map.entry("heat_cracking/coal_tar_steam_cracking", new long[] { 30, 598 }),
            Map.entry("heat_cracking/coal_tar_hydrogen_cracking", new long[] { 30, 598 }),
            Map.entry("heat_distillation/biomass_dry_distillation", new long[] { 15, 573 }),
            Map.entry("heat_distillation/wood_vinegar_fractionation", new long[] { 25, 598 }),
            Map.entry("heat_distillation/wood_gas_fractionation", new long[] { 10, 573 }),
            Map.entry("heat_distillation/fermented_biomass_fractionation", new long[] { 10, 573 }),
            Map.entry("heat_distillation/wood_tar_to_creosote", new long[] { 20, 598 }),
            Map.entry("heat_distillation/calcium_acetate_slurry_recovery", new long[] { 15, 573 }),
            Map.entry("heat_cracking/wood_tar_steam_cracking", new long[] { 30, 598 }),
            Map.entry("heat_cracking/wood_tar_hydrogen_cracking", new long[] { 30, 598 }),
            Map.entry("heat_chemical/raw_wood_vinegar_purification", new long[] { 10, 573 }),
            Map.entry("heat_chemical/raw_wood_gas_purification", new long[] { 10, 573 }),
            Map.entry("heat_evaporation/salt_water_to_salt", new long[] { 30, 573 }),
            Map.entry("heat_lava_furnace/stone_dust_to_lava", new long[] { 10, 473 }),
            Map.entry("heat_lava_furnace/cobblestone_to_lava", new long[] { 10, 473 }),
            Map.entry("heat_lava_furnace/stone_to_lava", new long[] { 10, 473 }),
            Map.entry("heat_electronic_processor/vacuum_tube_components", new long[] { 15, 473 }),
            Map.entry("heat_electronic_processor/electronic_circuit_lv", new long[] { 30, 573 }),
            Map.entry("heat_electronic_processor/electronic_circuit_mv", new long[] { 120, 773 }),
            Map.entry("heat_electronic_processor/resistor_coal", new long[] { 15, 473 }),
            Map.entry("heat_electronic_processor/resistor_charcoal", new long[] { 15, 473 }),
            Map.entry("heat_electronic_processor/resistor_carbon", new long[] { 15, 473 }),
            Map.entry("heat_chemical/circuit/basic_circuit_board", new long[] { 20, 498 }),
            Map.entry("heat_chemical/phenolic/formaldehyde", new long[] { 20, 573 }),
            Map.entry("heat_chemical/phenolic/resin", new long[] { 25, 623 }),
            Map.entry("heat_chemical/phenolic/board", new long[] { 30, 648 }));
    /**
     * The scoped steam power hatch: every {@code is_formed}/{@code steel} variant of GTCEu's
     * {@code gtceu:models/block/machine/steam_input_hatch.json} must resolve to this addon parent
     * in the live pack stack. The GTCEu jar ships that gateway too, but its own variants select the
     * native {@code gtceu:block/machine/part/steam_hatch} parent, so the resolved parent is the
     * pack-order evidence. The template behind the parent keeps GTCEu's pump-cover overlay, and
     * the two addon process hatches keep their input/output direction arrows.
     */
    private static final String STEAM_POWER_HATCH =
            "stellar_quantum_steam:block/machine/template/steam_power_hatch";
    private static final String STEAM_POWER_HATCH_OVERLAY = "gtceu:block/cover/pump";
    private static final Set<String> STEAM_POWER_HATCH_VARIANTS = Set.of(
            "is_formed=false,steel=false", "is_formed=false,steel=true",
            "is_formed=true,steel=false", "is_formed=true,steel=true");
    private static final Map<String, String> PROCESS_HATCH_ARROWS = Map.of(
            "steam_import_hatch", "gtceu:block/overlay/machine/overlay_fluid_hatch_input",
            "steam_export_hatch", "gtceu:block/overlay/machine/overlay_fluid_hatch_output");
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

            // The scoped steam part models are the GUI-free smoke check of the live client pack
            // stack; reading the workspace JSONs would prove nothing about Forge pack priority.
            assertSteamPartModels(minecraft, diagnostics);
            for (var definition : SteamMachines.CONTROLLERS) {
                String machine = definition.getId().getPath();
                assertItemModel(minecraft, definition.asStack());
                var structure = manager.getRecipe(id(machine));
                if (!NO_STRUCTURE_PAGE.contains(machine)) {
                    if (structure == null || !structure.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                        throw new AssertionError("Missing multiblock page for " + machine);
                    }
                    openPage(minecraft, structure);
                }
                if (SURVIVAL_CRAFT_CONTROLLERS.contains(machine)
                        || IndustrialCombustors.CONTROLLERS.contains(definition)) {
                    // The survival batch added this controller's workbench recipe, but it may be
                    // data-driven (crafting/<id>) or Java-built (shaped/<id>); the real output
                    // item identifies it, so no id prefix is assumed here.
                    openSurvivalCraft(minecraft, diagnostics, definition.asStack(), machine);
                    diagnostics.append(machine).append(" survival crafting and structure pages opened\n");
                    continue;
                }
                // VanillaRecipeHelper stores both thermal controller recipes under shaped/.
                String craftingPath = SHAPED_CONTROLLERS.contains(machine) ? "shaped/" : "crafting/";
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
            // All 18 heat hatch tiers now have a real survival workbench page from the
            // survival-access batch (plus their inventory model). The page is found by its actual
            // output item, because the data-driven crafting/ prefix and a Java shaped/ prefix are
            // both valid storage locations for the loaded recipe.
            for (var group : List.of(ThermalMachines.HEAT_INPUT_HATCH,
                    ThermalMachines.HEAT_OUTPUT_HATCH)) {
                for (var definition : group) {
                    openSurvivalCraft(minecraft, diagnostics, definition.asStack(),
                            definition.getId().getPath());
                }
            }
            diagnostics.append("36 source crafts/models and 18 heat port survival crafts/models verified\n");
            checkElectricHeaters(minecraft, diagnostics);
            // The two changed heat input hatch data recipes keep their exact ids and now ship
            // unconditionally: the replacement epoch only moves their accepted circuit tier.
            checkPages(minecraft, diagnostics, "minecraft:crafting",
                    "crafting/lv_heat_input_hatch", "crafting/mv_heat_input_hatch");
            assertItemModel(minecraft, ThermalMachines.LV_HEAT_INPUT_HATCH.asStack());
            assertItemModel(minecraft, ThermalMachines.LV_HEAT_OUTPUT_HATCH.asStack());
            // The two early steam process fluid hatches are not the steam energy hatch: each is a
            // real survival craft item with an inventory model and exactly one workbench page, and
            // its tooltip shows the localized description plus exactly one native capacity line.
            for (var hatch : List.of(SteamProcessHatches.IMPORT_HATCH,
                    SteamProcessHatches.EXPORT_HATCH)) {
                String path = hatch.getId().getPath();
                openSurvivalCraft(minecraft, diagnostics, hatch.asStack(), path);
                String description = Component
                        .translatable("stellar_quantum_steam.machine." + path + ".tooltip").getString();
                String capacity = Component
                        .translatable("gtceu.universal.tooltip.fluid_storage_capacity", 16000).getString();
                for (var flag : new TooltipFlag[] { TooltipFlag.NORMAL, TooltipFlag.ADVANCED }) {
                    var lines = hatch.asStack().getTooltipLines(minecraft.player, flag).stream()
                            .map(Component::getString).toList();
                    long descriptions = lines.stream().filter(description::equals).count();
                    long capacities = lines.stream().filter(capacity::equals).count();
                    // A separate worded line that embeds 16000/16,000 would duplicate the capacity.
                    long mentions = lines.stream()
                            .filter(line -> line.replaceAll("[^0-9]", "").contains("16000")).count();
                    if (descriptions != 1 || capacities != 1 || mentions != 1) {
                        throw new AssertionError("Tooltip " + path + " " + flag + " descriptions="
                                + descriptions + ", capacities=" + capacities + ", 16000 lines="
                                + mentions + ", actual=" + lines);
                    }
                }
            }
            // The eight addon semi-fluid fuel rows are indexed under the addon category with their
            // exact ids, and the four large combustors plus the two fluid primitive combustors must
            // advertise that category as their workstation. This is index-only: none of these eight
            // pages is displayed.
            var fuelCategory = id("industrial_semi_fluid_generator_fuels");
            EmiRecipe firstFuelPage = null;
            for (String fuel : List.of("creosote", "biomass", "oil", "oil_heavy",
                    "sulfuric_heavy_fuel", "heavy_fuel", "fish_oil", "lava")) {
                String path = "industrial_semi_fluid_generator_fuels/industrial_semi_fluid/" + fuel;
                var page = manager.getRecipe(id(path));
                if (page == null) {
                    throw new AssertionError("Missing industrial semi-fluid fuel recipe " + path);
                }
                if (!page.getCategory().getId().equals(fuelCategory)) {
                    throw new AssertionError(path + " expected category " + fuelCategory +
                            ", found " + page.getCategory().getId());
                }
                if (firstFuelPage == null) firstFuelPage = page;
            }
            var fuelWorkstations = manager.getWorkstations(firstFuelPage.getCategory());
            for (String machine : List.of("large_bronze_combustor", "large_steel_combustor",
                    "large_titanium_combustor", "large_tungstensteel_combustor",
                    "low_pressure_fluid_combustor", "high_pressure_fluid_combustor")) {
                var expected = id(machine);
                if (fuelWorkstations.stream()
                        .flatMap(ingredient -> ingredient.getEmiStacks().stream())
                        .map(stack -> stack.getId())
                        .noneMatch(expected::equals)) {
                    throw new AssertionError("Missing workstation " + expected + " in " + fuelCategory);
                }
            }
            diagnostics.append("8 semi-fluid fuel recipes and 6 fluid workstation machines indexed under ")
                    .append(fuelCategory).append('\n');
            // The 1.9 category override also lists the native gas turbine map for the two fluid
            // primitive combustors. Resolve the category through GTRecipeTypes and the final EMI
            // category index instead of guessing a recipe page id.
            var gasCategory = GTRecipeTypes.GAS_TURBINE_FUELS.getCategory().registryKey;
            var gasEmiCategory = manager.getCategories().stream()
                    .filter(category -> category.getId().equals(gasCategory))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Missing gas turbine category " + gasCategory));
            var gasWorkstations = manager.getWorkstations(gasEmiCategory);
            for (String machine : List.of("low_pressure_fluid_combustor", "high_pressure_fluid_combustor")) {
                var expected = id(machine);
                if (gasWorkstations.stream()
                        .flatMap(ingredient -> ingredient.getEmiStacks().stream())
                        .map(stack -> stack.getId())
                        .noneMatch(expected::equals)) {
                    throw new AssertionError("Missing gas turbine workstation " + expected + " in " + gasCategory);
                }
            }
            diagnostics.append("both fluid primitive combustors indexed under ")
                    .append(gasCategory).append('\n');
            // The four new casings have real models and shaped workbench pages; the two fireboxes
            // output one block per craft in the EMI display.
            for (var casing : List.of(PrimitiveCombustorBlocks.LOW_PRESSURE_TANK,
                    PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK,
                    PrimitiveCombustorBlocks.ITEM_FIREBOX,
                    PrimitiveCombustorBlocks.FLUID_FIREBOX)) {
                var casingStack = casing.asStack();
                assertItemModel(minecraft, casingStack);
                var casingId = ForgeRegistries.ITEMS.getKey(casingStack.getItem());
                var casingCraft = manager.getRecipe(ResourceLocation.fromNamespaceAndPath(
                        casingId.getNamespace(), "shaped/" + casingId.getPath()));
                if (casingCraft == null || casingCraft.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                    throw new AssertionError("Missing shaped casing page for " + casingId);
                }
                openPage(minecraft, casingCraft);
                diagnostics.append(casingId.getPath()).append(" casing page opened\n");
            }
            // Inspect the localized labels on the same GTRecipeWidget that EMI displays.
            var nativeCategories = Set.of(
                    id("heat_chemical"), id("heat_distillation"), id("heat_cracking"),
                    id("heat_evaporation"), id("heat_lava_furnace"),
                    id("heat_electronic_processor"));
            var nativePages = manager.getRecipes().stream()
                    .filter(recipe -> nativeCategories.contains(recipe.getCategory().getId()))
                    .toList();
            var seenNativePages = new java.util.HashSet<String>();
            for (var page : nativePages) {
                String path = recipePath(page);
                if (!NATIVE_PAGE_LAWS.containsKey(path)) {
                    throw new AssertionError("Unexpected native HU recipe page " + page.getId());
                }
                if (!seenNativePages.add(path)) {
                    throw new AssertionError("Duplicate native HU recipe page " + page.getId());
                }
                openPage(minecraft, page);
                var loaded = minecraft.level.getRecipeManager().byKey(page.getId()).orElse(null);
                if (!(loaded instanceof GTRecipe gtRecipe)) {
                    throw new AssertionError("The opened native HU page " + page.getId() +
                            " must be backed by a loaded GTRecipe, found " + loaded);
                }
                assertNativeHuPage(path, gtRecipe);
            }
            if (!seenNativePages.equals(NATIVE_PAGE_LAWS.keySet())) {
                var missing = new java.util.TreeSet<>(NATIVE_PAGE_LAWS.keySet());
                missing.removeAll(seenNativePages);
                throw new AssertionError("Missing native HU pages " + missing);
            }
            diagnostics.append(NATIVE_PAGE_LAWS.size())
                    .append(" native HU pages render exactly their declared HU and temperature " +
                            "labels without an EU placeholder\n");
            checkPhenolic(minecraft, diagnostics);
            for (var definition : PrimitiveCombustors.CONTROLLERS) {
                assertItemModel(minecraft, definition.asStack());
            }
            assertItemModel(minecraft, ThermalMachines.HEAT_CHEMICAL_REACTOR.asStack());
            // The two new coal-chain controllers: a real inventory model, the multiblock info page
            // and the shaped workbench page they register.
            for (var definition : List.of(ThermalMachines.HEAT_DISTILLATION_TOWER,
                    ThermalMachines.HEAT_CRACKING_UNIT)) {
                String machine = definition.getId().getPath();
                assertItemModel(minecraft, definition.asStack());
                var structure = manager.getRecipe(id(machine));
                if (structure == null ||
                        !structure.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                    throw new AssertionError("Missing multiblock page for " + machine);
                }
                openPage(minecraft, structure);
                var crafting = manager.getRecipe(id("shaped/" + machine));
                if (crafting == null || crafting.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                    throw new AssertionError("Missing shaped crafting page for " + machine);
                }
                openPage(minecraft, crafting);
                diagnostics.append(machine).append(" model, structure and crafting pages opened\n");
            }
            // The pond controller exposes all five tier shapes when the multiblock info API
            // publishes them as separate pages; the default page is already checked above.
            int pondShapes = 1;
            for (int tier = 2; tier <= 5; tier++) {
                var shape = manager.getRecipe(id("heat_evaporation_pond_tier_" + tier));
                if (shape == null) continue;
                if (!shape.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                    throw new AssertionError("Pond tier " + tier + " shape must be a multiblock page");
                }
                openPage(minecraft, shape);
                pondShapes++;
                diagnostics.append("heat_evaporation_pond_tier_").append(tier).append(" shape opened\n");
            }
            diagnostics.append(pondShapes).append(" evaporation pond shape page(s) verified\n");
            assertItemModel(minecraft, item("evaporation_bed_dirt"));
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
            // The permanent circuit replacement supersedes GTM's two red-alloy assembler tube
            // routes with its own component assembler entries, and the permanent bronze pressure
            // line supersedes the hand tube with the chamber and mass assembler batches below.
            checkPages(minecraft, diagnostics, "gtceu:assembler",
                    "assembler/vacuum_tube_components_copper",
                    "assembler/vacuum_tube_components_annealed_copper");
            checkPages(minecraft, diagnostics, "stellar_quantum_steam:vacuum_chamber",
                    "vacuum_chamber/glue", "vacuum_chamber/vacuum_tube");
            checkPages(minecraft, diagnostics, "gtceu:assembler",
                    "assembler/vacuum_tube_batch_copper",
                    "assembler/vacuum_tube_batch_annealed_copper",
                    "assembler/vacuum_tube_core_lead", "assembler/bronze_pressure_pipe");
            checkPages(minecraft, diagnostics, "minecraft:crafting",
                    "shaped/vacuum_tube_core", "shaped/bronze_steam_ejector",
                    "shaped/bronze_vacuum_chamber", "shaped/bronze_pressure_pipe");
            for (var definition : BronzePressureMachines.DEFINITIONS) {
                var stack = definition.asStack();
                assertItemModel(minecraft, stack);
                String key = "stellar_quantum_steam.machine." + definition.getId().getPath() + ".tooltip";
                String description = Component.translatable(key).getString();
                for (var flag : List.of(TooltipFlag.NORMAL, TooltipFlag.ADVANCED)) {
                    var lines = stack.getTooltipLines(minecraft.player, flag).stream()
                            .map(Component::getString).toList();
                    if (description.equals(key) || lines.stream().filter(description::equals).count() != 1) {
                        throw new AssertionError("Expected one translated description for " + key
                                + " in " + flag + ", got " + lines);
                    }
                }
            }
            checkIndustrialPrimitiveBlastFurnaceTooltip(minecraft, diagnostics);
            // The indexed pages above are only real if the loaded recipe manager agrees, so every
            // route is resolved again as a GTRecipe behind its EMI id.
            for (String path : List.of("vacuum_chamber/glue", "vacuum_chamber/vacuum_tube",
                    "assembler/vacuum_tube_batch_copper",
                    "assembler/vacuum_tube_batch_annealed_copper",
                    "assembler/vacuum_tube_core_lead", "assembler/bronze_pressure_pipe",
                    "assembler/vacuum_tube_components_copper",
                    "assembler/vacuum_tube_components_annealed_copper")) {
                loadedGtRecipe(minecraft, id(path));
            }
            assertPressure(minecraft, "vacuum_chamber/glue", BronzePressureRecipes.EARTH_PRESSURE);
            assertPressure(minecraft, "vacuum_chamber/vacuum_tube",
                    BronzePressureRecipes.VACUUM_TUBE_PRESSURE);
            diagnostics.append("8 permanent pressure and component processing pages, "
                    + "4 workbench crafts and 3 machine models verified\n");
            for (String removed : REPLACED_NATIVE_DEFAULT_RECIPES) {
                var removedId = ResourceLocation.parse(removed);
                if (manager.getRecipe(removedId) != null
                        || minecraft.level.getRecipeManager().byKey(removedId).isPresent()) {
                    throw new AssertionError("Replaced native recipe still loaded or indexed " + removed);
                }
            }
            for (String removed : REPLACED_ELECTRONIC_HEAT_PAGES) {
                var stale = manager.getRecipe(id(removed));
                if (stale != null) {
                    throw new AssertionError("Replaced heat conversion still indexed " + removed
                            + " in " + stale.getCategory().getId());
                }
            }
            diagnostics.append("finished tube workbench, two red-alloy assembly and two heat "
                    + "conversion pages absent\n");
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
            // The radiator's normal serpentine casing now has a real survival craft (one of the
            // twenty-six approved recipes) in addition to its inventory model.
            openSurvivalCraft(minecraft, diagnostics, HeatUtilityBlocks.BASIC_SERPENTINE.asStack(),
                    "basic_serpentine");
            // The two additive sealed-wood coated-board routes stay loaded beside the replacement
            // epoch; the native GTM routes they used to sit beside are removed (asserted above).
            checkPages(minecraft, diagnostics, "minecraft:crafting",
                    "shaped/coated_board_from_sealed_wood",
                    "shapeless/coated_board_from_sealed_wood_single");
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
            var mixerCategory = manager.getRecipe(id("mixer/bone_ceramic_clay")).getCategory();
            var steamMixer = SteamMachines.STEAM_MIXER.getId();
            if (manager.getWorkstations(mixerCategory).stream()
                    .flatMap(ingredient -> ingredient.getEmiStacks().stream())
                    .noneMatch(stack -> stack.getId().equals(steamMixer))) {
                throw new AssertionError(steamMixer + " missing from workstations of " + mixerCategory.getId());
            }
            diagnostics.append("Verified ").append(steamMixer).append(" in workstations of ")
                    .append(mixerCategory.getId()).append('\n');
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
                    throw new AssertionError("Removed native rubber recipe still indexed " + replaced
                            + " in " + stale.getCategory().getId());
                }
            }
            diagnostics.append(REPLACED_NATIVE_RUBBER_RECIPES.size())
                    .append(" removed native rubber recipes absent\n");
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

    private static void checkElectricHeaters(Minecraft minecraft, StringBuilder diagnostics) {
        String prefix = NAMESPACE + ".machine.electric_heater.";
        String originKey = prefix + "port_recipe";
        String marker = Component.translatable(originKey).getString();
        if (marker.equals(originKey)) throw new AssertionError("Missing translation for " + originKey);
        for (int tier = 0; tier < ThermalMachines.ELECTRIC_HEATER.length; tier++) {
            var heater = ThermalMachines.ELECTRIC_HEATER[tier];
            var stack = heater.asStack();
            assertItemModel(minecraft, stack);
            var pages = EmiApi.getRecipeManager().getRecipesByOutput(EmiStack.of(stack)).stream()
                    .filter(recipe -> recipe.getCategory() == VanillaEmiRecipeCategories.CRAFTING).toList();
            var expected = id("shaped/" + heater.getId().getPath());
            if (pages.size() != 1 || !expected.equals(pages.get(0).getId())) {
                throw new AssertionError("Expected exactly " + expected + " in EMI, found "
                        + pages.stream().map(EmiRecipe::getId).toList());
            }
            openPage(minecraft, pages.get(0));
            long v = GTValues.V[tier];
            var retained = List.of(Component.translatable(prefix + "conversion", v),
                    Component.translatable(NAMESPACE + ".machine.heat_hatch.stats", 64 * v, 473 + 200 * tier, 20 * v),
                    Component.translatable(NAMESPACE + ".machine.heat_output_hatch.tooltip"),
                    tier == 0 ? Component.translatable(prefix + "ulv_temperature")
                            : Component.translatable(prefix + "heating", 10 * tier));
            int markerCount = tier == 0 || tier >= 6 ? 1 : 0;
            for (var flag : List.of(TooltipFlag.NORMAL, TooltipFlag.ADVANCED)) {
                var lines = stack.getTooltipLines(minecraft.player, flag).stream().map(Component::getString).toList();
                if (Collections.frequency(lines, marker) != markerCount
                        || retained.stream().anyMatch(line -> Collections.frequency(lines, line.getString()) != 1)) {
                    throw new AssertionError(heater.getId() + " " + flag + " expected " + markerCount
                            + " port-origin lines and one of each original heater tooltip, found " + lines);
                }
            }
            diagnostics.append(expected).append(" unique crafting page, model, and normal/advanced origin lines=")
                    .append(markerCount).append('\n');
        }
    }

    private static void openCraftingForItem(Minecraft minecraft, StringBuilder diagnostics, ItemStack item) {
        assertItemModel(minecraft, item);
        var pages = craftingPagesFor(item);
        if (pages.isEmpty()) throw new AssertionError("Missing crafting page for " + item);
        var recipe = pages.get(0);
        openPage(minecraft, recipe);
        diagnostics.append(recipe.getId()).append(" crafting page opened\n");
    }

    /**
     * Requires exactly one real survival workbench page for a formerly missing recipe and opens it.
     *
     * <p>The page is resolved from the actual outputs in the final EMI manager, so a data-driven
     * {@code crafting/<id>} recipe and a Java-built {@code shaped/<id>} recipe are treated the same.
     * More than one page for the same target is a duplicate, not an accepted alternative.</p>
     */
    private static void openSurvivalCraft(Minecraft minecraft, StringBuilder diagnostics, ItemStack item,
                                          String label) {
        assertItemModel(minecraft, item);
        var pages = craftingPagesFor(item);
        if (pages.isEmpty()) {
            throw new AssertionError("Missing survival crafting page for " + label + " (" + item + ")");
        }
        if (pages.size() > 1) {
            throw new AssertionError("Duplicate survival crafting pages for " + label + ": "
                    + pages.stream().map(page -> page.getId().toString()).toList());
        }
        openPage(minecraft, pages.get(0));
        diagnostics.append(label).append(" survival craft page ")
                .append(pages.get(0).getId()).append(" opened\n");
    }

    /** All final EMI crafting pages in this addon whose output is the given item. */
    private static List<EmiRecipe> craftingPagesFor(ItemStack item) {
        return EmiApi.getRecipeManager().getRecipes().stream()
                .filter(candidate -> candidate.getCategory() == VanillaEmiRecipeCategories.CRAFTING)
                .filter(candidate -> candidate.getId() != null &&
                        NAMESPACE.equals(candidate.getId().getNamespace()))
                .filter(candidate -> candidate.getOutputs().stream()
                        .anyMatch(output -> output.getItemStack().is(item.getItem())))
                .toList();
    }

    private static void assertItemModel(Minecraft minecraft, ItemStack item) {
        var model = minecraft.getItemRenderer().getModel(item, minecraft.level, minecraft.player, 0);
        if (item.isEmpty() || model == minecraft.getModelManager().getMissingModel()) {
            throw new AssertionError("Missing inventory model for " + item);
        }
    }

    /**
     * Reads the merged client pack stack, never the workspace: only the resource manager proves
     * which pack's steam part model Forge actually loads. The {@code gtceu:steam_input_hatch}
     * gateway is shipped by both GTCEu and this addon, so the four {@code is_formed}/{@code steel}
     * variants must select the addon parent ({@code steam_power_hatch}) instead of GTCEu's native
     * {@code part/steam_hatch}, that parent must resolve to the GTCEu pump cover overlay, and the
     * two addon process hatches must keep their input/output direction arrows.
     */
    private static void assertSteamPartModels(Minecraft minecraft, StringBuilder diagnostics) {
        var gateway = ResourceLocation.fromNamespaceAndPath("gtceu",
                "models/block/machine/steam_input_hatch.json");
        var sourcePack = minecraft.getResourceManager().getResource(gateway)
                .map(resource -> String.valueOf(resource.sourcePackId())).orElse("unknown");
        var variants = activeAsset(minecraft, gateway).getAsJsonObject("variants");
        if (variants == null || !variants.keySet().equals(STEAM_POWER_HATCH_VARIANTS)) {
            throw new AssertionError("Active " + gateway + " variants "
                    + (variants == null ? "null" : variants.keySet())
                    + " are not the four is_formed/steel states");
        }
        for (String variant : STEAM_POWER_HATCH_VARIANTS) {
            var model = variants.getAsJsonObject(variant).getAsJsonObject("model");
            var parent = model == null ? null : model.get("parent");
            if (parent == null || !STEAM_POWER_HATCH.equals(parent.getAsString())) {
                throw new AssertionError("Active " + gateway + " variant " + variant + " selects "
                        + parent + " instead of " + STEAM_POWER_HATCH + "; GTCEu won the pack order");
            }
        }
        var template = activeAsset(minecraft,
                id("models/block/machine/template/steam_power_hatch.json"));
        var overlay = template.getAsJsonObject("textures").get("overlay");
        if (overlay == null || !STEAM_POWER_HATCH_OVERLAY.equals(overlay.getAsString())) {
            throw new AssertionError("Active steam power hatch template overlay " + overlay
                    + " is not " + STEAM_POWER_HATCH_OVERLAY);
        }
        for (var hatch : PROCESS_HATCH_ARROWS.entrySet()) {
            var model = activeAsset(minecraft, id("models/block/machine/" + hatch.getKey() + ".json"));
            for (var variant : model.getAsJsonObject("variants").entrySet()) {
                var arrow = variant.getValue().getAsJsonObject().getAsJsonObject("model")
                        .getAsJsonObject("textures").get("overlay");
                if (arrow == null || !hatch.getValue().equals(arrow.getAsString())) {
                    throw new AssertionError("Active " + hatch.getKey() + " variant "
                            + variant.getKey() + " arrow " + arrow + " is not " + hatch.getValue());
                }
            }
        }
        diagnostics.append("live pack stack selects ").append(STEAM_POWER_HATCH)
                .append(" for the 4 formed/steel steam_input_hatch variants with overlay ")
                .append(STEAM_POWER_HATCH_OVERLAY).append(", both process hatch arrows")
                .append(" (source pack ").append(sourcePack).append(")\n");
    }

    /** Reads one asset JSON from the merged client pack stack; the workspace copy is untouched. */
    private static JsonObject activeAsset(Minecraft minecraft, ResourceLocation location) {
        var resource = minecraft.getResourceManager().getResource(location);
        if (resource.isEmpty()) {
            throw new AssertionError("No resource pack provides the active asset " + location);
        }
        try (var reader = resource.get().openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException failure) {
            throw new AssertionError("Could not read the active asset " + location, failure);
        }
    }

    private static void checkPhenolic(Minecraft minecraft, StringBuilder diagnostics) {
        assertOutputIndex(EmiStack.of(GTItems.PHENOLIC_BOARD.asStack()), id("heat_chemical/phenolic/board"));
        assertOutputIndex(EmiStack.of(CoalChemistryMaterials.RAW_COAL_TAR.getFluid()),
                id("heat_distillation/coal_dry_distillation"), id("heat_distillation/lignite_dry_distillation"));
        assertOutputIndex(EmiStack.of(PhenolicTrial.PHENOLIC_RESIN.getFluid()),
                id("heat_chemical/phenolic/resin"));

        diagnostics.append("Thermal curing is the only phenolic board output page; tar and resin sources verified\n");
    }

    private static void assertOutputIndex(EmiStack output, ResourceLocation... expected) {
        List<ResourceLocation> actual = EmiApi.getRecipeManager().getRecipesByOutput(output).stream()
                .map(EmiRecipe::getId).toList();
        if (actual.size() != expected.length || !new HashSet<>(actual).equals(Set.of(expected))) {
            throw new AssertionError("Unexpected EMI producers for " + output.getId() + ": " + actual);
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

    /**
     * Resolves the loaded recipe behind an indexed EMI page and requires a real {@link GTRecipe},
     * so a present EMI id alone never proves the shipped production recipe exists.
     */
    private static GTRecipe loadedGtRecipe(Minecraft minecraft, ResourceLocation page) {
        var loaded = minecraft.level.getRecipeManager().byKey(page).orElse(null);
        if (!(loaded instanceof GTRecipe recipe)) {
            throw new AssertionError("The EMI page " + page
                    + " must be backed by a loaded GTRecipe, found " + loaded);
        }
        return recipe;
    }

    /** The permanent pressure receipt: a chamber page carries its exact declared pascal value. */
    private static void assertPressure(Minecraft minecraft, String path, double pascals) {
        GTRecipe recipe = loadedGtRecipe(minecraft, id(path));
        boolean declared = recipe.data.contains(BronzePressureRecipes.PRESSURE_DATA_KEY);
        double actual = recipe.data.getDouble(BronzePressureRecipes.PRESSURE_DATA_KEY);
        if (!declared || Double.compare(actual, pascals) != 0) {
            throw new AssertionError("The pressure page " + path + " must carry " + pascals
                    + " Pa, found " + actual + " declared=" + declared);
        }
    }

    /**
     * One rendered label rectangle: the explicit LDLib widget position plus the real localized text
     * width, so overlap and bounds are checked on what the page actually draws.
     */
    private record RenderedLabel(LabelWidget widget, String text, int x, int y, int width, int height) {

        boolean overlaps(RenderedLabel other) {
            return x < other.x + other.width && other.x < x + width &&
                    y < other.y + other.height && other.y < y + height;
        }
    }

    private static String recipePath(EmiRecipe page) {
        var id = page.getId();
        if (id == null || !NAMESPACE.equals(id.getNamespace())) {
            throw new AssertionError("The opened native HU page must be addon-owned, found " + id);
        }
        return id.getPath();
    }

    /**
     * Builds the real {@link GTRecipeWidget} from the loaded recipe (the exact class and constructor
     * {@code GTEmiRecipe} uses) and asserts the recipe-specific HU and temperature labels. Only the
     * two localized text fields declared on {@link LabelWidget} are reflected; no unrelated screen
     * object graph is walked.
     */
    private static void assertNativeHuPage(String path, GTRecipe recipe) {
        long[] law = NATIVE_PAGE_LAWS.get(path);
        if (law == null) {
            throw new AssertionError("Unexpected native HU recipe page " + path);
        }
        long expectedHeat = law[0];
        int expectedKelvin = (int) law[1];
        WidgetGroup widget = new GTRecipeWidget(recipe);
        int pageWidth = widget.getSizeWidth();
        int pageHeight = widget.getSizeHeight();
        List<RenderedLabel> labels = new ArrayList<>();
        for (LabelWidget label : widget.getWidgetsByType(LabelWidget.class)) {
            String text = labelText(label);
            if (text.isEmpty()) continue;
            int width = Math.max(label.getSizeWidth(), Minecraft.getInstance().font.width(text));
            int height = Math.max(label.getSizeHeight(), Minecraft.getInstance().font.lineHeight);
            RenderedLabel rendered = new RenderedLabel(label, text, label.getPositionX(),
                    label.getPositionY(), width, height);
            if (rendered.x() < 0 || rendered.y() < 0 ||
                    rendered.x() + rendered.width() > pageWidth ||
                    rendered.y() + rendered.height() > pageHeight) {
                throw new AssertionError("Native HU page " + path + " label '" + text + "' at " +
                        rendered.x() + "," + rendered.y() + " (" + rendered.width() + "x" +
                        rendered.height() + ") is outside the " + pageWidth + "x" + pageHeight +
                        " widget");
            }
            labels.add(rendered);
        }
        RenderedLabel heatLabel = null;
        RenderedLabel temperatureLabel = null;
        for (RenderedLabel label : labels) {
            String text = label.text();
            if (text.contains("EU/t")) {
                throw new AssertionError("Native HU page " + path +
                        " must not show an EU/t placeholder, found label: " + text);
            }
            if (text.contains("HU")) {
                if (!text.contains("HU/t")) {
                    throw new AssertionError("Native HU page " + path +
                            " must render the per-tick HU line, found: " + text);
                }
                if (!containsNumber(text, expectedHeat)) {
                    throw new AssertionError("Native HU page " + path + " must render exactly " +
                            expectedHeat + " HU/t, found: " + text);
                }
                if (heatLabel != null) {
                    throw new AssertionError("Native HU page " + path +
                            " must render exactly one HU label, second: " + text);
                }
                heatLabel = label;
            } else if (text.contains("K") && containsNumber(text, expectedKelvin)) {
                if (temperatureLabel != null) {
                    throw new AssertionError("Native HU page " + path +
                            " must render exactly one " + expectedKelvin + " K label, second: " + text);
                }
                temperatureLabel = label;
            }
        }
        if (heatLabel == null) {
            throw new AssertionError("Native HU page " + path + " has no " + expectedHeat + " HU/t label");
        }
        if (temperatureLabel == null) {
            throw new AssertionError("Native HU page " + path + " has no " + expectedKelvin + " K label");
        }
        if (heatLabel.y() <= temperatureLabel.y()) {
            throw new AssertionError("Native HU page " + path +
                    " must place the HU label after the declared temperature label, HU y=" +
                    heatLabel.y() + ", temperature y=" + temperatureLabel.y());
        }
        if (heatLabel.overlaps(temperatureLabel)) {
            throw new AssertionError("Native HU page " + path +
                    " HU label and temperature label rectangles overlap: HU " + heatLabel.x() + "," +
                    heatLabel.y() + " " + heatLabel.width() + "x" + heatLabel.height() +
                    ", temperature " + temperatureLabel.x() + "," + temperatureLabel.y() + " " +
                    temperatureLabel.width() + "x" + temperatureLabel.height());
        }
        for (int first = 0; first < labels.size(); first++) {
            for (int second = first + 1; second < labels.size(); second++) {
                RenderedLabel a = labels.get(first);
                RenderedLabel b = labels.get(second);
                if (a.overlaps(b)) {
                    throw new AssertionError("Native HU page " + path + " text rectangles overlap: '" +
                            a.text() + "' at " + a.x() + "," + a.y() + " " + a.width() + "x" +
                            a.height() + " and '" + b.text() + "' at " + b.x() + "," + b.y() + " " +
                            b.width() + "x" + b.height());
                }
            }
        }
    }

    private static boolean containsNumber(String text, long value) {
        return java.util.regex.Pattern.compile("(?<!\\d)" + value + "(?!\\d)").matcher(text).find();
    }

    /**
     * Reads the localized text of a LabelWidget. LDLib 1.0.40 exposes no text getter: the text is
     * either a Component or a String supplier, both declared on LabelWidget itself. Only those two
     * localized fields are reflected.
     */
    private static String labelText(LabelWidget label) {
        try {
            Field componentField = LabelWidget.class.getDeclaredField("component");
            componentField.setAccessible(true);
            Object component = componentField.get(label);
            if (component instanceof net.minecraft.network.chat.Component text) {
                return text.getString();
            }
            Field supplierField = LabelWidget.class.getDeclaredField("textSupplier");
            supplierField.setAccessible(true);
            Object supplier = supplierField.get(label);
            if (supplier instanceof java.util.function.Supplier<?> textSupplier) {
                Object value = textSupplier.get();
                return value == null ? "" : value.toString();
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not read a LabelWidget text field", failure);
        }
        return "";
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    private static void checkIndustrialPrimitiveBlastFurnaceTooltip(Minecraft minecraft, StringBuilder diagnostics) {
        String base = NAMESPACE + ".machine.industrial_primitive_blast_furnace.";
        var stack = item("industrial_primitive_blast_furnace");
        for (String locale : List.of("en_us", "zh_cn")) {
            Language previous = Language.getInstance();
            try {
                Language.inject(ClientLanguage.loadFrom(minecraft.getResourceManager(), List.of(locale), false));
                for (var flag : List.of(TooltipFlag.NORMAL, TooltipFlag.ADVANCED)) {
                    var lines = stack.getTooltipLines(minecraft.player, flag).stream()
                            .map(Component::getString).toList();
                    for (String suffix : List.of("tooltip", "heating", "cooling", "speed", "example", "limit")) {
                        String key = base + suffix;
                        String translated = Component.translatable(key).getString();
                        if (translated.equals(key)) {
                            throw new AssertionError("Missing translation for " + key + " in " + locale + " " + flag);
                        }
                        long matches = lines.stream().filter(translated::equals).count();
                        if (matches != 1) {
                            throw new AssertionError("Expected exactly one translated line for " + key + " in "
                                    + locale + " " + flag + ", got " + matches + " in " + lines);
                        }
                        if (suffix.equals("example")) {
                            for (String number : List.of("800", "500", "640", "700", "512")) {
                                if (!translated.contains(number)) {
                                    throw new AssertionError("Expected " + key + " in " + locale + " " + flag
                                            + " to contain " + number + ", got " + translated);
                                }
                            }
                        } else if (suffix.equals("limit")) {
                            var limits = List.of("700", "1100", "1500");
                            var shown = List.of(translated.split("\\D+")).stream().filter(limits::contains).toList();
                            if (!shown.equals(limits)) {
                                throw new AssertionError("Incorrect auxiliary heat limits in " + locale + " for "
                                        + flag + ": " + translated);
                            }
                        }
                    }
                }
                diagnostics.append("Industrial Primitive Blast Furnace tooltip verified for ").append(locale)
                        .append(" (limits 700/1100/1500 K)")
                        .append('\n');
            } finally {
                Language.inject(previous);
            }
        }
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
