package dev.stellarquantum.steam.clienttest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamMachines;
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
import java.util.TreeMap;

@Mod.EventBusSubscriber(modid = "stellar_quantum_steam", value = Dist.CLIENT)
public final class EmiClientTest {
    private static final String NAMESPACE = "stellar_quantum_steam";
    private static final Path RESULT = Path.of("emi-test-result.txt");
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
                var crafting = manager.getRecipe(id("crafting/" + machine));
                var structure = manager.getRecipe(id(machine));
                if (crafting == null || crafting.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                    throw new AssertionError("Missing crafting page for " + machine);
                }
                if (structure == null || !structure.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                    throw new AssertionError("Missing multiblock page for " + machine);
                }
                openPage(minecraft, crafting);
                openPage(minecraft, structure);
                diagnostics.append(machine).append(" crafting and structure pages opened\n");
            }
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
            for (String item : List.of("ulv_electric_pump", "ulv_electric_piston", "ulv_conveyor_module",
                    "ulv_robot_arm",
                    "bone_ceramic_clay_dust",
                    "unburned_ceramic_tiles", "burned_ceramic_tiles", "galvanized_ceramic_tile",
                    "galvanized_porcelain_tiles", "primitive_import_hatch", "primitive_export_hatch",
                    "sealed_wood_wall", "sealed_wood_bottom",
                    "cactus_charcoal", "cactus_coal", "sugar_charcoal", "sugar_coal")) {
                assertItemModel(minecraft, new ItemStack(ForgeRegistries.ITEMS.getValue(id(item))));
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
