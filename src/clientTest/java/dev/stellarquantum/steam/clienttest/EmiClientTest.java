package dev.stellarquantum.steam.clienttest;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.registry.EmiRecipes;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.RecipeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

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
    private static Object readyManager;
    private static int readyTicks;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        var minecraft = Minecraft.getInstance();
        try {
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

            var crafting = manager.getRecipe(id("crafting/steam_centrifuge"));
            var structure = manager.getRecipe(id("steam_centrifuge"));
            if (crafting == null || crafting.getCategory() != VanillaEmiRecipeCategories.CRAFTING) {
                throw new AssertionError("Missing crafting page " + id("crafting/steam_centrifuge"));
            }
            if (structure == null || !structure.getCategory().getId().toString().equals("gtceu:multiblock_info")) {
                throw new AssertionError("Missing multiblock page " + id("steam_centrifuge"));
            }
            // Exercise actual page construction in addition to querying the recipe index.
            EmiApi.displayRecipe(crafting);
            if (!(minecraft.screen instanceof RecipeScreen)) {
                throw new AssertionError("Crafting page did not open an EMI RecipeScreen");
            }
            EmiApi.displayRecipe(structure);
            if (!(minecraft.screen instanceof RecipeScreen)) {
                throw new AssertionError("Multiblock page did not open an EMI RecipeScreen");
            }
            complete(minecraft, diagnostics + "Both centrifuge pages opened\nPASS\n");
        } catch (Throwable failure) {
            complete(minecraft, "FAIL\n" + failure + "\n");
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
