package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks both vacuum tube component assembler recipes through the loaded recipe manager.
 *
 * <p>The component item is owned by a separate work order, so this test identifies the product by
 * registry ID instead of referencing a {@code SteamItems} field. It verifies the recipes are native
 * LV assembler entries and consume exactly the upstream inputs.
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VacuumComponentRecipesTest {

    @GameTest(template = "empty")
    public static void vacuumTubeComponentRecipesKeepUpstreamValues(GameTestHelper helper) {
        assertVacuumComponents(helper, "vacuum_tube_components_copper", GTMaterials.Copper, 2);
        assertVacuumComponents(helper, "vacuum_tube_components_annealed_copper", GTMaterials.AnnealedCopper, 4);
        helper.succeed();
    }

    private static void assertVacuumComponents(GameTestHelper helper, String path, Material wire, int outputCount) {
        var id = id("assembler/" + path);
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe r && r.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                "Missing native assembler recipe " + id);
        var recipe = (GTRecipe) loaded;

        helper.assertTrue(recipe.duration == 200 && recipe.getInputEUt().getTotalEU() == 30,
                id + " must run 200 ticks at 30 EU/t, got " + recipe.duration + " ticks at "
                        + recipe.getInputEUt().getTotalEU() + " EU/t");

        var itemInputs = new ArrayList<>(RecipeHelper.getInputContents(recipe, ItemRecipeCapability.CAP));
        helper.assertTrue(itemInputs.size() == 3,
                id + " must have exactly three item inputs, got " + itemInputs.size());
        assertConsumes(helper, itemInputs, id, GTItems.GLASS_TUBE.asStack(), "glass tube");
        assertConsumes(helper, itemInputs, id, ChemicalHelper.get(TagPrefix.bolt, GTMaterials.Steel, 2),
                "steel bolts");
        assertConsumes(helper, itemInputs, id, ChemicalHelper.get(TagPrefix.wireGtSingle, wire, 2),
                wire.getResourceLocation().getPath() + " wire");
        helper.assertTrue(itemInputs.isEmpty(),
                id + " must consume only a glass tube, two steel bolts and two wires");

        var fluidInputs = RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP);
        helper.assertTrue(fluidInputs.size() == 1 &&
                        fluidInputs.get(0).test(GTMaterials.RedAlloy.getFluid(144)) &&
                        fluidInputs.get(0).getAmount() == 144,
                id + " must consume exactly 144 mB red alloy");

        var itemOutputs = RecipeHelper.getOutputContents(recipe, ItemRecipeCapability.CAP);
        helper.assertTrue(itemOutputs.size() == 1,
                id + " must have exactly one item output, got " + itemOutputs.size());
        var product = itemOutputs.get(0).getItems()[0];
        helper.assertTrue(ForgeRegistries.ITEMS.getKey(product.getItem()).equals(id("vacuum_tube_component")),
                id + " must produce stellar_quantum_steam:vacuum_tube_component, got "
                        + ForgeRegistries.ITEMS.getKey(product.getItem()));
        helper.assertTrue(product.getCount() == outputCount,
                id + " must produce " + outputCount + " components, got " + product.getCount());
    }

    private static void assertConsumes(GameTestHelper helper, List<Ingredient> inputs, ResourceLocation id,
                                       ItemStack expected, String description) {
        var iterator = inputs.iterator();
        while (iterator.hasNext()) {
            var ingredient = iterator.next();
            var stacks = ingredient.getItems();
            if (stacks.length > 0 && ingredient.test(expected) && stacks[0].getCount() == expected.getCount()) {
                iterator.remove();
                return;
            }
        }
        helper.assertTrue(false, id + " must consume exactly " + expected.getCount() + " " + description);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
