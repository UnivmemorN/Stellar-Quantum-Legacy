package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzeSteamEjectorMachine;
import dev.stellarquantum.steam.BronzeVacuumChamberMachine;
import dev.stellarquantum.steam.IPressureContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("stellar_quantum_pressure_lab")
@PrefixGameTestTemplate(false)
public final class BronzeVacuumLayoutTest {
    private static final String TEMPLATE = "pressure_workshop";
    private static final BlockPos CHAMBER = new BlockPos(4, 1, 2);
    private static final double TARGET = IPressureContainer.NOMINAL_VACUUM_PA * 1.05D;

    @GameTest(template = TEMPLATE, timeoutTicks = 7400)
    public static void directSinglePump(GameTestHelper h) {
        var chamber = placeChamber(h);
        var pump = placePump(h, CHAMBER.west(), Direction.WEST);
        measure(h, chamber, List.of(pump), "one direct", 160);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 7400)
    public static void twoDirectPumps(GameTestHelper h) {
        var chamber = placeChamber(h);
        var west = placePump(h, CHAMBER.west(), Direction.WEST);
        var east = placePump(h, CHAMBER.east(), Direction.EAST);
        measure(h, chamber, List.of(west, east), "two direct", 240);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 7400)
    public static void singlePumpThroughPipe(GameTestHelper h) {
        var chamber = placeChamber(h);
        var pipe = CHAMBER.west();
        h.setBlock(pipe, BronzePressureMachines.BRONZE_PRESSURE_PIPE.getBlock());
        var pump = placePump(h, pipe.west(), Direction.WEST);
        measure(h, chamber, List.of(pump), "one through one pipe", 240);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 7400)
    public static void twoPumpsCommonPipe(GameTestHelper h) {
        var chamber = placeChamber(h);
        var pipe = CHAMBER.west();
        h.setBlock(pipe, BronzePressureMachines.BRONZE_PRESSURE_PIPE.getBlock());
        var west = placePump(h, pipe.west(), Direction.WEST);
        var south = placePump(h, pipe.south(), Direction.SOUTH);
        measure(h, chamber, List.of(west, south), "two through one pipe", 320);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 7400)
    public static void secondDirectPumpWithoutSteam(GameTestHelper h) {
        var chamber = placeChamber(h);
        var west = placePump(h, CHAMBER.west(), Direction.WEST);
        placePump(h, CHAMBER.east(), Direction.EAST);
        measure(h, chamber, List.of(west), "two direct, one supplied", 240);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 150)
    public static void onlyLegalChamberFacesConnectDirectly(GameTestHelper h) {
        var chamber = placeChamber(h);
        var pump = placePump(h, CHAMBER.west(), Direction.WEST);
        pump.steamTank.fillInternal(GTMaterials.Steam.getFluid(1600), FluidAction.EXECUTE);
        chamber.setFrontFacing(Direction.WEST);
        h.startSequence().thenIdle(40).thenExecute(() -> {
            h.assertTrue(pump.getPressurePa() < IPressureContainer.EARTH_PRESSURE, "Pump must be working");
            h.assertTrue(chamber.getPressurePa() == IPressureContainer.EARTH_PRESSURE, "Front must be sealed");
            chamber.setFrontFacing(Direction.NORTH);
            chamber.setOutputFacing(Direction.WEST);
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(chamber.getPressurePa() == IPressureContainer.EARTH_PRESSURE, "Vent must be sealed");
            chamber.setOutputFacing(Direction.SOUTH);
        }).thenWaitUntil(() -> h.assertTrue(chamber.getPressurePa() < IPressureContainer.EARTH_PRESSURE,
                "The same pump must evacuate the same chamber through its now open side")).thenSucceed();
    }

    private static BronzeVacuumChamberMachine placeChamber(GameTestHelper h) {
        h.setBlock(CHAMBER, BronzePressureMachines.BRONZE_VACUUM_CHAMBER.getBlock());
        var chamber = (BronzeVacuumChamberMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(CHAMBER));
        chamber.setOutputFacing(Direction.SOUTH);
        chamber.setFrontFacing(Direction.NORTH);
        h.assertTrue(chamber.getPressurePa() == IPressureContainer.EARTH_PRESSURE, "Start at atmosphere");
        return chamber;
    }

    private static BronzeSteamEjectorMachine placePump(GameTestHelper h, BlockPos pos, Direction front) {
        h.setBlock(pos, BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock());
        var pump = (BronzeSteamEjectorMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
        pump.setFrontFacing(front);
        pump.setPressureFacing(front.getOpposite());
        h.assertTrue(h.getBlockState(pos.relative(front)).isAir(), "Pump front must be clear at " + pos);
        return pump;
    }

    private static void measure(GameTestHelper h, BronzeVacuumChamberMachine chamber,
            List<BronzeSteamEjectorMachine> supplied, String layout, int expectedStrokes) {
        long start = h.getLevel().getGameTime();
        int[] accepted = new int[supplied.size()];
        h.startSequence().thenWaitUntil(() -> {
            for (int i = 0; i < supplied.size(); i++) {
                accepted[i] += supplied.get(i).steamTank.fillInternal(
                        GTMaterials.Steam.getFluid(BronzeSteamEjectorMachine.STEAM_CAPACITY), FluidAction.EXECUTE);
            }
            h.assertTrue(chamber.getPressurePa() < TARGET, "Waiting for tube pressure in " + layout);
        }).thenExecute(() -> {
            int total = 0;
            for (int i = 0; i < supplied.size(); i++) {
                int spent = accepted[i] - supplied.get(i).steamTank.getFluidInTank(0).getAmount();
                h.assertTrue(spent > 0, "Every supplied pump must work in " + layout);
                total += spent;
            }
            long ticks = h.getLevel().getGameTime() - start;
            int strokes = total / BronzeSteamEjectorMachine.STEAM_PER_PULSE;
            // Local pairwise equalization and machine tick offsets move the crossing by a few strokes.
            h.assertTrue(Math.abs(strokes - expectedStrokes) <= 8, "Unexpected pump strokes: " + layout + " " + strokes);
            long expectedTicks = 20L * expectedStrokes / supplied.size();
            h.assertTrue(Math.abs(ticks - expectedTicks) <= 100, "Unexpected pump-down time: " + layout + " " + ticks);
            System.out.println("Bronze vacuum: " + layout + ", ticks=" + ticks + ", steam_mB=" + total
                    + ", chamber_Pa=" + chamber.getPressurePa());
        }).thenSucceed();
    }
}
