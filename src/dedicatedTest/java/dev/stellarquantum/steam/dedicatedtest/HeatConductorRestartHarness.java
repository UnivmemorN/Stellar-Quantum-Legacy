package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Isolated low-rate companion fixture for the existing dedicated thermal save/resume probe.
 *
 * <p>Exactly one ordinary copper conductor cell sits between a real LV heat output hatch and a
 * real LV heat input hatch in a separate forced chunk. The source is refilled with exactly 4 HU
 * only when it is observed empty, so the conductor network performs exactly one four-HU send per
 * observed world tick and never sees an accumulated source. The documented expectation is:</p>
 *
 * <pre>
 * after 125 sends  -> source debited 500 HU, sink 500 HU, carried fraction 5_000/10_000 HU
 * after 250 sends  -> source debited 1_000 HU, sink 999 HU, carried fraction 0
 * </pre>
 *
 * <p>The first JVM halts after the 125th send settles. The second JVM verifies the live hatches,
 * the source's persisted loss remainder and the sink inventory before the first world tick, then
 * continues the same sequence to 250 sends. The companion is ready for the existing fixture's
 * save only after 125 sends; the existing result marker is emitted only after both the original
 * thermal batch and this companion reach their successful end states.</p>
 */
final class HeatConductorRestartHarness {

    static final BlockPos SOURCE_POS = new BlockPos(40, 100, 0);
    static final BlockPos PIPE_POS = new BlockPos(41, 100, 0);
    static final BlockPos SINK_POS = new BlockPos(42, 100, 0);

    private static final ResourceLocation CONDUCTOR_ID =
            ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "copper_heat_conductor_single");

    private static final long HU_PER_SEND = 4L;
    private static final int SAVE_SENDS = 125;
    private static final int TOTAL_SENDS = 250;
    private static final int SAVE_REMAINDER = 5_000;
    private static final int SETTLE_TICKS = 3;

    private static final StringBuilder LOG = new StringBuilder();

    private static boolean initialized, ready, resolved;
    private static int sends, stable, ticksAfterCut;
    private static long sourceDebit, lastSource, observedSink;

    private HeatConductorRestartHarness() {}

    static boolean readyForSave() {
        return ready;
    }

    static boolean isResolved() {
        return resolved;
    }

    static String describe() {
        if (LOG.length() == 0) return "heat conductor companion: not started";
        return LOG.toString().stripTrailing();
    }

    // ------------------------------------------------------------------ first JVM (save)

    static void saveTick(ServerLevel level) {
        if (ready) return;
        try {
            if (!initialized) {
                setup(level);
                return;
            }
            HeatHatchMachine source = source(level);
            HeatHatchMachine sink = sink(level);
            long sourceNow = source.getHeatContainer().getHeatStored();
            long sinkNow = sink.getHeatContainer().getHeatStored();

            if (sourceNow == 0L && lastSource == HU_PER_SEND) {
                sends++;
                sourceDebit += HU_PER_SEND;
                require(sends <= SAVE_SENDS,
                        "The low-rate companion performed more than " + SAVE_SENDS + " sends before saving");
            }
            lastSource = sourceNow;

            if (sends < SAVE_SENDS) {
                if (sourceNow == 0L) {
                    source.getHeatContainer().changeHeat(HU_PER_SEND);
                    require(source.getHeatContainer().getHeatStored() == HU_PER_SEND,
                            "The low-rate companion source refill must store exactly 4 HU, found "
                                    + source.getHeatContainer().getHeatStored());
                    lastSource = HU_PER_SEND;
                }
                stable = 0;
                observedSink = sinkNow;
                return;
            }

            // The 125th send has been observed. Do not refill: hold the source empty and wait for
            // the sink receipt to settle before the existing fixture halts the world.
            if (sinkNow == observedSink) stable++;
            else stable = 0;
            observedSink = sinkNow;
            if (stable < SETTLE_TICKS) return;

            require(sends == SAVE_SENDS,
                    "The companion state before save must be exactly " + SAVE_SENDS + " sends, found " + sends);
            require(sourceDebit == 500L,
                    "The companion source must debit 500 HU after 125 sends, found " + sourceDebit);
            require(sinkNow == 500L,
                    "The companion sink must receive 500 HU after 125 sends, found " + sinkNow);
            require(source.getHeatContainer().getLossRemainder() == SAVE_REMAINDER,
                    "The companion source must carry the persisted 5_000/10_000 HU fraction at save, found "
                            + source.getHeatContainer().getLossRemainder());
            toggleEastWithCutter(level, false);
            writeState(source, sink);
            ready = true;
            LOG.append("Conductor companion ready at save: sends=").append(sends)
                    .append(" sourceDebit=").append(sourceDebit)
                    .append(" sink=").append(sinkNow)
                    .append(" lossRemainder=").append(source.getHeatContainer().getLossRemainder())
                    .append(" source=").append(describe(source))
                    .append(" sink=").append(describe(sink)).append('\n');
        } catch (Throwable failure) {
            throw new AssertionError("Heat conductor save companion failed: " + failure, failure);
        }
    }

    private static void setup(ServerLevel level) {
        level.setChunkForced(SOURCE_POS.getX() >> 4, SOURCE_POS.getZ() >> 4, true);
        level.getChunk(SOURCE_POS.getX() >> 4, SOURCE_POS.getZ() >> 4);

        placeHatch(level, SOURCE_POS, true, Direction.EAST);
        placeConductor(level);
        placeHatch(level, SINK_POS, false, Direction.WEST);

        HeatHatchMachine source = source(level);
        HeatHatchMachine sink = sink(level);
        source.getHeatContainer().setTemperature(673);
        source.getHeatContainer().changeHeat(HU_PER_SEND);
        sink.getHeatContainer().setTemperature(293);
        require(source.getHeatContainer().getHeatStored() == HU_PER_SEND,
                "The companion source must start with exactly 4 HU, found "
                        + source.getHeatContainer().getHeatStored());
        require(sink.getHeatContainer().getHeatStored() == 0L,
                "The companion sink must start empty, found " + sink.getHeatContainer().getHeatStored());

        sends = 0;
        sourceDebit = 0L;
        lastSource = HU_PER_SEND;
        observedSink = 0L;
        stable = 0;
        initialized = true;
        LOG.append("Conductor companion placed: source=").append(describe(source))
                .append(" pipe=").append(PIPE_POS)
                .append(" sink=").append(describe(sink)).append('\n');
    }

    // ------------------------------------------------------------------ second JVM (resume)

    static void resumeStart(ServerLevel level) {
        if (initialized) return;
        try {
            Properties state = loadState();
            require(Integer.parseInt(state.getProperty("sends", "-1")) == SAVE_SENDS,
                    "Saved conductor companion did not stop at 125 sends: " + state);
            require(Long.parseLong(state.getProperty("sourceDebit", "-1")) == 500L,
                    "Saved conductor companion source debit is not 500 HU: " + state);

            level.setChunkForced(SOURCE_POS.getX() >> 4, SOURCE_POS.getZ() >> 4, true);
            level.getChunk(SOURCE_POS.getX() >> 4, SOURCE_POS.getZ() >> 4);
            require(level.getBlockState(PIPE_POS).getBlock() == conductorBlock(),
                    "The saved conductor cell was not restored at " + PIPE_POS);
            HeatHatchMachine source = source(level);
            HeatHatchMachine sink = sink(level);

            require(source.getHeatContainer().getHeatStored() == 0L,
                    "The saved source must restore empty so no automatic send happens before observation, found "
                            + source.getHeatContainer().getHeatStored() + " HU");
            require(sink.getHeatContainer().getHeatStored() == 500L,
                    "The saved sink must restore its 500 HU, found "
                            + sink.getHeatContainer().getHeatStored() + " HU");
            require(source.getHeatContainer().getLossRemainder() == SAVE_REMAINDER,
                    "The saved loss remainder did not survive the real world restart, expected "
                            + SAVE_REMAINDER + " found " + source.getHeatContainer().getLossRemainder());
            require(source.getHeatContainer().getTemperature() == 673,
                    "The saved source temperature must restore 673 K, found "
                            + source.getHeatContainer().getTemperature() + " K");
            require(sink.getHeatContainer().getTemperature() == 673,
                    "The saved sink temperature must restore 673 K, found "
                            + sink.getHeatContainer().getTemperature() + " K");

            requireEastArm(level, false);
            source.getHeatContainer().changeHeat(HU_PER_SEND);
            sends = SAVE_SENDS;
            sourceDebit = 500L;
            lastSource = HU_PER_SEND;
            observedSink = 500L;
            stable = 0;
            initialized = true;
            LOG.append("Conductor companion restored before the first world tick: sends=").append(sends)
                    .append(" sourceDebit=").append(sourceDebit)
                    .append(" lossRemainder=").append(source.getHeatContainer().getLossRemainder())
                    .append(" source=").append(describe(source))
                    .append(" sink=").append(describe(sink)).append('\n');
        } catch (Throwable failure) {
            throw new AssertionError("Heat conductor resume companion failed: " + failure, failure);
        }
    }

    static void resumeEnd(ServerLevel level) {
        if (resolved) return;
        try {
            require(initialized, "The conductor companion was ticked before its resumed state was verified");
            HeatHatchMachine source = source(level);
            HeatHatchMachine sink = sink(level);
            long sourceNow = source.getHeatContainer().getHeatStored();
            long sinkNow = sink.getHeatContainer().getHeatStored();

            if (ticksAfterCut < SETTLE_TICKS) {
                requireEastArm(level, false);
                require(sourceNow == HU_PER_SEND && sinkNow == 500L &&
                                source.getHeatContainer().getLossRemainder() == SAVE_REMAINDER,
                        "The closed pipe transferred HU or charged pipe loss after restarting");
                if (++ticksAfterCut == SETTLE_TICKS) {
                    toggleEastWithCutter(level, true);
                    LOG.append("Reopened cut east face after three ticks holding 4 HU at the source\n");
                }
                return;
            }

            if (sourceNow == 0L && lastSource == HU_PER_SEND) {
                sends++;
                sourceDebit += HU_PER_SEND;
                require(sends <= TOTAL_SENDS,
                        "The conductor companion exceeded " + TOTAL_SENDS + " sends: " + sends);
            }
            lastSource = sourceNow;

            if (sends < TOTAL_SENDS) {
                if (sourceNow == 0L) {
                    source.getHeatContainer().changeHeat(HU_PER_SEND);
                    require(source.getHeatContainer().getHeatStored() == HU_PER_SEND,
                            "The resumed companion source refill must store exactly 4 HU, found "
                                    + source.getHeatContainer().getHeatStored());
                    lastSource = HU_PER_SEND;
                }
                stable = 0;
                observedSink = sinkNow;
                return;
            }

            if (sinkNow == observedSink) stable++;
            else stable = 0;
            observedSink = sinkNow;
            if (stable < SETTLE_TICKS) return;

            require(sends == TOTAL_SENDS,
                    "The resumed companion must finish at exactly " + TOTAL_SENDS + " sends, found " + sends);
            require(sourceDebit == 1_000L,
                    "The resumed companion source must debit exactly 1000 HU, found " + sourceDebit);
            require(sinkNow == 999L,
                    "The resumed companion sink must receive exactly 999 HU with 1 HU total loss, found "
                            + sinkNow);
            require(source.getHeatContainer().getLossRemainder() == 0,
                    "The final carried loss fraction must settle to zero, found "
                            + source.getHeatContainer().getLossRemainder());
            resolved = true;
            LOG.append("Conductor companion resolved: sends=").append(sends)
                    .append(" sourceDebit=").append(sourceDebit)
                    .append(" sink=").append(sinkNow)
                    .append(" lossRemainder=").append(source.getHeatContainer().getLossRemainder())
                    .append(" source=").append(describe(source))
                    .append(" sink=").append(describe(sink)).append('\n');
        } catch (Throwable failure) {
            throw new AssertionError("Heat conductor resume companion failed: " + failure, failure);
        }
    }

    // ------------------------------------------------------------------ blocks, state, probes

    private static Block conductorBlock() {
        Block block = BuiltInRegistries.BLOCK.getOptional(CONDUCTOR_ID).orElse(null);
        require(block != null, "Copper heat conductor block " + CONDUCTOR_ID + " is not registered");
        return block;
    }

    private static void toggleEastWithCutter(ServerLevel level, boolean expectedAfter) {
        requireEastArm(level, !expectedAfter);
        var player = FakePlayerFactory.getMinecraft(level);
        ItemStack previous = player.getMainHandItem();
        ItemStack cutter = ToolHelper.get(GTToolType.WIRE_CUTTER, GTMaterials.Steel);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(PIPE_POS).add(0.5, 0, 0),
                Direction.EAST, PIPE_POS, false);
        player.setPos(hit.getLocation());
        player.setItemInHand(InteractionHand.MAIN_HAND, cutter);
        try {
            require(player.gameMode.useItemOn(player, level, cutter, InteractionHand.MAIN_HAND, hit).consumesAction(),
                    "Wire cutter did not toggle the pipe's east connection");
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, previous);
        }
        requireEastArm(level, expectedAfter);
    }

    private static void requireEastArm(ServerLevel level, boolean east) {
        BlockState state = level.getBlockState(PIPE_POS);
        require(state.getValue(PipeBlock.EAST) == east && state.getValue(PipeBlock.WEST),
                "Expected the west pipe connection open and the east connection " + east + ", got " + state);
    }

    private static void placeHatch(ServerLevel level, BlockPos pos, boolean export, Direction facing) {
        var definition = export ? ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.LV]
                : ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV];
        BlockState state = definition.getBlock().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, facing);
        } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        level.setBlock(pos, state, 3);
        MetaMachine machine = MetaMachine.getMachine(level, pos);
        require(machine instanceof HeatHatchMachine,
                "Expected a real heat hatch at " + pos + " but found " + machine);
        HeatHatchMachine hatch = (HeatHatchMachine) machine;
        require(hatch.isExport == export, "Heat hatch at " + pos + " has the wrong export flag");
        require(hatch.getTier() == GTValues.LV, "Heat hatch at " + pos + " is not LV");
        require(hatch.getFrontFacing() == facing,
                "Heat hatch at " + pos + " fronts " + hatch.getFrontFacing() + " instead of " + facing);
    }

    private static void placeConductor(ServerLevel level) {
        level.setBlock(PIPE_POS, conductorBlock().defaultBlockState(), 3);
        require(level.getBlockState(PIPE_POS).getBlock() == conductorBlock(),
                "The conductor cell was not placed at " + PIPE_POS);
    }

    private static HeatHatchMachine source(ServerLevel level) {
        return hatch(level, SOURCE_POS);
    }

    private static HeatHatchMachine sink(ServerLevel level) {
        return hatch(level, SINK_POS);
    }

    private static HeatHatchMachine hatch(ServerLevel level, BlockPos pos) {
        MetaMachine machine = MetaMachine.getMachine(level, pos);
        require(machine instanceof HeatHatchMachine,
                "Expected a real heat hatch at " + pos + " but found " + machine);
        return (HeatHatchMachine) machine;
    }

    private static String describe(HeatHatchMachine hatch) {
        HeatContainer heat = hatch.getHeatContainer();
        return (hatch.isExport ? "export" : "import") + " " + heat.getHeatStored() + "/"
                + heat.getHeatCapacity() + "HU " + heat.getTemperature() + "K remainder="
                + heat.getLossRemainder();
    }

    private static void writeState(HeatHatchMachine source, HeatHatchMachine sink) {
        Properties state = new Properties();
        state.setProperty("sends", Integer.toString(sends));
        state.setProperty("sourceDebit", Long.toString(sourceDebit));
        state.setProperty("sourceHeat", Long.toString(source.getHeatContainer().getHeatStored()));
        state.setProperty("sourceTemp", Integer.toString(source.getHeatContainer().getTemperature()));
        state.setProperty("sourceRemainder", Integer.toString(source.getHeatContainer().getLossRemainder()));
        state.setProperty("sinkHeat", Long.toString(sink.getHeatContainer().getHeatStored()));
        state.setProperty("sinkTemp", Integer.toString(sink.getHeatContainer().getTemperature()));
        state.setProperty("sourcePos", SOURCE_POS.getX() + "," + SOURCE_POS.getY() + "," + SOURCE_POS.getZ());
        state.setProperty("pipePos", PIPE_POS.getX() + "," + PIPE_POS.getY() + "," + PIPE_POS.getZ());
        state.setProperty("sinkPos", SINK_POS.getX() + "," + SINK_POS.getY() + "," + SINK_POS.getZ());
        try {
            java.io.StringWriter writer = new java.io.StringWriter();
            state.store(writer, "Copper heat conductor low-rate companion");
            Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new AssertionError("Could not write the conductor companion state", failure);
        }
    }

    private static Properties loadState() {
        Properties state = new Properties();
        try {
            state.load(new java.io.StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new AssertionError("Could not read the conductor companion state", failure);
        }
        return state;
    }

    private static Path statePath() {
        return Path.of(System.getProperty("sq.test.state") + ".conductor").toAbsolutePath();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
