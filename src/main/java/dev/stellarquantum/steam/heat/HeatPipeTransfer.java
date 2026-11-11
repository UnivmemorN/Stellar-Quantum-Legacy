package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.utils.GTUtil;

import dev.stellarquantum.steam.CopperHeatPipeBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;

/**
 * Server-side delivery through one source face's copper pipe network.
 *
 * <p>Each iteration performs one fresh loss-ordered search against the live ledger, so the
 * nearest willing endpoint wins and saturated segments are never used. After a real send the
 * search is repeated with the updated source quota and carry, which serves other branches and
 * finds an alternate live route when the previous bottleneck is saturated. Faces that rejected
 * this invocation are skipped, and an empty source or ingress exits immediately.</p>
 *
 * <p>The receiver is simulated once during endpoint selection, and that predicted acceptance is
 * carried on the endpoint, so the transfer never simulates the same receiver twice. If the
 * receiver accepts less at execution time, the gross amount is recomputed from the net that was
 * really delivered and the rest, including the source output quota, is refunded. Endpoints that
 * simulate zero are remembered in this invocation's failed set, keeping their Dijkstra rerun
 * out of every continuation while other faces and other servers' sinks are still considered. A
 * one-HU zero-net packet may settle a carried fee when a genuinely willing receiver exists; it
 * is not treated as delivered heat and never damages pipes.</p>
 *
 * <p>Only a real delivery from a source hotter than 1_000 K destroys its route segments, each
 * segment at most once per tick, using the legacy strength-2 blast. Destroyed segments are
 * re-checked before exploding and a vanished block is skipped.</p>
 */
public final class HeatPipeTransfer {

    /** Legacy 1.9 route overheat threshold: a source hotter than this destroys its pipe route. */
    public static final int OVERHEAT_TEMPERATURE = 1_000;

    /** Legacy 1.9 route overheat explosion strength. */
    public static final float PIPE_EXPLOSION_POWER = 2.0F;

    private HeatPipeTransfer() {}

    /**
     * Sends whatever the source can afford through the pipe network touching one output face.
     *
     * @param sourceTemperature original source temperature in kelvin, passed to every receiver
     * @param usedPipes         optional collector for route segments that really carried heat
     */
    public static void transferFace(Level level, MetaMachine sourceMachine, HeatContainer source,
                                    BlockPos startPipe, int sourceTemperature, Set<BlockPos> usedPipes) {
        if (!(level instanceof ServerLevel server) || source == null || sourceMachine == null || startPipe == null) return;
        Direction inlet = GTUtil.getFacingToNeighbor(startPipe, sourceMachine.getPos());
        if (inlet == null || HeatPipeConnections.get(server).isClosed(startPipe, inlet)) return;
        if (HeatPipeNetwork.segmentNominalFlow(level, startPipe) <= 0) return;

        Set<HeatPipeNetwork.Face> failed = new HashSet<>();
        while (true) {
            long sourceQuota = source.extractHeat(Long.MAX_VALUE, true);
            if (sourceQuota <= 0L) return;
            if (!HeatPipeNetwork.isFlowable(level, startPipe)) return;

            HeatPipeNetwork.Endpoint endpoint = HeatPipeNetwork.findEndpoint(level, startPipe,
                    sourceMachine, source, sourceTemperature, failed);
            if (endpoint == null) return;

            HeatPipeNetwork.HeatPipePath path = endpoint.path();
            long pathCapacity = pathRemaining(level, path);
            long accepted = endpoint.predictedAccepted();
            HeatPipeNetwork.Face face = new HeatPipeNetwork.Face(endpoint.pos(), endpoint.face());
            if (pathCapacity <= 0L || accepted <= 0L) {
                failed.add(face);
                continue;
            }

            int carry = source.getLossRemainder();
            int rate = path.rateBasisPoints();
            long gross = HeatPipeLoss.maxGrossForNet(Math.min(pathCapacity, sourceQuota), accepted,
                    rate, carry);
            if (gross <= 0L) {
                failed.add(face);
                continue;
            }

            // No net would fit, but the accumulated fraction already eats one gross HU and a
            // willing receiver exists. Settle exactly one HU, once per face, to break the
            // low-flow deadlock without turning this endpoint into an unlimited loss sink.
            boolean lossOnly = HeatPipeLoss.netFor(gross, rate, carry) <= 0L;
            if (lossOnly) {
                gross = 1L;
            }

            if (!commitRoute(level, source, endpoint, path, gross, sourceTemperature, usedPipes)) {
                failed.add(face);
                continue;
            }
            if (lossOnly) {
                failed.add(face);
            }
        }
    }

    /**
     * Legacy overheat of the used route: remove and blast every segment that really carried
     * heat. A no-op for a source at or below 1_000 K or when nothing was delivered.
     */
    public static void damageOverheatedRoute(Level level, int sourceTemperature, Set<BlockPos> usedPipes) {
        if (level == null || sourceTemperature <= OVERHEAT_TEMPERATURE ||
                usedPipes == null || usedPipes.isEmpty()) {
            return;
        }
        for (BlockPos pipePos : usedPipes) {
            if (pipePos == null || !level.isLoaded(pipePos)) continue;
            BlockState state = level.getBlockState(pipePos);
            if (!(state.getBlock() instanceof CopperHeatPipeBlock)) continue;
            // Remove first, like the legacy handler: a segment already destroyed by an earlier
            // blast of this tick is simply skipped, never exploded twice.
            if (!level.removeBlock(pipePos, false)) continue;
            level.explode(null, pipePos.getX() + 0.5D, pipePos.getY() + 0.5D, pipePos.getZ() + 0.5D,
                    PIPE_EXPLOSION_POWER, Level.ExplosionInteraction.BLOCK);
        }
    }

    private static boolean commitRoute(Level level, HeatContainer source, HeatPipeNetwork.Endpoint endpoint,
                                       HeatPipeNetwork.HeatPipePath path, long gross, int sourceTemperature,
                                       Set<BlockPos> usedPipes) {
        int carry = source.getLossRemainder();
        int rate = path.rateBasisPoints();
        if (!HeatPipeLoss.isUsableRate(rate) || gross <= 0L) return false;

        long taken = source.extractHeat(gross, false);
        if (taken <= 0L) return false;

        long net = HeatPipeLoss.netFor(taken, rate, carry);
        long given = 0L;
        long committedGross;
        if (net > 0L) {
            given = endpoint.node().receiveHeat(net, sourceTemperature, false);
            if (given > net) given = net;
            if (given <= 0L) {
                // No real receipt after all: put every HU and the output quota back.
                source.restoreExtractedHeat(taken);
                return false;
            }

            // The receiver may have accepted less than simulated. Recompute the gross amount
            // from the net that was really delivered; the monotone net grows by at most one per
            // gross HU, so the exact fee split for that smaller gross is recoverable.
            committedGross = HeatPipeLoss.maxGrossForNet(taken, given, rate, carry);
            if (committedGross <= 0L || HeatPipeLoss.netFor(committedGross, rate, carry) != given) {
                // Unreachable with the exact loss arithmetic. Consume the whole extraction
                // instead of duplicating the real receipt; no HU is created.
                committedGross = taken;
            }
        } else {
            // Zero-net settlement: the caller only reaches this after simulating a willing
            // receiver, and gross is exactly one HU.
            committedGross = Math.min(taken, gross);
        }

        if (committedGross < taken) {
            source.restoreExtractedHeat(taken - committedGross);
        }

        // Only now, after a real commitment, persist the fraction and book the segments.
        source.setLossRemainder(HeatPipeLoss.carryAfter(committedGross, rate, carry));
        HeatPipeLedger.commit(level, path.pipes(), committedGross);
        if (given > 0L && usedPipes != null && sourceTemperature > OVERHEAT_TEMPERATURE) {
            for (BlockPos pipePos : path.pipes()) {
                usedPipes.add(pipePos);
            }
        }
        return true;
    }

    private static long pathRemaining(Level level, HeatPipeNetwork.HeatPipePath path) {
        long remaining = Long.MAX_VALUE;
        for (BlockPos pipePos : path.pipes()) {
            int nominal = HeatPipeNetwork.segmentNominalFlow(level, pipePos);
            if (nominal <= 0) return 0L;
            long left = HeatPipeLedger.remaining(level, pipePos, nominal);
            if (left <= 0L) return 0L;
            remaining = Math.min(remaining, left);
        }
        return remaining == Long.MAX_VALUE ? 0L : remaining;
    }
}
