package dev.stellarquantum.steam.heat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Per-world, per-tick throughput ledger for heat pipe segments.
 *
 * <p>Every pipe block advertises a nominal gross throughput (100 / 200 / 400 / 800 / 1_600 HU
 * per server tick). That budget is a property of the segment, not of one source or direction:
 * all sources writing into the same pipe during the same server tick share it. The ledger
 * therefore keys the accounted gross amount by {@code (world, block position)} and resets the
 * whole map when the world's game time advances.</p>
 *
 * <p>The ledger is runtime-only. Worlds are held through weak keys and the per-world state
 * stores no back-reference, so an unloaded world is collectable and no world object is ever
 * leaked by this cache. Pipe positions are immortal block coordinates; nothing is force loaded
 * or retained beyond the current tick.</p>
 */
public final class HeatPipeLedger {

    private static final Map<Level, State> STATES = new WeakHashMap<>();

    private HeatPipeLedger() {}

    /** Remaining gross HU this pipe may still carry in the current server tick. */
    public static long remaining(Level level, BlockPos pipe, int nominalFlow) {
        if (level == null || pipe == null) return 0L;
        int capacity = Math.max(0, nominalFlow);
        if (capacity <= 0) return 0L;
        long used = stateFor(level).used.getOrDefault(pipe, 0L);
        return Math.max(0L, capacity - Math.min(used, capacity));
    }

    /**
     * Books {@code gross} HU against every segment of a committed route.
     *
     * <p>Only called after a real transfer committed; a simulation or a rejected endpoint must
     * never consume pipe throughput.</p>
     */
    public static void commit(Level level, BlockPos[] pipes, long gross) {
        if (level == null || pipes == null || pipes.length == 0 || gross <= 0L) return;
        State state = stateFor(level);
        for (BlockPos pipe : pipes) {
            if (pipe == null) continue;
            state.used.merge(pipe.immutable(), gross, HeatMath::saturatedAdd);
        }
    }

    private static State stateFor(Level level) {
        long epoch = level.getGameTime();
        State state = STATES.get(level);
        if (state == null || state.epoch != epoch) {
            state = new State(epoch);
            STATES.put(level, state);
        }
        return state;
    }

    private static final class State {

        private final long epoch;
        private final Map<BlockPos, Long> used = new HashMap<>();

        private State(long epoch) {
            this.epoch = epoch;
        }
    }
}
