package dev.stellarquantum.steam.clienttest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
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

            for (var machine : List.of("steam_centrifuge", "steam_wire_mill", "steam_compressor", "steam_ore_washer")) {
                assertItemModel(minecraft, new ItemStack(ForgeRegistries.ITEMS.getValue(id(machine))));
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
            var pump = manager.getRecipe(id("ulv_electric_pump"));
            if (pump == null || pump.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                throw new AssertionError("Missing ULV pump crafting page");
            }
            openPage(minecraft, pump);
            assertItemModel(minecraft, new ItemStack(ForgeRegistries.ITEMS.getValue(id("ulv_electric_pump"))));
            assertItemModel(minecraft, ChemicalHelper.get(TagPrefix.rotor, GTMaterials.WroughtIron));
            complete(minecraft, diagnostics + "ULV pump crafting page opened\nPASS\n");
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
