package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamWoodBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamBrewingTest {
    private static final String TEMPLATE = "steam_brewing";
    private static final BlockPos CONTROLLER = new BlockPos(1, 3, 0);
    private static final BlockPos STEAM = new BlockPos(0, 3, 0);
    private static final BlockPos ITEM_INPUT = new BlockPos(2, 5, 0);
    private static final BlockPos ITEM_OUTPUT = new BlockPos(2, 4, 0);
    private static final BlockPos FLUID_INPUT = new BlockPos(0, 5, 0);
    private static final BlockPos FLUID_OUTPUT = new BlockPos(1, 2, 1);
    private static final ResourceLocation BIOMASS = GTCEu.id("brewery/biomass_from_potato");
    private static final ResourceLocation LUBRICANT = GTCEu.id("brewery/lubricant_from_creosote_and_redstone");

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void formsNorthFacingBlueprint(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        helper.assertTrue(rig.machine.checkPatternWithLock(), "North-facing brewing vat blueprint must match");
        rig.start(helper).thenSucceed();
    }

    @GameTest(template = TEMPLATE, rotationSteps = 1)
    public static void matchesEast(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 2)
    public static void matchesSouth(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 3)
    public static void matchesWest(GameTestHelper helper) {
        assertRotatedBlueprint(helper);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void rejectsSwappedPorts(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        var wall = SteamWoodBlocks.SEALED_WOOD_WALL.get();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine.isFormed(), "Waiting for brewing vat to form"))
                // The central drain is the only process fluid output; a wall block also fits there.
                .thenExecute(() -> {
                    helper.setBlock(FLUID_OUTPUT, wall);
                    helper.assertTrue(rig.machine.checkPatternWithLock(),
                            "The drain may be replaced by a sealed wood wall without a fluid output");
                    helper.setBlock(FLUID_OUTPUT, GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "The central drain must accept the output hatch");
                })
                // A fluid output on a normal vat wall must fail.
                .thenExecute(() -> {
                    helper.setBlock(FLUID_OUTPUT, wall);
                    helper.setBlock(FLUID_INPUT, GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock());
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "A process fluid output on the vat wall must fail");
                    helper.setBlock(FLUID_INPUT, GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock());
                })
                // The drain is not a casing position for item buses or steam hatches.
                .thenExecute(() -> {
                    helper.setBlock(FLUID_OUTPUT, GTMachines.STEAM_IMPORT_BUS.getBlock());
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "An item bus in the central drain must fail");
                    helper.setBlock(FLUID_OUTPUT, GTMachines.STEAM_HATCH.getBlock());
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "A steam hatch in the central drain must fail");
                    helper.setBlock(FLUID_OUTPUT, GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "Restoring the drain must reform");
                })
                // Glass and the sealed wood bottom are not hatch positions either.
                .thenExecute(() -> {
                    helper.setBlock(FLUID_INPUT, Blocks.GLASS);
                    helper.assertFalse(rig.machine.checkPatternWithLock(),
                            "The glass window cannot replace the fluid input hatch");
                    helper.setBlock(FLUID_INPUT, GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock());
                    helper.assertTrue(rig.machine.checkPatternWithLock(), "Restoring the input hatch must reform");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void separatesSteamFromProcessFluid(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        var logic = rig.machine.getRecipeLogic();
        ItemStack potato = new ItemStack(Items.POTATO);
        rig.start(helper)
                .thenExecute(() -> {
                    helper.assertTrue(rig.steam.fill(GTMaterials.Water.getFluid(20), FluidAction.EXECUTE) == 0,
                            "The steam hatch must refuse process fluids");
                    rig.load(helper, 0, potato.copy());
                })
                .thenIdle(20)
                .thenExecute(() -> helper.assertFalse(logic.isWorking(),
                        "A dry vat must not brew without process water"))
                .thenExecute(() -> rig.fillFluidInput(helper, GTMaterials.Water.getFluid(20)))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the potato batch"))
                .thenExecute(() -> {
                    rig.batchStarted(helper, BIOMASS, 1);
                    helper.assertTrue(rig.steam.getFluidInTank(0).getFluid() == GTMaterials.Steam.getFluid(),
                            "Only steam may remain in the steam hatch");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 20, "Waiting for the biomass output"))
                .thenExecute(() -> {
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Biomass.getFluid(20)), "The process fluid must leave through the drain only");
                    helper.assertTrue(rig.steam.getFluidInTank(0).getFluid() == GTMaterials.Steam.getFluid(),
                            "The steam hatch must never contain the process fluid");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void brewsPotatoesAtFourPlusOne(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        var recipe = stockRecipe(rig.machine, BIOMASS);
        helper.assertTrue(recipe.duration == 160, "Expected the stock 160 tick potato recipe");
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 3, "Expected the stock 3 EU/t potato recipe");

        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, new ItemStack(Items.POTATO, 5));
                    rig.fillFluidInput(helper, GTMaterials.Water.getFluid(100));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the potato batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, BIOMASS, 4);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, Items.POTATO) == 1,
                            "The four-way batch must leave one potato");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).getAmount() == 20,
                            "The four-way batch must leave 20 mB water");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 80, "Waiting for 80 mB biomass"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 60,
                            "The four-way potato batch must take 60 server ticks");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Biomass.getFluid(80)), "Expected exactly 80 mB biomass");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the potato tail"))
                .thenExecute(() -> start[0] = rig.batchStarted(helper, BIOMASS, 1))
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 100, "Waiting for 100 mB biomass"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 60,
                            "The single potato tail must also take 60 server ticks");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Biomass.getFluid(100)), "Expected 100 mB biomass in total");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).isEmpty(), "All water must be consumed");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, Items.POTATO) == 0,
                            "All potatoes must be consumed");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void fortyMillibucketsOnlyBrewsTwoPortions(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, new ItemStack(Items.POTATO, 5));
                    rig.fillFluidInput(helper, GTMaterials.Water.getFluid(40));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the short water batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, BIOMASS, 2);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, Items.POTATO) == 3,
                            "Short water must leave three potatoes untouched");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 40, "Waiting for 40 mB biomass"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 60,
                            "The two-way short water batch must take 60 server ticks");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Biomass.getFluid(40)), "Exactly two portions of biomass must be brewed");
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "Without water the vat must stay idle");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, Items.POTATO) == 3,
                            "The three leftover potatoes must never be swallowed");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).isEmpty(), "The water tank must be empty");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void brewsLubricantAtFourPlusOne(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        var recipe = stockRecipe(rig.machine, LUBRICANT);
        helper.assertTrue(recipe.duration == 128, "Expected the stock 128 tick lubricant recipe");
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 4, "Expected the stock 4 EU/t lubricant recipe");

        var redstone = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Redstone);
        var logic = rig.machine.getRecipeLogic();
        var start = new long[1];
        rig.start(helper)
                .thenExecute(() -> {
                    rig.load(helper, 0, redstone.copyWithCount(5));
                    rig.fillFluidInput(helper, GTMaterials.Creosote.getFluid(5000));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the lubricant batch"))
                .thenExecute(() -> {
                    start[0] = rig.batchStarted(helper, LUBRICANT, 4);
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, redstone.getItem()) == 1,
                            "The four-way lubricant batch must leave one redstone dust");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).getAmount() == 1000,
                            "The four-way lubricant batch must leave 1000 mB creosote");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 4000, "Waiting for 4000 mB lubricant"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 48,
                            "The four-way lubricant batch must take 48 server ticks");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Lubricant.getFluid(4000)), "Expected exactly 4000 mB lubricant");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the lubricant tail"))
                .thenExecute(() -> start[0] = rig.batchStarted(helper, LUBRICANT, 1))
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() >= 5000, "Waiting for 5000 mB lubricant"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 48,
                            "The single lubricant tail must also take 48 server ticks");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isFluidStackIdentical(
                            GTMaterials.Lubricant.getFluid(5000)), "Expected 5000 mB lubricant in total");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, redstone.getItem()) == 0,
                            "All redstone dust must be consumed");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).isEmpty(), "All creosote must be consumed");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void recoversAfterBlockedFluidOutput(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        ItemStack potato = new ItemStack(Items.POTATO);
        var logic = rig.machine.getRecipeLogic();
        int capacity = rig.fluidOutput.getTankCapacity(0);
        helper.assertTrue(capacity >= 20, "The output hatch must have room for the product");
        rig.start(helper)
                .thenExecute(() -> {
                    rig.blockFluidOutput(GTMaterials.Biomass.getFluid(1));
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).getAmount() == capacity,
                            "The output hatch must be filled to its real capacity");
                    rig.load(helper, 0, potato.copy());
                    rig.fillFluidInput(helper, GTMaterials.Water.getFluid(20));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "A full process fluid output must prevent the batch");
                    helper.assertTrue(SteamMultiblockRig.count(rig.input, potato.getItem()) == 1,
                            "The blocked vat must not consume the potato");
                    helper.assertTrue(rig.fluidInput.getFluidInTank(0).getAmount() == 20,
                            "The blocked vat must not consume the water");
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).getAmount() == capacity,
                            "The blocked vat must not void the process fluid output");
                })
                .thenExecute(() -> {
                    rig.drainOutputFluid();
                    helper.assertTrue(rig.fluidOutput.getFluidInTank(0).isEmpty(), "The output hatch must be drainable");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the batch after draining"))
                .thenExecute(() -> rig.batchStarted(helper, BIOMASS, 1))
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.fluidOutput.getFluidInTank(0).getAmount() == 20, "Waiting for 20 mB biomass"))
                .thenSucceed();
    }

    private static void assertRotatedBlueprint(GameTestHelper helper) {
        var rig = SteamMultiblockRig.brewing(helper);
        helper.assertTrue(rig.machine.checkPatternWithLock(), "Rotated brewing vat blueprint must match");
        helper.succeed();
    }

    private static com.gregtechceu.gtceu.api.recipe.GTRecipe stockRecipe(SteamParallelMultiblockMachine machine,
            ResourceLocation id) {
        var type = machine.getRecipeType();
        return type.getCategories().stream().flatMap(category -> type.getRecipesInCategory(category).stream())
                .filter(candidate -> candidate.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing recipe " + id));
    }
}
