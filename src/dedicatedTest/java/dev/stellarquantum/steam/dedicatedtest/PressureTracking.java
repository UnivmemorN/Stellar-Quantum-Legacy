package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzeSteamEjectorMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * One real bronze steam ejector readout for the dedicated tracking suite. Inert (no placement,
 * {@code true} readiness) unless {@code sq.test.pressureTracking} is set.
 */
final class PressureTracking {
    private static final String EXPECTATION = "sq.test.pressureTracking";
    private static final String WITNESS = "ejector-pa";
    private static final double AMBIENT_PA = 101_325.0D;
    private static final double REFERENCE_PA = 100_325.0D;
    private static final int STEAM_MB = 160;
    private static final int MAX_TICKS = 200;

    private static boolean placed;
    private static boolean fed;
    private static boolean observed;
    private static boolean clientLogged;
    private static int waitTicks;
    private static String diagnostic = "pressure readout not started";

    private PressureTracking() {}

    private static boolean expected() {
        return Boolean.getBoolean(EXPECTATION);
    }

    /** Places the ejector 14 blocks above the tracked controller, in clear tracked air. */
    static void place(ServerLevel level, BlockPos controller) {
        if (!expected() || placed) {
            return;
        }
        BlockPos pump = controller.above(14);
        level.setBlockAndUpdate(pump,
                BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock().defaultBlockState());
        if (level.getBlockState(pump).getBlock()
                != BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock()) {
            throw new AssertionError("Could not place the bronze steam ejector at " + pump);
        }
        placed = true;
        diagnostic = "placed ejector at " + pump;
    }

    /** Feeds exactly one pulse, then waits for the real stable 100325.0 Pa and persists it once. */
    static boolean serverReady(ServerLevel level, BlockPos controller) throws Exception {
        if (!expected()) {
            return true;
        }
        if (!placed) {
            throw new AssertionError("PressureTracking.place must run before serverReady");
        }
        BlockPos pump = controller.above(14);
        MetaMachine machine = MetaMachine.getMachine(level, pump);
        if (!(machine instanceof BronzeSteamEjectorMachine ejector)) {
            diagnostic = "waiting for BronzeSteamEjectorMachine at " + pump + ": " + machine;
            return retry();
        }
        if (!fed) {
            BlockEntity blockEntity = level.getBlockEntity(pump);
            IFluidHandler tank = blockEntity == null ? null
                    : blockEntity.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)
                            .resolve().orElse(null);
            if (tank == null) {
                diagnostic = "no Forge fluid handler at " + pump;
                return retry();
            }
            int accepted = tank.fill(GTMaterials.Steam.getFluid(STEAM_MB),
                    IFluidHandler.FluidAction.EXECUTE);
            if (accepted != STEAM_MB) {
                throw new AssertionError("The bronze ejector accepted " + accepted + " mB steam, "
                        + "expected " + STEAM_MB + " mB at " + pump);
            }
            fed = true;
            return false;
        }
        double pressure = ejector.getPressurePa();
        if (pressure == AMBIENT_PA) {
            diagnostic = "waiting for the ejector pulse at " + pump;
            return retry();
        }
        if (pressure != REFERENCE_PA) {
            throw new AssertionError("The bronze ejector readout is " + pressure + " Pa, expected "
                    + "exactly " + REFERENCE_PA + " Pa after one " + STEAM_MB + " mB pulse at "
                    + pump);
        }
        if (!observed) {
            TrackingProtocol.write(WITNESS, Double.toString(pressure));
            observed = true;
            TrackingProtocol.log("ASSERT ejector-pa=" + pressure + " at " + pump
                    + " after one natural pulse");
        }
        return true;
    }

    /** Compares the real remote machine readout with the server witness and the literal value. */
    static boolean clientReady(Level level) throws Exception {
        if (!expected()) {
            return true;
        }
        BlockPos pump = TrackingProtocol.position().above(14);
        MetaMachine machine = MetaMachine.getMachine(level, pump);
        if (!(machine instanceof BronzeSteamEjectorMachine ejector)) {
            diagnostic = "waiting for BronzeSteamEjectorMachine at " + pump + ": " + machine;
            return retry();
        }
        if (!TrackingProtocol.has(WITNESS)) {
            diagnostic = "waiting for the server " + WITNESS + " witness";
            return retry();
        }
        double server = Double.parseDouble(TrackingProtocol.read(WITNESS).trim());
        if (server != REFERENCE_PA) {
            throw new AssertionError("The server " + WITNESS + " witness is " + server
                    + " Pa, expected " + REFERENCE_PA + " Pa");
        }
        double pressure = ejector.getPressurePa();
        if (pressure == AMBIENT_PA) {
            diagnostic = "waiting for the client ejector sync at " + pump;
            return retry();
        }
        if (pressure != REFERENCE_PA) {
            throw new AssertionError("The client ejector readout is " + pressure + " Pa, expected "
                    + "exactly " + REFERENCE_PA + " Pa below ambient " + AMBIENT_PA + " Pa at "
                    + pump);
        }
        if (pressure != server) {
            throw new AssertionError("The client ejector readout " + pressure
                    + " Pa differs from the server witness " + server + " Pa");
        }
        if (!clientLogged) {
            clientLogged = true;
            TrackingProtocol.log("ASSERT client ejector-pa=" + pressure + " at " + pump
                    + " matches the server witness and " + REFERENCE_PA + " Pa");
        }
        return true;
    }

    private static boolean retry() {
        if (++waitTicks > MAX_TICKS) {
            throw new AssertionError("Pressure readout not ready after " + MAX_TICKS + " ticks: "
                    + diagnostic);
        }
        return false;
    }
}
