package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.CircuitReplacementTrial;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Circuit tier of the two heat input hatches per profile: the full PCP/PGP/wPP pattern, plates,
 * casing and crafting wrench stay identical, G is the tier circuit tag, and that tag carries the
 * named example item the hatch must accept. The trial moves the LV hatch to ULV and the MV hatch to
 * LV; the default keeps LV/MV.
 */
final class CircuitTrialHatchAccessTest {

    private CircuitTrialHatchAccessTest() {}

    static void assertHatches(GameTestHelper helper, boolean trial) {
        helper.assertTrue(CircuitReplacementTrial.enabled() == trial,
                "assertHatches(" + trial + ") must run in the " + (trial ? "trial" : "default")
                        + " circuit profile, found " + CircuitReplacementTrial.enabled());

        Item steelPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel).getItem();
        Item aluminiumPlate = ChemicalHelper.get(TagPrefix.plate, GTMaterials.Aluminium).getItem();

        assertHatch(helper, "lv", ThermalMachines.LV_HEAT_INPUT_HATCH.asStack().getItem(),
                steelPlate, id("gtceu", "lv_machine_casing"),
                trial ? CustomTags.ULV_CIRCUITS : CustomTags.LV_CIRCUITS,
                trial ? GTItems.VACUUM_TUBE.get() : GTItems.ELECTRONIC_CIRCUIT_LV.get());
        assertHatch(helper, "mv", ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].asStack().getItem(),
                aluminiumPlate, id("gtceu", "mv_machine_casing"),
                trial ? CustomTags.LV_CIRCUITS : CustomTags.MV_CIRCUITS,
                trial ? GTItems.ELECTRONIC_CIRCUIT_LV.get() : GTItems.ELECTRONIC_CIRCUIT_MV.get());
        singleShaped(helper, "crafting/lv_heat_output_hatch",
                ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.LV].asStack().getItem());
    }

    private static void assertHatch(GameTestHelper helper, String tier, Item output, Item plate,
                                    ResourceLocation casingId, TagKey<Item> circuitTag, Item known) {
        ShapedRecipe shaped = singleShaped(helper, "crafting/" + tier + "_heat_input_hatch", output);
        helper.assertTrue(shaped.getWidth() == 3 && shaped.getHeight() == 3
                        && shaped.getIngredients().size() == 9,
                tier + " heat input hatch must keep the 3x3 PCP/PGP/wPP pattern");
        Set<Item> plateSet = Set.of(plate);
        Set<Item> casingSet = Set.of(requireItem(casingId));
        Ingredient circuit = Ingredient.of(circuitTag);
        Set<Item> circuitItems = items(circuit);
        Set<Item> wrenchItems = items(Ingredient.of(CustomTags.CRAFTING_WRENCHES));
        for (int slot : List.of(0, 2, 3, 5, 7, 8)) {
            assertSlot(helper, tier, shaped, slot, plateSet, "plate");
        }
        assertSlot(helper, tier, shaped, 1, casingSet, "casing");
        assertSlot(helper, tier, shaped, 4, circuitItems, "circuit tag " + circuitTag.location());
        assertSlot(helper, tier, shaped, 6, wrenchItems, "crafting wrench");
        helper.assertTrue(circuitItems.contains(known),
                tier + " circuit tag " + circuitTag.location() + " must contain the named "
                        + itemName(known) + ", found " + names(circuitItems));
        helper.assertTrue(circuit.test(new ItemStack(known)),
                tier + " center ingredient must accept the named " + itemName(known));
    }

    private static void assertSlot(GameTestHelper helper, String tier, ShapedRecipe recipe, int slot,
                                   Set<Item> expected, String what) {
        Set<Item> actual = items(recipe.getIngredients().get(slot));
        helper.assertTrue(actual.equals(expected), tier + " heat input hatch slot " + slot + " ("
                + what + ") must stay " + names(expected) + ", found " + names(actual));
    }

    private static Set<Item> items(Ingredient ingredient) {
        Set<Item> items = new HashSet<>();
        for (ItemStack stack : ingredient.getItems()) items.add(stack.getItem());
        return items;
    }

    private static ShapedRecipe singleShaped(GameTestHelper helper, String path, Item output) {
        ResourceLocation expectedId = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
        List<CraftingRecipe> matches = new ArrayList<>();
        for (CraftingRecipe candidate : helper.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (candidate.getResultItem(helper.getLevel().registryAccess()).is(output)) {
                matches.add(candidate);
            }
        }
        helper.assertTrue(matches.size() == 1, path + " must have exactly one workbench output, found "
                + matches.stream().map(match -> match.getId().toString()).toList());
        CraftingRecipe loaded = matches.get(0);
        helper.assertTrue(loaded.getId().equals(expectedId),
                path + " must keep its original id " + expectedId + ", found " + loaded.getId());
        helper.assertTrue(loaded instanceof ShapedRecipe,
                path + " must stay a shaped recipe, found " + loaded.getClass().getName());
        ItemStack result = loaded.getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(result.is(output) && result.getCount() == 1,
                path + " must keep one " + output + " as its result, found " + result);
        return (ShapedRecipe) loaded;
    }

    private static Item requireItem(ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null) throw new AssertionError("Missing heat input hatch ingredient " + id);
        return item;
    }

    private static String names(Set<Item> items) {
        return items.stream().map(CircuitTrialHatchAccessTest::itemName).sorted().toList().toString();
    }

    private static String itemName(Item item) {
        return ForgeRegistries.ITEMS.getKey(item).toString();
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }
}
