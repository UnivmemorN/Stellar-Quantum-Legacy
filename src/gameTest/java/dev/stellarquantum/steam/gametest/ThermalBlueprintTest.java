package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatAlloyFurnaceMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Acceptance GameTest of the shipped production {@code heat_alloy_furnace} blueprint.
 *
 * <p>Unlike the programmatic shell in {@link HeatAlloyFurnaceTest}, this test loads the real
 * {@code data/stellar_quantum_steam/structures/heat_alloy_furnace.nbt} resource. The duplicate
 * copy under {@code src/gameTest/resources} was deleted because it was byte-identical to the main
 * resource: keeping only the main copy guarantees that the shipped blueprint itself is what the
 * pattern check, the actual heat hatch and the real dense lead lava source are exercised against.</p>
 *
 * <p>GameTest stores template blocks one block below the test-body origin, so the stored NBT
 * coordinates map to test-body coordinates with {@code y + 1}. The shipped NBT controller is
 * stored at (1,1,0) facing north, its LV heat input hatch at (1,1,1) facing up, an item input bus
 * at (0,1,0), an item output bus at (2,1,2) and the dense lead lava combustor at (1,0,1) directly
 * below the hatch. Casing and firebox sample positions come from the same file.</p>
 *
 * <p>No fuel is loaded and no HU fixture is written: this test only accepts the actual formed
 * production blueprint and its real heat-part wiring. The existing programmatic case already
 * covers the full cooking/internal recipe flow.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalBlueprintTest {

    // Test-body positions: shipped NBT coordinates with y + 1.
    private static final BlockPos CONTROLLER = new BlockPos(1, 2, 0); // NBT (1,1,0) north
    private static final BlockPos HEAT_HATCH = new BlockPos(1, 2, 1); // NBT (1,1,1) up
    private static final BlockPos LAVA_SOURCE = new BlockPos(1, 1, 1); // NBT (1,0,1) outputs up
    private static final BlockPos ITEM_INPUT = new BlockPos(0, 2, 0); // NBT (0,1,0)
    private static final BlockPos ITEM_OUTPUT = new BlockPos(2, 2, 2); // NBT (2,1,2)
    private static final BlockPos FIREBOX = new BlockPos(0, 3, 1); // NBT (0,2,1) steel firebox
    private static final BlockPos CASING = new BlockPos(2, 2, 0); // NBT (2,1,0) steel solid casing

    @GameTest(template = "heat_alloy_furnace", timeoutTicks = 300)
    public static void shippedBlueprintFormsAndPoolsItsActualHeatHatch(GameTestHelper helper) {
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(controller(helper).isFormed(),
                        "Waiting for the shipped heat_alloy_furnace blueprint to form; " + describe(helper)))
                .thenExecute(() -> {
                    var level = helper.getLevel();
                    var machine = controller(helper);
                    var hatch = heatHatch(helper);

                    // The actual production pattern must match, not a rebuilt shell.
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "The shipped blueprint must match the production pattern; " + describe(helper));
                    helper.assertTrue(machine.isFormed(),
                            "The shipped blueprint must form; " + describe(helper));

                    // Definition class and shell materials of the real controller.
                    helper.assertTrue(machine.getClass() == HeatAlloyFurnaceMachine.class,
                            "The production controller must be HeatAlloyFurnaceMachine, was " + machine.getClass());
                    helper.assertTrue(machine.getDefinition() == ThermalMachines.HEAT_ALLOY_FURNACE,
                            "The controller must use the registered heat alloy furnace definition, was " +
                                    machine.getDefinition().getId());
                    helper.assertTrue(machine.getDefinition().getId().getPath().equals("heat_alloy_furnace"),
                            "The production definition id must be heat_alloy_furnace, was " +
                                    machine.getDefinition().getId());
                    helper.assertTrue(level.getBlockState(helper.absolutePos(CASING))
                                    .is(GTBlocks.CASING_STEEL_SOLID.get()),
                            "The shipped shell must use steel solid casing at " + CASING + ", found " +
                                    level.getBlockState(helper.absolutePos(CASING)));
                    helper.assertTrue(level.getBlockState(helper.absolutePos(FIREBOX))
                                    .is(GTBlocks.FIREBOX_STEEL.get()),
                            "The shipped shell must use the steel firebox at " + FIREBOX + ", found " +
                                    level.getBlockState(helper.absolutePos(FIREBOX)));

                    // Actual production parts and the real dense lead lava source below the hatch.
                    helper.assertTrue(MetaMachine.getMachine(level, helper.absolutePos(ITEM_INPUT))
                                    instanceof ItemBusPartMachine,
                            "The shipped blueprint must have an item input bus at " + ITEM_INPUT);
                    helper.assertTrue(MetaMachine.getMachine(level, helper.absolutePos(ITEM_OUTPUT))
                                    instanceof ItemBusPartMachine,
                            "The shipped blueprint must have an item output bus at " + ITEM_OUTPUT);
                    helper.assertFalse(hatch.isExport,
                            "The shipped heat hatch at " + HEAT_HATCH + " must be an input hatch");
                    helper.assertTrue(lava(helper).canOutputHeat(Direction.UP),
                            "The dense lead lava source below the hatch must output upwards; " +
                                    describe(helper));

                    // Exactly one real heat part, and the bank must pool the actual hatch container.
                    int heatParts = 0;
                    for (var part : machine.getParts()) {
                        if (part instanceof HeatHatchMachine heat) {
                            heatParts++;
                            helper.assertFalse(heat.isExport,
                                    "The production pattern allows only input heat hatches, found export " + heat);
                        }
                    }
                    helper.assertTrue(heatParts == 1,
                            "The shipped blueprint must attach exactly one heat part, found " + heatParts +
                                    "; " + describe(helper));
                    helper.assertTrue(machine.getHeatBank().getContainers().size() == 1,
                            "The controller bank must pool exactly one input hatch container, found " +
                                    machine.getHeatBank().getContainers().size() + "; " + describe(helper));
                    helper.assertTrue(machine.getHeatBank().getContainers().get(0) == hatch.getHeatContainer(),
                            "The controller bank must be attached to the actual hatch at " + HEAT_HATCH +
                                    "; " + describe(helper));
                    helper.assertTrue(machine.getHeatBank().getHeatCapacity() ==
                                    hatch.getHeatContainer().getHeatCapacity(),
                            "The bank capacity must be the real hatch capacity; " + describe(helper));
                })
                // Replacing the real steel firebox with casing must fail the shipped pattern.
                .thenExecute(() -> helper.setBlock(FIREBOX, GTBlocks.CASING_STEEL_SOLID.get()))
                .thenExecute(() -> helper.assertFalse(controller(helper).checkPatternWithLock(),
                        "A casing in the firebox position must fail the shipped pattern; " + describe(helper)))
                .thenWaitUntil(() -> helper.assertFalse(controller(helper).isFormed(),
                        "The shipped blueprint must become invalid without its steel firebox; " +
                                describe(helper)))
                .thenExecute(() -> helper.setBlock(FIREBOX, GTBlocks.FIREBOX_STEEL.get()))
                .thenWaitUntil(() -> helper.assertTrue(controller(helper).isFormed(),
                        "Restoring the steel firebox must reform the shipped blueprint; " + describe(helper)))
                .thenExecute(() -> {
                    var machine = controller(helper);
                    var hatch = heatHatch(helper);
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "The reformed shipped blueprint must match the production pattern; " +
                                    describe(helper));
                    helper.assertTrue(machine.getHeatBank().getContainers().size() == 1 &&
                                    machine.getHeatBank().getContainers().get(0) == hatch.getHeatContainer(),
                            "Reforming the shipped blueprint must reattach the actual heat hatch; " +
                                    describe(helper));
                })
                .thenSucceed();
    }

    private static HeatAlloyFurnaceMachine controller(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        helper.assertTrue(machine instanceof HeatAlloyFurnaceMachine,
                "Expected the heat alloy furnace at " + CONTROLLER + " but found " + machine);
        return (HeatAlloyFurnaceMachine) machine;
    }

    private static HeatHatchMachine heatHatch(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(HEAT_HATCH));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected the LV heat input hatch at " + HEAT_HATCH + " but found " + machine);
        return (HeatHatchMachine) machine;
    }

    private static LavaCombustorMachine lava(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(LAVA_SOURCE));
        helper.assertTrue(machine instanceof LavaCombustorMachine,
                "Expected the shipped dense lead lava source at " + LAVA_SOURCE + " but found " + machine);
        return (LavaCombustorMachine) machine;
    }

    private static String describe(GameTestHelper helper) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        if (!(machine instanceof HeatAlloyFurnaceMachine alloy)) return "controller=" + machine;
        return "formed=" + alloy.isFormed() + " patternError=" + alloy.getMultiblockState().error +
                " bankHU=" + alloy.getHeatBank().getHeatStored() + " bankT=" +
                alloy.getHeatBank().getTemperature() + "K gameTime=" +
                helper.getLevel().getGameTime();
    }
}
