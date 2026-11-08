package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.HeatSourceMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Shared independent expectation table and placement helpers for the six GTSteam 1.9 source
 * families.
 *
 * <p>The voltage, capacity, temperature and flow tables below are literal expected values for
 * tiers 0..8. They are written out by hand (not read from {@link HeatSourceProfile}) so a bug in
 * the production formulas cannot silently move the test expectation with it. Only the
 * per-kind/per-density switches are literal copies of the source constants.</p>
 */
final class HeatSourceTestSupport {

    private static final String MOD_ID = "stellar_quantum_steam";

    /** Literal GT voltage table V[0..8] (GTValues.V is not consulted by the assertions). */
    static final long[] VOLTAGE = { 8, 32, 128, 512, 2048, 8192, 32768, 131072, 524288 };
    /** Literal V[tier] * 64. */
    static final long[] SOURCE_CAPACITY = { 512, 2048, 8192, 32768, 131072, 524288, 2097152, 8388608, 33554432 };
    /** Literal V[tier] * 20. */
    static final long[] SOURCE_FLOW = { 160, 640, 2560, 10240, 40960, 163840, 655360, 2621440, 10485760 };
    /** Literal (tier + 1) * 200 + 273. */
    static final int[] SOURCE_MAX_TEMPERATURE = { 473, 673, 873, 1073, 1273, 1473, 1673, 1873, 2073 };
    /** Literal material suffix per source tier (Lead, Bronze, Steel, Invar, Chrome, Titanium). */
    static final String[] MATERIAL_SUFFIX = { "lead", "bronze", "steel", "invar", "chrome", "titanium" };

    static final int ROOM_TEMPERATURE = 293;
    static final int MIN_OUTPUT_TEMPERATURE = 373;

    private HeatSourceTestSupport() {}

    /** Literal source parameters of one registered machine. */
    record Expected(HeatSourceProfile.Kind kind, int tier, boolean dense, String id,
            long capacity, int maxTemperature, long outputLimit, int heatPerFuelStep,
            int temperaturePerFuelStep, int baseHeatOutput, int cooldownInterval, int cooldownRate) {}

    static MachineDefinition[] definitions(HeatSourceProfile.Kind kind, boolean dense) {
        return switch (kind) {
            case COAL -> dense ? ThermalMachines.DENSE_COAL_COMBUSTOR : ThermalMachines.COAL_COMBUSTOR;
            case LAVA -> dense ? ThermalMachines.DENSE_LAVA_COMBUSTOR : ThermalMachines.LAVA_COMBUSTOR;
            case SOLAR -> dense ? ThermalMachines.DENSE_SOLAR_COMBUSTOR : ThermalMachines.SOLAR_COMBUSTOR;
        };
    }

    static String familyId(HeatSourceProfile.Kind kind) {
        return switch (kind) {
            case COAL -> "coal";
            case LAVA -> "lava";
            case SOLAR -> "solar";
        };
    }

    /**
     * Literal expectation for a source. The dense flag only changes the source's pressure
     * multipliers; the storage, ceiling and flow limits are the tier formulas for both variants.
     */
    static Expected expected(HeatSourceProfile.Kind kind, int tier, boolean dense) {
        int index = tier;
        int baseOutput = switch (kind) {
            case COAL -> dense ? 160 : 80;
            case LAVA -> dense ? 320 : 160;
            case SOLAR -> dense ? 160 : 80;
        };
        int cooldownInterval = switch (kind) {
            case COAL -> dense ? 40 : 45;
            case LAVA -> dense ? 40 : 45;
            case SOLAR -> dense ? 50 : 45;
        };
        int cooldownRate = switch (kind) {
            case COAL -> 5;
            case LAVA -> 1;
            case SOLAR -> 3;
        };
        String id = (dense ? "dense_" : "") + familyId(kind) + "_combustor_" + MATERIAL_SUFFIX[tier - 1];
        return new Expected(kind, tier, dense, id,
                SOURCE_CAPACITY[index],
                SOURCE_MAX_TEMPERATURE[index],
                SOURCE_FLOW[index],
                (int) (VOLTAGE[tier - 1] * (dense ? 2L : 1L) * 12L),
                tier * (dense ? 10 : 5),
                baseOutput,
                cooldownInterval,
                cooldownRate);
    }

    static Direction outputSide(HeatSourceMachine machine) {
        return machine.getProfile().outputsUpwards() ? Direction.UP : machine.getFrontFacing().getOpposite();
    }

    static BlockState facingState(Block block, Direction facing) {
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.setValue(BlockStateProperties.FACING, facing);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
        }
        return state;
    }

    static HeatSourceMachine placeSource(GameTestHelper helper, BlockPos pos, MachineDefinition definition,
            Direction facing) {
        // A same-position replacement with the same block id is a no-op for the level, which
        // would keep the previous machine's burn/tank/heat state. Clear the position first so
        // every placement is a genuinely fresh fixture.
        helper.setBlock(pos, Blocks.AIR);
        helper.setBlock(pos, facingState(definition.getBlock(), facing));
        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatSourceMachine,
                "Expected a heat source " + definition.getId() + " at " + pos + " but found " + machine);
        return (HeatSourceMachine) machine;
    }

    static HeatSourceMachine placeSource(GameTestHelper helper, BlockPos pos, HeatSourceProfile.Kind kind,
            int tier, boolean dense, Direction facing) {
        MachineDefinition definition = definitions(kind, dense)[tier - 1];
        return placeSource(helper, pos, definition, facing);
    }

    static String label(HeatSourceProfile profile) {
        return profile.kind() + " tier " + profile.tier() + (profile.dense() ? " dense" : " ordinary");
    }

    /** Asserts the real machine profile and the source parameter getters against literals. */
    static void assertProfile(GameTestHelper helper, HeatSourceMachine machine, Expected expected) {
        HeatSourceProfile profile = machine.getProfile();
        String label = label(profile);
        helper.assertTrue(profile.kind() == expected.kind(),
                label + " must report kind " + expected.kind() + " but reported " + profile.kind());
        helper.assertTrue(profile.tier() == expected.tier(),
                label + " must report tier " + expected.tier() + " but reported " + profile.tier());
        helper.assertTrue(profile.dense() == expected.dense(),
                label + " must report dense=" + expected.dense() + " but reported " + profile.dense());
        helper.assertTrue(expected.capacity() == profile.capacity(),
                label + " capacity must be " + expected.capacity() + " but was " + profile.capacity());
        helper.assertTrue(expected.maxTemperature() == profile.maxTemperature(),
                label + " max temperature must be " + expected.maxTemperature() + " K but was " +
                        profile.maxTemperature());
        helper.assertTrue(expected.outputLimit() == profile.outputLimit(),
                label + " output limit must be " + expected.outputLimit() + " HU/t but was " +
                        profile.outputLimit());
        helper.assertTrue(expected.heatPerFuelStep() == profile.heatPerFuelStep(),
                label + " heat per fuel step must be " + expected.heatPerFuelStep() + " but was " +
                        profile.heatPerFuelStep());
        helper.assertTrue(expected.temperaturePerFuelStep() == profile.temperaturePerFuelStep(),
                label + " temperature per fuel step must be " + expected.temperaturePerFuelStep() +
                        " K but was " + profile.temperaturePerFuelStep());
        helper.assertTrue(expected.baseHeatOutput() == profile.baseHeatOutput(),
                label + " base heat output must be " + expected.baseHeatOutput() + " but was " +
                        profile.baseHeatOutput());
        helper.assertTrue(expected.cooldownInterval() == profile.cooldownInterval(),
                label + " cooldown interval must be " + expected.cooldownInterval() + " but was " +
                        profile.cooldownInterval());
        helper.assertTrue(expected.cooldownRate() == profile.cooldownRate(),
                label + " cooldown rate must be " + expected.cooldownRate() + " K but was " +
                        profile.cooldownRate());
        var heat = machine.getHeatContainer();
        helper.assertTrue(expected.capacity() == heat.getHeatCapacity(),
                label + " heat container capacity must be " + expected.capacity() + " but was " +
                        heat.getHeatCapacity());
        helper.assertTrue(expected.maxTemperature() == heat.getMaxTemperature(),
                label + " heat container max temperature must be " + expected.maxTemperature() + " but was " +
                        heat.getMaxTemperature());
        helper.assertTrue(expected.outputLimit() == heat.getMaxOutputHeatFlow(),
                label + " heat container output limit must be " + expected.outputLimit() + " but was " +
                        heat.getMaxOutputHeatFlow());
        helper.assertTrue(heat.getMaxInputHeatFlow() == 0L,
                label + " must never accept heat but reports input flow " + heat.getMaxInputHeatFlow());
    }

    /**
     * Every face exposes a heat view; only the source-designated face may export, and the source
     * never receives heat from any side.
     */
    static void assertDirections(GameTestHelper helper, BlockPos pos, HeatSourceMachine machine) {
        HeatSourceProfile profile = machine.getProfile();
        String label = label(profile);
        Direction output = outputSide(machine);
        var blockEntity = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
        helper.assertTrue(blockEntity != null, label + " is missing its block entity at " + pos);
        for (Direction side : Direction.values()) {
            var view = blockEntity.getCapability(HeatCapability.HEAT, side).orElse(null);
            helper.assertTrue(view != null, label + " must expose a heat view on " + side);
            helper.assertTrue(machine.canOutputHeat(side) == (side == output),
                    label + " canOutputHeat(" + side + ") must be " + (side == output));
            helper.assertFalse(machine.canInputHeat(side), label + " must never accept heat on " + side);
            helper.assertTrue(view.receiveHeat(10, 400, false) == 0L,
                    label + " must reject received heat on " + side);
            if (side == output) {
                helper.assertTrue(view.getMaxOutputHeatFlow() == profile.outputLimit(),
                        label + " must allow " + profile.outputLimit() + " HU/t on " + side +
                                " but allowed " + view.getMaxOutputHeatFlow());
                long probe = Math.min(100L, profile.outputLimit());
                helper.assertTrue(view.extractHeat(probe, true) == probe,
                        label + " must simulate extracting " + probe + " HU on " + side);
            } else {
                helper.assertTrue(view.getMaxOutputHeatFlow() == 0L,
                        label + " must not export heat on " + side + " but allowed " +
                                view.getMaxOutputHeatFlow());
                helper.assertTrue(view.extractHeat(100, false) == 0L,
                        label + " must not actually export heat on " + side);
            }
        }
        helper.assertFalse(machine.canOutputHeat(null), label + " must reject a directionless output");
    }

    static void resetHeat(HeatSourceMachine machine) {
        var heat = machine.getHeatContainer();
        heat.changeHeat(-heat.getHeatStored());
        heat.setTemperature(ROOM_TEMPERATURE);
    }
}
