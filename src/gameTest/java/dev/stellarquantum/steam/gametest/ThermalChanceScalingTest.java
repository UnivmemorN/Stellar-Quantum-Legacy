package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;

/**
 * Regression of the heat thermal centrifuge chance scaling.
 *
 * <p>{@code ThermalProcessing} copies chanced outputs without applying its parallel multiplier,
 * because GTM deliberately skips the modifier for chanced content. Once this adapter's tier boost
 * promotes such a content to 100%, the runtime treats it as a single guaranteed entry and no
 * longer scales it by the batch size. The promoted content must therefore be copied with the
 * actual parallel multiplier, while content that was already guaranteed (and was scaled by the
 * converter) must not be multiplied again.</p>
 *
 * <p>A synthetic 400 t / 30 EU/t thermal-centrifuge recipe with a guaranteed brick, a
 * 1000/10000 diamond at tier boost 5000 and one stone input is applied through the controller's
 * real definition modifier. At 1273 K the EV bank gives the P4 batch a recipe tier of MV, so the
 * diamond becomes 1000 + 5000 * 2 = 11000, clamped to 10000: exactly four diamonds next to the
 * four converter-scaled bricks. At 873 K a P1 batch gives the MV bank only one tier of boost:
 * 6000/10000, which stays chanced and must remain a single content. The P4 copy is also pushed
 * through the native {@link RecipeHelper#handleRecipeIO} output path into the real output bus, so
 * the actual item counts (4 diamonds + 4 bricks) are verified, not only the recipe contents.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalChanceScalingTest {

    private static final ResourceLocation RECIPE_ID = ResourceLocation.fromNamespaceAndPath(
            dev.stellarquantum.steam.GTSteamModern.MOD_ID, "gametest_chance_scaling");

    private ThermalChanceScalingTest() {}

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void promotedGuaranteedChanceScalesWithParallelsWithoutDoubleMultiplying(
            GameTestHelper helper) {
        var rig = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN,
                GTValues.EV);
        GTRecipe synthetic = GTRecipeBuilder.of(RECIPE_ID, GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES)
                .inputItems(new ItemStack(Items.STONE))
                .outputItems(new ItemStack(Items.BRICK))
                .chancedOutput(new ItemStack(Items.DIAMOND), 1000, 5000)
                .duration(400)
                .EUt(30)
                .buildRawRecipe();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the EV centrifuge chance-scaling fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 1273);
                    rig.loadItem(new ItemStack(Items.STONE, 4));

                    // 30 EU/t * 4 actual parallels = 120 EU/t (MV) against an EV bank:
                    // tier diff 2 turns 1000 + 5000 * 2 into 11000, clamped to 10000.
                    GTRecipe p4 = apply(helper, rig, synthetic, "P4");
                    helper.assertTrue(p4.parallels == 4,
                            "The 1273 K batch must run four actual parallels, found " + p4.parallels);
                    assertNoEu(helper, p4, "P4");
                    assertItemCount(helper, p4, Items.BRICK, 4, "P4");
                    assertItemCount(helper, p4, Items.DIAMOND, 4, "P4");
                    assertPromotedChance(helper, p4, Items.DIAMOND, "P4");
                    Content brick = contentOf(p4, Items.BRICK);
                    helper.assertTrue(brick != null && brick.chance == brick.maxChance &&
                                    brick.chance == 10000 && brick.tierChanceBoost == 0,
                            "The already-guaranteed brick must keep its converter-scaled 10000 " +
                                    "chance and no tier boost, got " + describe(brick));

                    // The promoted content is guaranteed, so this is deterministic: the real
                    // output bus must receive four bricks and four diamonds.
                    var result = RecipeHelper.handleRecipeIO(rig.machine(), p4, IO.OUT,
                            new HashMap<>());
                    helper.assertTrue(result.isSuccess(),
                            "The P4 output handling must succeed, got " + result + "; " +
                                    rig.describe());
                    helper.assertTrue(rig.itemCount(Items.DIAMOND) == 4,
                            "The promoted 100% diamond output must yield four items in the real " +
                                    "output bus, found " + rig.itemCount(Items.DIAMOND));
                    helper.assertTrue(rig.itemCount(Items.BRICK) == 4,
                            "The guaranteed brick output must yield four items in the real output " +
                                    "bus, found " + rig.itemCount(Items.BRICK));

                    // The manager-level synthetic recipe must stay completely untouched.
                    Content sourceDiamond = contentOf(synthetic, Items.DIAMOND);
                    helper.assertTrue(sourceDiamond != null && sourceDiamond.chance == 1000 &&
                                    sourceDiamond.maxChance == 10000 &&
                                    sourceDiamond.tierChanceBoost == 5000,
                            "The source diamond must stay 1000/10000 with tier boost 5000, got " +
                                    describe(sourceDiamond));
                    assertItemCount(helper, synthetic, Items.DIAMOND, 1, "source");
                    assertItemCount(helper, synthetic, Items.BRICK, 1, "source");

                    // 30 EU/t * 1 parallel = 30 EU/t (LV) against an MV bank: 1000 + 5000 = 6000.
                    // The content is not promoted, so it must stay one item per batch.
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 873);
                    rig.clearItems();
                    rig.loadItem(new ItemStack(Items.STONE, 1));
                    GTRecipe p1 = apply(helper, rig, synthetic, "P1");
                    helper.assertTrue(p1.parallels == 1,
                            "The 873 K batch must run one actual parallel, found " + p1.parallels);
                    assertNoEu(helper, p1, "P1");
                    assertItemCount(helper, p1, Items.BRICK, 1, "P1");
                    assertItemCount(helper, p1, Items.DIAMOND, 1, "P1");
                    Content p1Diamond = contentOf(p1, Items.DIAMOND);
                    helper.assertTrue(p1Diamond != null && p1Diamond.chance == 6000 &&
                                    p1Diamond.maxChance == 10000 && p1Diamond.tierChanceBoost == 0,
                            "The non-clamped P1 diamond must be 6000/10000 with tier boost 0, " +
                                    "got " + describe(p1Diamond));
                    helper.assertTrue(sourceDiamond.chance == 1000 &&
                                    sourceDiamond.tierChanceBoost == 5000,
                            "The source must remain unboosted after the P1 application");
                })
                .thenSucceed();
    }

    private static GTRecipe apply(GameTestHelper helper, OreCokeTestRig.CentrifugeRig rig,
            GTRecipe recipe, String label) {
        var modified = rig.machine().getDefinition().getRecipeModifier()
                .applyModifier(rig.machine(), recipe);
        helper.assertTrue(modified != null,
                "The centrifuge definition must accept the synthetic " + label + " recipe; " +
                        rig.describe());
        return modified;
    }

    private static void assertPromotedChance(GameTestHelper helper, GTRecipe recipe, Item item,
            String label) {
        Content content = contentOf(recipe, item);
        helper.assertTrue(content != null &&
                        content.chance == content.maxChance && content.chance == 10000 &&
                        content.tierChanceBoost == 0,
                "The " + label + " promoted " + item + " must be guaranteed at 10000/10000 with " +
                        "tier boost 0, got " + describe(content));
    }

    private static void assertNoEu(GameTestHelper helper, GTRecipe recipe, String label) {
        helper.assertTrue(recipe.getInputContents(EURecipeCapability.CAP).isEmpty() &&
                        recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty() &&
                        recipe.getInputEUt().getTotalEU() == 0L,
                "The " + label + " converted recipe must have no EU input left, got " +
                        recipe.getInputEUt().getTotalEU() + " EU/t");
    }

    private static void assertItemCount(GameTestHelper helper, GTRecipe recipe, Item item,
            long expected, String label) {
        long actual = itemOutputCount(recipe, item);
        helper.assertTrue(actual == expected,
                "The " + label + " recipe must contain " + expected + "x " + item + ", found " +
                        actual);
    }

    private static Content contentOf(GTRecipe recipe, Item item) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            var ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length == 1 && stacks[0].is(item)) return content;
        }
        return null;
    }

    private static long itemOutputCount(GTRecipe recipe, Item item) {
        long total = 0L;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            var ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length != 1 || !stacks[0].is(item)) continue;
            total += ingredient instanceof SizedIngredient sized
                    ? sized.getAmount()
                    : stacks[0].getCount();
        }
        return total;
    }

    private static String describe(Content content) {
        if (content == null) return "null";
        return content.chance + "/" + content.maxChance + " boost " + content.tierChanceBoost;
    }
}
