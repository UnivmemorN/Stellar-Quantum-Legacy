package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamCentrifugeTest {
    private static final String TEMPLATE = "steam_centrifuge";
    // GameTest positions are relative to the structure block, one block below the blueprint.
    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos GEARBOX = new BlockPos(2, 2, 2);
    private static final BlockPos STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos FLUID_INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos FLUID_OUTPUT = new BlockPos(3, 1, 0);

    @GameTest(template = "empty")
    public static void showsCentrifugeDescriptionOnce(GameTestHelper helper) {
        ItemStack controller = SteamMachines.STEAM_CENTRIFUGE.asStack();
        String description = Component.translatable("stellar_quantum_steam.machine.steam_centrifuge.tooltip").getString();
        for (TooltipFlag flag : new TooltipFlag[]{TooltipFlag.NORMAL, TooltipFlag.ADVANCED}) {
            long count = controller.getTooltipLines(null, flag).stream()
                    .map(Component::getString)
                    .filter(description::equals)
                    .count();
            helper.assertTrue(count == 1, "Expected one centrifuge description with " + flag + ", found " + count);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void reformsAfterGearboxReplacement(GameTestHelper helper) {
        var machine = controller(helper);
        helper.assertTrue(machine.checkPatternWithLock(), "Original north-facing blueprint must match");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for initial formation"))
                .thenExecute(() -> helper.setBlock(GEARBOX, Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "Missing gearbox must invalidate machine"))
                .thenExecute(() -> {
                    helper.assertFalse(machine.checkPatternWithLock(), "Missing gearbox must fail matching");
                    helper.setBlock(GEARBOX, GTBlocks.CASING_BRONZE_GEARBOX.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for automatic reformation"))
                .thenSucceed();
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

    @GameTest(template = TEMPLATE)
    public static void enforcesHatchLimits(GameTestHelper helper) {
        var machine = controller(helper);
        var casing = GTBlocks.CASING_BRONZE_BRICKS.get();
        var fifth = new BlockPos(4, 1, 1);
        helper.setBlock(STEAM, casing);
        helper.assertFalse(machine.checkPatternWithLock(), "Zero steam hatches must fail");
        helper.setBlock(STEAM, GTMachines.STEAM_HATCH.getBlock());
        helper.setBlock(fifth, GTMachines.STEAM_HATCH.getBlock());
        helper.assertFalse(machine.checkPatternWithLock(), "Two steam hatches must fail");
        helper.setBlock(fifth, casing);

        // Replace the four demonstration ports, then exercise each limit independently.
        helper.setBlock(FLUID_INPUT, casing);
        helper.setBlock(FLUID_OUTPUT, casing);
        helper.setBlock(new BlockPos(1, 2, 0), casing);
        helper.setBlock(new BlockPos(3, 2, 0), casing);
        helper.assertTrue(machine.checkPatternWithLock(), "All four I/O port types are optional");

        for (MachineDefinition port : new MachineDefinition[] {
                GTMachines.STEAM_IMPORT_BUS, GTMachines.STEAM_EXPORT_BUS,
                GTMachines.FLUID_IMPORT_HATCH[GTValues.LV], GTMachines.FLUID_EXPORT_HATCH[GTValues.LV]}) {
            for (int x = 0; x < 4; x++) {
                helper.setBlock(new BlockPos(x, 1, 1), port.getBlock());
            }
            helper.assertTrue(machine.checkPatternWithLock(), "Four " + port.getId() + " must fit");
            helper.setBlock(fifth, port.getBlock());
            helper.assertFalse(machine.checkPatternWithLock(), "Five " + port.getId() + " must fail");
            for (int x = 0; x < 5; x++) {
                helper.setBlock(new BlockPos(x, 1, 1), casing);
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void separatesButaneUsingSteam(GameTestHelper helper) {
        var machine = controller(helper);
        var steam = fluidHatch(helper, STEAM).tank;
        var input = fluidHatch(helper, FLUID_INPUT).tank;
        var output = fluidHatch(helper, FLUID_OUTPUT).tank;
        var logic = machine.getRecipeLogic();
        // GTM's butane_separation: 320 mB -> 370 mB LPG, 20 ticks at 5 EU/t.
        // Five batches available, enough steam for exactly one four-way run (27 EU/t * 2 mB/EU * 7 ticks).
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam centrifuge to form"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(378), FluidAction.EXECUTE) == 378,
                            "Steam hatch must accept steam");
                    helper.assertTrue(input.fill(GTMaterials.Butane.getFluid(1600), FluidAction.EXECUTE) == 1600,
                            "Fluid input must accept butane");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for butane separation to start"))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe.parallels == 4, "Five available batches must be capped at four");
                    helper.assertTrue(recipe.duration == 7, "Modified recipe must take seven ticks");
                    helper.assertTrue(recipe.getInputEUt().getTotalEU() == 27, "Expected 27 EU/t before steam conversion");
                })
                .thenWaitUntil(() -> helper.assertTrue(output.getFluidInTank(0).isFluidStackIdentical(
                        GTMaterials.LPG.getFluid(1480)), "Expected exactly 1480 mB LPG"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.getFluidInTank(0).isEmpty(), "Expected 378 mB total steam consumption");
                    helper.assertTrue(input.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(320)),
                            "The fifth portion of butane must remain in the input hatch");
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void rejectsMvGlowstoneSeparation(GameTestHelper helper) {
        var machine = controller(helper);
        var inputBus = (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(1, 2, 0)));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam centrifuge to form"))
                .thenExecute(() -> {
                    var steam = fluidHatch(helper, STEAM).tank;
                    steam.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE);
                    var inventory = inputBus.getInventory();
                    helper.assertTrue(inventory.insertItem(0, new ItemStack(Items.GLOWSTONE_DUST, 2), false).isEmpty(),
                            "Steam input bus must accept glowstone dust");
                    var recipeId = GTCEu.id("centrifuge/glowstone_separation");
                    var type = machine.getRecipeType();
                    var recipe = type.getRecipesInCategory(type.getCategory()).stream()
                            .filter(candidate -> candidate.id.equals(recipeId)).findFirst().orElseThrow();
                    helper.assertTrue(recipe.getInputEUt().getTotalEU() == 80, "Expected the stock 80 EU/t recipe");
                    helper.assertTrue(machine.doModifyRecipe(recipe) == null, "An LV machine must reject 80 EU/t");
                    machine.getRecipeLogic().findAndHandleRecipe();
                    helper.assertTrue(inventory.getStackInSlot(0).getCount() == 2, "Rejected input must stay in its bus");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 16000, "Rejected recipe must not use steam");
                })
                .thenSucceed();
    }

    private static void assertRotatedBlueprint(GameTestHelper helper) {
        helper.assertTrue(controller(helper).checkPatternWithLock(), "Rotated blueprint must match");
        helper.succeed();
    }

    private static SteamParallelMultiblockMachine controller(GameTestHelper helper) {
        return (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
    }

    private static FluidHatchPartMachine fluidHatch(GameTestHelper helper, BlockPos pos) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }
}
