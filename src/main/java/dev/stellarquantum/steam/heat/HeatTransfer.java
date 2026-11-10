package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.MetaMachine;

import dev.stellarquantum.steam.CopperHeatPipeBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.util.LazyOptional;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Server-side neighbour transfer for heat hosts.
 *
 * <p>A machine owning an {@link IHeatHost} calls {@link #tick(IHeatHost)} once per subscribed
 * server tick (and must unsubscribe in {@code onUnload}). The sender's own side rules and
 * per-tick output quota are honoured; the receiver must also expose the {@code HEAT} capability
 * on the face that touches the sender, and its own side rules are enforced by the capability
 * view.</p>
 *
 * <p>Each output face takes one of two paths:</p>
 * <ul>
 *   <li>a directly adjacent heat node keeps the original data flow: simulate the receiver,
 *       simulate the sender quota, extract, then insert exactly the accepted amount and return
 *       any remainder to the sender;</li>
 *   <li>a copper heat pipe (which has no block entity) routes through the pipe network, see
 *       {@link HeatPipeTransfer}. The pipe branch is checked before the direct neighbour block
 *       entity lookup, so direct neighbours are byte-for-byte unaffected.</li>
 * </ul>
 *
 * <p>Simulations never charge quota, change temperature or dirty the machines, and the net HU
 * moved is conserved exactly. Unloaded neighbour chunks are skipped without ever being loaded.
 * A route overheat is applied only after a real delivery.</p>
 */
public final class HeatTransfer {

    private static final Direction[] SIDES = Direction.values();

    private HeatTransfer() {}

    /** Transfers heat to loaded neighbours and pipe networks. No-op on the client / invalid hosts. */
    public static void tick(IHeatHost host) {
        if (!(host instanceof MetaMachine machine)) return;
        Level level = machine.getLevel();
        if (level == null || level.isClientSide) return;
        if (machine.isInValid()) return;

        HeatContainer container = host.getHeatContainer();
        if (container == null) return;
        if (container.getMaxOutputHeatFlow() <= 0L || container.getHeatStored() <= 0L) return;

        BlockPos origin = machine.getPos();
        int sourceTemperature = container.getTemperature();
        Set<BlockPos> usedRouteSegments = null;

        for (Direction side : SIDES) {
            if (!host.canOutputHeat(side)) continue;

            // Simulated remaining output allowance for this game tick; never mutates quota.
            long offered = container.extractHeat(Long.MAX_VALUE, true);
            if (offered <= 0L) break;

            BlockPos targetPos = origin.relative(side);
            if (!level.isLoaded(targetPos)) continue;

            // Pipes have no block entity, so the pipe branch must run before getBlockEntity.
            if (level.getBlockState(targetPos).getBlock() instanceof CopperHeatPipeBlock) {
                // The damage set only exists for a route that can actually overheat.
                if (sourceTemperature > HeatPipeTransfer.OVERHEAT_TEMPERATURE &&
                        usedRouteSegments == null) {
                    usedRouteSegments = new LinkedHashSet<>();
                }
                HeatPipeTransfer.transferFace(level, machine, container, targetPos, sourceTemperature,
                        usedRouteSegments);
                continue;
            }

            BlockEntity neighbor = level.getBlockEntity(targetPos);
            if (neighbor == null) continue;

            LazyOptional<IHeatNode> receiverOptional = HeatCapability.getHeatNode(neighbor, side.getOpposite());
            if (!receiverOptional.isPresent()) continue;
            IHeatNode receiver = receiverOptional.orElse(null);
            if (receiver == null || receiver == container) continue;

            long accepted = receiver.receiveHeat(offered, sourceTemperature, true);
            if (accepted <= 0L) continue;

            long taken = container.extractHeat(accepted, false);
            if (taken <= 0L) continue;

            long given = receiver.receiveHeat(taken, sourceTemperature, false);
            if (given < taken) {
                // Receiver state changed between simulation and execution: return the HU that
                // was extracted but not accepted, so no heat is ever created or voided.
                container.restoreExtractedHeat(taken - given, false);
            }
        }

        // Legacy route overheat: only segments that actually carried heat this tick are damaged,
        // and only after the delivery succeeded. Simulations and rejected endpoints never reach
        // this branch because it requires a non-empty used-segment set.
        if (usedRouteSegments != null && !usedRouteSegments.isEmpty()) {
            HeatPipeTransfer.damageOverheatedRoute(level, sourceTemperature, usedRouteSegments);
        }
    }
}
