package dev.stellarquantum.steam.heat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * A pool of {@link HeatContainer}s used by a heat multiblock controller.
 *
 * <p>The pool does not own the containers: a controller aggregates the containers of its input
 * heat hatches on structure formation and replaces the bank with {@link #empty()} when the
 * structure becomes invalid. Every operation is arithmetic over the current container list, so
 * a detached / empty bank has no heat, no capacity and room temperature and never supplies HU.</p>
 *
 * <p>Pooling uses {@link HeatContainer#changeHeat(long)}, i.e. internal consumption, because an
 * input hatch has an external output limit of 0 by design and still must feed the recipe. Drain
 * verifies the total first and then takes the exact requested amount across stores, so rounding
 * can never lose or create HU.</p>
 */
public final class HeatBank {

    private final List<HeatContainer> containers;

    /**
     * @param containers containers to pool; {@code null} entries are ignored and the list is
     *                   copied so later list changes cannot silently detach the bank. A
     *                   container that appears more than once (identity, not equals) is only
     *                   pooled once: double counting would report more HU than really exists
     *                   and break the atomic drain guarantee.
     */
    public HeatBank(List<HeatContainer> containers) {
        if (containers == null || containers.isEmpty()) {
            this.containers = Collections.emptyList();
        } else {
            List<HeatContainer> copy = new ArrayList<>(containers.size());
            Set<HeatContainer> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (HeatContainer container : containers) {
                if (container != null && seen.add(container)) copy.add(container);
            }
            this.containers = List.copyOf(copy);
        }
    }

    /** An empty detached bank: room temperature, no stored HU, nothing can be drained. */
    public static HeatBank empty() {
        return new HeatBank(Collections.emptyList());
    }

    /** Immutable view of the pooled containers. */
    public List<HeatContainer> getContainers() {
        return containers;
    }

    public boolean isEmpty() {
        return containers.isEmpty();
    }

    public long getHeatStored() {
        long total = 0L;
        for (HeatContainer container : containers) {
            total = HeatMath.saturatedAdd(total, container.getHeatStored());
        }
        return total;
    }

    public long getHeatCapacity() {
        long total = 0L;
        for (HeatContainer container : containers) {
            total = HeatMath.saturatedAdd(total, container.getHeatCapacity());
        }
        return total;
    }

    /**
     * Maximum temperature across the pooled containers, or room temperature for an empty bank.
     * This mirrors the legacy {@code stream().mapToInt(getTemperature).max().orElse(293)}
     * behaviour: with at least one container the real maximum is returned (even below 293 K).
     */
    public int getTemperature() {
        if (containers.isEmpty()) return HeatMath.ROOM_TEMPERATURE;
        int max = containers.get(0).getTemperature();
        for (int i = 1; i < containers.size(); i++) {
            max = Math.max(max, containers.get(i).getTemperature());
        }
        return max;
    }

    /**
     * Consumes exactly {@code amount} HU from the pool.
     *
     * @return true when the pool held enough HU (and, when not simulating, the deduction happened)
     */
    public boolean drain(long amount, boolean simulate) {
        if (amount <= 0L) return true;
        if (getHeatStored() < amount) return false;
        if (simulate) return true;

        long remaining = amount;
        for (HeatContainer container : containers) {
            if (remaining <= 0L) break;
            long stored = container.getHeatStored();
            if (stored <= 0L) continue;
            long take = Math.min(stored, remaining);
            long removed = -container.changeHeat(-take);
            if (removed > 0L) remaining -= removed;
        }
        return remaining <= 0L;
    }

    /**
     * Internal signed HU change spread over the pool.
     *
     * @return the signed amount actually applied; positive amounts stop at total capacity,
     *         negative amounts stop at total stored HU
     */
    public long changeHeat(long signedDelta) {
        if (signedDelta == 0L || containers.isEmpty()) return 0L;

        if (signedDelta > 0L) {
            long remaining = signedDelta;
            for (HeatContainer container : containers) {
                if (remaining <= 0L) break;
                long added = container.changeHeat(remaining);
                if (added > 0L) remaining -= added;
            }
            return signedDelta - remaining;
        }

        long requested = signedDelta == Long.MIN_VALUE ? Long.MAX_VALUE : -signedDelta;
        long removed = 0L;
        for (HeatContainer container : containers) {
            if (removed >= requested) break;
            long stored = container.getHeatStored();
            if (stored <= 0L) continue;
            long take = Math.min(stored, requested - removed);
            long changed = -container.changeHeat(-take);
            if (changed > 0L) removed += changed;
        }
        return -removed;
    }

    @Override
    public String toString() {
        return "HeatBank{containers=" + containers.size() + ", stored=" + getHeatStored() + ", capacity=" +
                getHeatCapacity() + ", temperature=" + getTemperature() + '}';
    }
}
