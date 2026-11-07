package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamRecipeIdTest {
    @GameTest(template = "empty")
    public static void multiblockPreviewIdsDoNotShadowServerRecipes(GameTestHelper helper) {
        // Mirror GTM's MultiblockInfoEmiCategory registration and MultiblockInfoEmiRecipe#getId.
        var recipes = helper.getLevel().getRecipeManager();
        var conflicts = new ArrayList<String>();
        for (var definition : GTRegistries.MACHINES) {
            var id = definition.getId();
            if (definition instanceof MultiblockMachineDefinition multiblock && multiblock.isRenderXEIPreview()
                    && GTSteamModern.MOD_ID.equals(id.getNamespace())) {
                recipes.byKey(id).ifPresent(recipe -> conflicts.add(id + " (" + recipe.getType() + ")"));
            }
        }
        conflicts.sort(String::compareTo);
        helper.assertTrue(conflicts.isEmpty(), "GTM EMI multiblock preview IDs collide with loaded server recipes: "
                + String.join(", ", conflicts)
                + ". Give the recipe its own ID, e.g. crafting/<controller> for a crafting recipe.");
        helper.succeed();
    }
}
