package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.MetaMachine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.util.LazyOptional;

/**
 * Server-side neighbour transfer for heat hosts.
 *
 * <p>A machine owning an {@link IHeatHost} calls {@link #tick(IHeatHost)} once per subscribed
 * server tick (and must unsubscribe in {@code onUnload}). The sender's own side rules and
 * per-tick output quota are honoured; the receiver must also expose the {@code HEAT} capability
 * on the face that touches the sender, and its own side rules are enforced by the capability
 * view.</p>
 *
 * <p>Concrete data flow per face:</p>
 * <ol>
 *   <li>simulate the receiver to learn what it would accept,</li>
 *   <li>simulate the sender to learn what the output quota still allows,</li>
 *   <li>extract the accepted amount from the sender,</li>
 *   <li>insert that exact amount into the receiver; if the receiver accepts less than was
 *       extracted, the remainder is returned to the sender as an internal change.</li>
 * </ol>
 *
 * <p>Simulations never charge quota, change temperature or dirty the machines. The net HU
 * moved is conserved exactly and only the receiver's actual acceptance leaves the sender.
 * Unloaded neighbour chunks are skipped without ever being loaded.</p>
 */
public final class HeatTransfer {

    private static final Direction[] SIDES = Direction.values();

    private HeatTransfer() {}

    /** Transfers heat to loaded neighbours. No-op on the client and for invalid hosts. */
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

        for (Direction side : SIDES) {
            if (!host.canOutputHeat(side)) continue;

            // Simulated remaining output allowance for this game tick; never mutates quota.
            long offered = container.extractHeat(Long.MAX_VALUE, true);
            if (offered <= 0L) break;

            BlockPos targetPos = origin.relative(side);
            if (!level.isLoaded(targetPos)) continue;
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
                container.changeHeat(taken - given);
            }
        }
    }
}
