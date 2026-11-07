package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

import static dev.stellarquantum.steam.gametest.SteamTestRig.count;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamExtractorTest {
    private static final ResourceLocation RESIN = GTCEu.id("extractor/raw_rubber_from_resin");
    private static final ResourceLocation BRICKS = GTCEu.id("extractor/extract_coke_oven_bricks");

    @GameTest(template = "steam_extractor", timeoutTicks = 600)
    public static void extractsFiveStickyResinAsFourThenOne(GameTestHelper helper) {
        var rubber = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        SteamTestRig.extractor(helper).runFullThenTail(helper, RESIN, GTItems.STICKY_RESIN.get(), rubber, 4, 3, 55)
                .thenSucceed();
    }

    @GameTest(template = "steam_extractor", timeoutTicks = 600)
    public static void runsResinAndCokeBricksAsSeparateBatches(GameTestHelper helper) {
        var rig = SteamTestRig.extractor(helper);
        var logic = rig.machine().getRecipeLogic();
        var resin = GTItems.STICKY_RESIN.get();
        var casing = GTBlocks.CASING_COKE_BRICKS.get().asItem();
        var rubber = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        var brick = GTItems.COKE_OVEN_BRICK.get();
        var first = new ResourceLocation[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, new ItemStack(resin));
                    rig.load(helper, 1, new ItemStack(casing));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the first mixed input"))
                .thenExecute(() -> {
                    first[0] = logic.getLastRecipe().id;
                    boolean resinFirst = RESIN.equals(first[0]);
                    helper.assertTrue(resinFirst || BRICKS.equals(first[0]), "Unexpected recipe " + first[0]);
                    rig.batchStarted(helper, first[0], 1);
                    helper.assertTrue(count(rig.input(), resin) == (resinFirst ? 0 : 1) &&
                                    count(rig.input(), casing) == (resinFirst ? 1 : 0),
                            "Starting one recipe must leave the unrelated material in the same bus");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() &&
                                !logic.getLastRecipe().id.equals(first[0]), "Waiting for the other recipe"))
                .thenExecute(() -> {
                    boolean resinFirst = RESIN.equals(first[0]);
                    rig.batchStarted(helper, resinFirst ? BRICKS : RESIN, 1);
                    helper.assertTrue(count(rig.output(), rubber) == (resinFirst ? 3 : 0) &&
                                    count(rig.output(), brick) == (resinFirst ? 0 : 4),
                            "Only the finished recipe's products may be in the bus");
                    helper.assertTrue(count(rig.input(), casing) == 0 && count(rig.input(), resin) == 0,
                            "The second batch must consume the remaining material");
                })
                .thenWaitUntil(() -> helper.assertTrue(count(rig.output(), rubber) == 3 &&
                        count(rig.output(), brick) == 4, "Both recipes must yield their complete output"))
                .thenSucceed();
    }

    @GameTest(template = "steam_extractor", timeoutTicks = 600)
    public static void rejectsNativeGlassExtractionWithoutAFluidOutlet(GameTestHelper helper) {
        var lens = ForgeRegistries.ITEMS.getValue(GTCEu.id("red_glass_lens"));
        assertBlocked(helper, GTCEu.id("extractor/extract_red_glass_lens"), lens, GTMaterials.Glass.getFluid(108), ItemStack.EMPTY);
    }

    @GameTest(template = "steam_extractor", timeoutTicks = 600)
    public static void rejectsItemAndFluidOutputsWithoutAFluidOutlet(GameTestHelper helper) {
        var recipe = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "extractor/item_fluid_output_probe");
        assertBlocked(helper, recipe, Items.STRUCTURE_VOID,
                new FluidStack(Fluids.LAVA, 100), new ItemStack(Items.GLOWSTONE_DUST));
    }

    private static void assertBlocked(GameTestHelper h, ResourceLocation id, Item input, FluidStack expectedFluid,
                                      ItemStack expectedItem) {
        var loaded = h.getLevel().getRecipeManager().byKey(id).orElse(null);
        h.assertTrue(loaded instanceof GTRecipe recipe && recipe.getType() == GTRecipeTypes.EXTRACTOR_RECIPES,
                "Missing extractor recipe " + id);
        var recipe = (GTRecipe) loaded;
        var itemInputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        h.assertTrue(input != null && itemInputs.size() == 1 &&
                        ItemRecipeCapability.CAP.of(itemInputs.get(0).content).test(new ItemStack(input)),
                id + " must accept the item selected for the outlet test");
        var fluids = recipe.getOutputContents(FluidRecipeCapability.CAP);
        h.assertTrue(fluids.size() == 1, "Expected one fluid product in " + id);
        var fluid = FluidRecipeCapability.CAP.of(fluids.get(0).content);
        h.assertTrue(fluid.test(expectedFluid) && fluid.getAmount() == expectedFluid.getAmount(),
                "Wrong fluid product in " + id);
        var items = recipe.getOutputContents(ItemRecipeCapability.CAP);
        h.assertTrue(expectedItem.isEmpty() ? items.isEmpty() : items.size() == 1 &&
                        ItemRecipeCapability.CAP.of(items.get(0).content).test(expectedItem),
                "Wrong item products in " + id);
        h.assertTrue(recipe.getInputEUt().getTotalEU() > 0 && recipe.getInputEUt().getTotalEU() <= 32,
                id + " must fit the steam machine voltage limit");
        var rig = SteamTestRig.extractor(h);
        var rubber = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        rig.start(h)
                .thenExecute(() -> {
                    var ports = rig.machine().getCapabilitiesFlat().get(IO.OUT);
                    h.assertTrue(ports != null && ports.getOrDefault(FluidRecipeCapability.CAP, List.of()).isEmpty(),
                            "The formed production structure must have no fluid output");
                    h.assertTrue(rig.machine().getVoidingMode() == VoidingMode.VOID_NONE, "Expected default voiding");
                    rig.load(h, 0, new ItemStack(input));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    assertUntouched(h, rig, input);
                    rig.machine().setVoidingMode(VoidingMode.VOID_FLUIDS);
                    // Reinsert to notify recipe search when changing the overflow setting.
                    rig.input().setStackInSlot(0, ItemStack.EMPTY);
                    rig.load(h, 0, new ItemStack(input));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    h.assertTrue(rig.machine().getVoidingMode() == VoidingMode.VOID_FLUIDS,
                            "The fluid overflow setting must remain enabled during the second attempt");
                    assertUntouched(h, rig, input);
                    // The import bus disallows external extraction. Replace its slot as in the player UI.
                    rig.input().setStackInSlot(0, ItemStack.EMPTY);
                    rig.load(h, 0, GTItems.STICKY_RESIN.asStack());
                })
                .thenWaitUntil(() -> h.assertTrue(count(rig.output(), rubber) == 3,
                        "A known valid resin recipe must finish on the same formed and fuelled machine"))
                .thenExecute(() -> h.assertTrue(rig.steam().getFluidInTank(0).getAmount() < SteamTestRig.SUPPLY,
                        "The valid control must consume steam"))
                .thenSucceed();
    }

    private static void assertUntouched(GameTestHelper h, SteamTestRig rig, Item input) {
        h.assertTrue(count(rig.input(), input) == 1 && rig.steam().getFluidInTank(0).getAmount() == SteamTestRig.SUPPLY &&
                        !rig.machine().getRecipeLogic().isWorking(),
                "An unavailable fluid outlet must leave both the feed and the steam untouched");
        for (int slot = 0; slot < rig.output().getSlots(); slot++) {
            h.assertTrue(rig.output().getStackInSlot(slot).isEmpty(), "A blocked recipe must not emit partial products");
        }
    }
}
