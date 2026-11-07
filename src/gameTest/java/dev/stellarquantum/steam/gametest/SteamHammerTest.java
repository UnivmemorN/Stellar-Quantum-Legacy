package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamHammerTest {
    @GameTest(template = "steam_hammer", timeoutTicks = 600)
    public static void decompressesRawIronBlocksInEightThenOneBatches(GameTestHelper helper) {
        SteamTestRig.hammer(helper).runFullThenTail(helper, GTCEu.id("forge_hammer/decompress_iron_to_raw_ore"),
                Items.RAW_IRON_BLOCK, Items.RAW_IRON, 8, 9, 55).thenSucceed();
    }

    @GameTest(template = "steam_hammer", timeoutTicks = 600)
    public static void hammersMixedRawBlocksInSeparateBatches(GameTestHelper helper) {
        SteamTestRig.hammer(helper).checkMixedInputs(helper,
                new SteamTestRig.Portion(GTCEu.id("forge_hammer/decompress_iron_to_raw_ore"),
                        Items.RAW_IRON_BLOCK, Items.RAW_IRON, 9),
                new SteamTestRig.Portion(GTCEu.id("forge_hammer/decompress_copper_to_raw_ore"),
                        Items.RAW_COPPER_BLOCK, Items.RAW_COPPER, 9));
    }

    @GameTest(template = "steam_hammer", timeoutTicks = 600)
    public static void hammersCobblestoneThenSiftsTheGravelInPlace(GameTestHelper helper) {
        var hammer = SteamTestRig.hammer(helper);
        var gravel = new ItemStack[1];
        var firstFlint = new int[1];
        var flint = ChemicalHelper.get(TagPrefix.gem, GTMaterials.Flint).getItem();
        hammer.runFullThenTail(helper, GTCEu.id("forge_hammer/cobblestone_to_gravel"),
                        Items.COBBLESTONE, Items.GRAVEL, 2, 1, 1)
                .thenExecute(() -> {
                    gravel[0] = hammer.output().extractItem(0, 3, false);
                    helper.assertTrue(gravel[0].is(Items.GRAVEL) && gravel[0].getCount() == 3 &&
                                    SteamTestRig.count(hammer.output(), Items.GRAVEL) == 0,
                            "All three gravel must be collected from the hammer output");
                    // Reuse the same isolated footprint for the second production blueprint.
                    for (var pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(4, 7, 4))) {
                        helper.setBlock(pos, Blocks.AIR);
                    }
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    var origin = helper.absolutePos(new BlockPos(0, 1, 0));
                    var sifter = helper.getLevel().getStructureManager().getOrCreate(
                            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "steam_sifter"));
                    helper.assertTrue(sifter.placeInWorld(helper.getLevel(), origin, origin,
                                    new StructurePlaceSettings(), helper.getLevel().random, 3),
                            "The sifter blueprint must fit inside the hammer footprint");
                })
                .thenWaitUntil(() -> helper.assertTrue(SteamSifterTest.controller(helper).isFormed(),
                        "Waiting for sifter formation"))
                .thenExecute(() -> {
                    var steam = SteamSifterTest.steamTank(helper);
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(SteamTestRig.SUPPLY),
                            FluidAction.EXECUTE) == SteamTestRig.SUPPLY, "The sifter must accept steam");
                    helper.assertTrue(SteamSifterTest.inputInventory(helper).insertItem(0, gravel[0], false).isEmpty(),
                            "The hammer's actual gravel must fit in the sifter");
                })
                .thenWaitUntil(() -> {
                    var logic = SteamSifterTest.controller(helper).getRecipeLogic();
                    helper.assertTrue(logic.isWorking() && GTCEu.id("sifter/gravel_sifting").equals(logic.getLastRecipe().id),
                            "The sifter must start the native gravel recipe");
                })
                .thenWaitUntil(() -> {
                    var logic = SteamSifterTest.controller(helper).getRecipeLogic();
                    helper.assertTrue(logic.isWorking() && logic.getLastRecipe().parallels == 1,
                            "Waiting for the final gravel batch");
                })
                .thenExecute(() -> {
                    firstFlint[0] = SteamTestRig.count(SteamSifterTest.outputInventory(helper), flint);
                    helper.assertTrue(firstFlint[0] >= 5 && firstFlint[0] <= 10,
                            "Two gravel must produce between five and ten flint");
                    helper.assertTrue(SteamTestRig.count(SteamSifterTest.inputInventory(helper), Items.GRAVEL) == 0,
                            "The tail must consume the final gravel");
                })
                .thenWaitUntil(() -> helper.assertTrue(!SteamSifterTest.controller(helper).getRecipeLogic().isWorking(),
                        "Waiting for the final gravel batch to finish"))
                .thenExecute(() -> {
                    var output = SteamSifterTest.outputInventory(helper);
                    int tail = SteamTestRig.count(output, flint) - firstFlint[0];
                    helper.assertTrue(tail >= 1 && tail <= 6, "One gravel must add one to six flint, found " + tail);
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        var stack = output.getStackInSlot(slot);
                        helper.assertTrue(stack.isEmpty() || stack.is(flint), "Unexpected sifter output " + stack);
                    }
                }).thenSucceed();
    }
}
