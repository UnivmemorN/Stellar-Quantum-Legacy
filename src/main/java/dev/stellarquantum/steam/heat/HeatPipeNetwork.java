package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

import dev.stellarquantum.steam.CopperHeatPipeBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.LazyOptional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Loss-ordered routing over one connected copper pipe network.
 *
 * <p>The search starts at the pipe touching the source's output face and prices a route as the
 * sum of the {@link CopperHeatPipeBlock#lossBasisPoints()} of every visited pipe block. A pipe
 * that would push the route to 100 % or more is inert and is never expanded. Only pipes already
 * reachable from that first pipe are inspected, so an unrelated network elsewhere in the loaded
 * chunks can never make a send expensive.</p>
 *
 * <p>Endpoints are any receive-capable {@link IHeatNode} exposed by the {@link HeatCapability}
 * capability on a pipe's touching face. The sending machine's own block entity and container
 * are excluded. Endpoints are not traversed; the search walks pipe blocks only. Saturated pipe
 * segments and faces already skipped by the caller are not part of the search, so no arbitrary
 * size or endpoint cap is needed: the loaded connected graph, the positive segment costs and the
 * {@code rate < 10_000} bound already terminate it.</p>
 *
 * <p>Only the cheapest reachable endpoint is returned, with its path built on demand from the
 * parent chain. A candidate is simulated with a maximal offer before it is returned; the exact
 * predicted acceptance travels back with the endpoint so the caller does not simulate twice.
 * A candidate that accepts nothing is remembered in the caller's skipped set for the rest of
 * that transfer invocation and the search simply continues, so a different face or another
 * server's sink is still found without re-running Dijkstra for the rejected face. The graph is
 * rebuilt from the loaded world on every query; no topology cache is kept, so broken, rejoined
 * or reloaded pipes are always observed and no chunk is force loaded.</p>
 */
public final class HeatPipeNetwork {

    private static final Direction[] SIDES = Direction.values();

    private HeatPipeNetwork() {}

    /** One receive face. A transfer invocation skips the faces that already rejected it. */
    record Face(BlockPos pos, Direction side) {}

    /**
     * Finds the cheapest usable endpoint reachable from {@code startPipe}.
     *
     * <p>A candidate whose exact simulated receipt is zero is not returned: its face is added
     * to {@code skipped} so this invocation will neither retry nor re-simulate it, and the
     * search keeps walking the same loaded graph for a different face or another server's
     * sink. The predicted accepted amount is carried on the returned {@link Endpoint}.</p>
     *
     * @param level             loaded server level
     * @param startPipe         pipe touching the source's output face; must be a pipe
     * @param sourceMachine     machine that pushes heat; never returned as an endpoint
     * @param sourceNode        its container; never returned as an endpoint
     * @param sourceTemperature temperature of the sender in kelvin, used for the prediction
     * @param skipped           endpoint faces that must not be offered again by this invocation
     */
    static Endpoint findEndpoint(Level level, BlockPos startPipe, MetaMachine sourceMachine,
                                 IHeatNode sourceNode, int sourceTemperature, Set<Face> skipped) {
        if (!(level instanceof ServerLevel server) || startPipe == null) return null;
        HeatPipeConnections edits = HeatPipeConnections.get(server);
        int startLoss = segmentLoss(level, startPipe);
        if (!HeatPipeLoss.isUsableRate(startLoss) || !isFlowable(level, startPipe)) return null;

        Map<BlockPos, Step> best = new HashMap<>();
        PriorityQueue<Step> open = new PriorityQueue<>(Step.ORDER);
        BlockPos start = startPipe.immutable();
        Step first = new Step(start, startLoss, 0L, null);
        best.put(start, first);
        open.add(first);
        long sequence = 1L;

        while (!open.isEmpty()) {
            Step step = open.poll();
            if (best.get(step.pos) != step) continue;

            for (Direction direction : SIDES) {
                if (edits.isClosed(step.pos, direction)) continue;
                BlockPos neighbor = step.pos.relative(direction);
                if (!level.isLoaded(neighbor)) continue;
                BlockState state = level.getBlockState(neighbor);

                if (state.getBlock() instanceof CopperHeatPipeBlock pipe) {
                    if (edits.isClosed(neighbor, direction.getOpposite())) continue;
                    int loss = Math.max(0, pipe.lossBasisPoints());
                    if (!HeatPipeLoss.isUsableRate(loss)) continue;
                    int next = step.rate + loss;
                    if (!HeatPipeLoss.isUsableRate(next)) continue;
                    if (!isFlowable(level, neighbor)) continue;
                    Step previous = best.get(neighbor);
                    if (previous == null || next < previous.rate) {
                        Step linked = new Step(neighbor.immutable(), next, sequence++, step);
                        best.put(linked.pos, linked);
                        open.add(linked);
                    }
                    continue;
                }

                Direction face = direction.getOpposite();
                if (skipped != null && skipped.contains(new Face(neighbor, face))) continue;
                IHeatNode node = endpointAt(level, neighbor, face, sourceMachine, sourceNode);
                if (node == null) continue;
                // getMaxInputHeatFlow() can be positive while the exact side-specific quota is
                // already zero, or the capability side can reject the simulation outright, so
                // the prediction is the only trustworthy gate. It is read-only: simulating
                // never changes stored HU, quotas, dirty state or temperature.
                long accepted = node.receiveHeat(Long.MAX_VALUE, sourceTemperature, true);
                if (accepted <= 0L) {
                    if (skipped != null) skipped.add(new Face(neighbor, face));
                    continue;
                }
                return new Endpoint(neighbor, face, node, pathFrom(step), accepted);
            }
        }
        return null;
    }

    /** Loss contribution of one pipe block, or {@code -1} when the position is not a pipe. */
    public static int segmentLoss(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return -1;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CopperHeatPipeBlock pipe)) return -1;
        return Math.max(0, pipe.lossBasisPoints());
    }

    /** Nominal gross throughput of one pipe block, or 0 when the position is not a pipe. */
    public static int segmentNominalFlow(Level level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return 0;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof CopperHeatPipeBlock pipe)) return 0;
        return Math.max(0, pipe.nominalFlow());
    }

    /** Whether this pipe is a pipe with throughput budget left in the current server tick. */
    static boolean isFlowable(Level level, BlockPos pipe) {
        int nominal = segmentNominalFlow(level, pipe);
        return nominal > 0 && HeatPipeLedger.remaining(level, pipe, nominal) > 0L;
    }

    private static IHeatNode endpointAt(Level level, BlockPos pos, Direction face,
                                        MetaMachine sourceMachine, IHeatNode sourceNode) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null || blockEntity.isRemoved()) return null;
        if (sourceMachine != null && blockEntity instanceof IMachineBlockEntity holder &&
                holder.getMetaMachine() == sourceMachine) {
            return null;
        }
        LazyOptional<IHeatNode> optional = HeatCapability.getHeatNode(blockEntity, face);
        if (!optional.isPresent()) return null;
        IHeatNode node = optional.orElse(null);
        if (node == null || node == sourceNode) return null;
        if (node.getMaxInputHeatFlow() <= 0L) return null;
        if (node.getHeatCapacity() <= node.getHeatStored()) return null;
        return node;
    }

    private static HeatPipePath pathFrom(Step end) {
        int length = 0;
        for (Step step = end; step != null; step = step.parent) length++;
        BlockPos[] pipes = new BlockPos[length];
        for (Step step = end; step != null; step = step.parent) pipes[--length] = step.pos;
        return new HeatPipePath(pipes, end.rate);
    }

    /** One immutable pipe route: the visited segments in source-to-endpoint order and its rate. */
    public record HeatPipePath(BlockPos[] pipes, int rateBasisPoints) {}

    /**
     * One receive-capable endpoint together with the cheapest route that reaches it and the
     * exact amount a maximal offer was predicted to be accepted by it.
     */
    public record Endpoint(BlockPos pos, Direction face, IHeatNode node, HeatPipePath path,
                           long predictedAccepted) {}

    private static final class Step {

        private static final Comparator<Step> ORDER = Comparator
                .comparingInt((Step step) -> step.rate)
                .thenComparingLong(step -> step.sequence);

        private final BlockPos pos;
        private final int rate;
        private final long sequence;
        private final Step parent;

        private Step(BlockPos pos, int rate, long sequence, Step parent) {
            this.pos = pos;
            this.rate = rate;
            this.sequence = sequence;
            this.parent = parent;
        }
    }
}
