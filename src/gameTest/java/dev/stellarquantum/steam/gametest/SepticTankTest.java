package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IEnvironmentalHazardEmitter;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SepticTankMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SepticTankTest {
    private static final BlockPos CONTROLLER = new BlockPos(2, 1, 0);
    private static final BlockPos ITEM_IN = new BlockPos(1, 1, 0);
    private static final BlockPos ITEM_OUT = new BlockPos(3, 1, 0);
    private static final BlockPos FLUID_IN = new BlockPos(1, 4, 4);
    private static final BlockPos FLUID_OUT = new BlockPos(3, 4, 4);
    private static final ResourceLocation FERMENTED_BIOMASS =
            ResourceLocation.fromNamespaceAndPath("gtceu", "fermenter/fermented_biomass");

    @GameTest(template = "septic_tank", timeoutTicks = 600)
    public static void fermentsBiomassWithoutEnergyAndConservesVolumes(GameTestHelper helper) {
        var machine = controller(helper);
        var biomass = hatch(helper, FLUID_IN).tank;
        var fermented = hatch(helper, FLUID_OUT).tank;
        var logic = machine.getRecipeLogic();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for septic tank"))
                .thenExecute(() -> helper.assertTrue(
                        biomass.fill(GTMaterials.Biomass.getFluid(100), FluidAction.EXECUTE) == 100,
                        "Fluid input hatch must accept biomass"))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for fermentation"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getLastRecipe() != null &&
                                    FERMENTED_BIOMASS.equals(logic.getLastRecipe().id),
                            "Expected the stock fermented biomass recipe");
                    helper.assertTrue(logic.getDuration() == 150, "Fermentation must keep its original duration");
                    helper.assertTrue(logic.getLastRecipe().getInputEUt().getTotalEU() == 0,
                            "The septic tank must not consume EU");
                    helper.assertTrue(machine.getHazardStrengthPerOperation() == 0.0025f,
                            "The septic tank must use the original 0.0025 pollution strength");
                    helper.assertTrue(biomass.getFluidInTank(0).isEmpty(), "The input must be consumed once");
                })
                .thenWaitUntil(() -> helper.assertTrue(fermented.getFluidInTank(0).getAmount() == 100,
                        "Waiting for exactly 100 mB fermented biomass"))
                .thenExecute(() -> {
                    helper.assertTrue(fermented.getFluidInTank(0).isFluidEqual(
                                    GTMaterials.FermentedBiomass.getFluid(1)),
                            "Wrong fermentation product");
                    helper.assertFalse(fermented.getFluidInTank(0).isEmpty(), "Expected fermented biomass");
                    assertEmpty(helper, bus(helper, ITEM_IN).getInventory());
                    assertEmpty(helper, bus(helper, ITEM_OUT).getInventory());
                })
                .thenSucceed();
    }

    @GameTest(template = "septic_tank", timeoutTicks = 600)
    public static void requiresEveryIOHatchType(GameTestHelper helper) {
        var machine = controller(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for septic tank"))
                .thenExecute(() -> helper.setBlock(FLUID_OUT, net.minecraft.world.level.block.Blocks.BRICKS))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "Missing output hatch must invalidate"))
                .thenExecute(() -> helper.setBlock(FLUID_OUT,
                        com.gregtechceu.gtceu.common.data.GTMachines.FLUID_EXPORT_HATCH[1].getBlock()))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Restoring the hatch must reform"))
                .thenExecute(() -> helper.setBlock(ITEM_IN, net.minecraft.world.level.block.Blocks.BRICKS))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "Missing input bus must invalidate"))
                .thenExecute(() -> helper.setBlock(ITEM_IN,
                        com.gregtechceu.gtceu.common.data.GTMachines.ITEM_IMPORT_BUS[1].getBlock()))
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Restoring the bus must reform"))
                .thenSucceed();
    }

    private static SepticTankMachine controller(GameTestHelper helper) {
        return (SepticTankMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
    }

    private static ItemBusPartMachine bus(GameTestHelper helper, BlockPos pos) {
        return (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static void assertEmpty(GameTestHelper helper, IItemHandler inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            helper.assertTrue(inventory.getStackInSlot(slot).isEmpty(),
                    "Expected an empty septic tank inventory, found " + inventory.getStackInSlot(slot));
        }
    }
}
