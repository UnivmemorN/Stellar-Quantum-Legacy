package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.CircuitReplacementTrial;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID)
public final class GameTestServerClock {
    /** Ordinary runs keep the real 20 TPS tick interval of a production server. */
    private static final long NORMAL_TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    /**
     * The optional isolated circuit-trial campaign only needs a minimal wall interval per real
     * server tick. GTM's formation scans are asynchronous and driven by wall-clock time, so the
     * tick loop must still yield a little wall time each tick instead of free-running.
     */
    private static final long TRIAL_TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(2);
    private static long tickStart;

    private GameTestServerClock() {}

    @SubscribeEvent
    public static void paceGameTests(TickEvent.ServerTickEvent event) {
        // GameTestServer skips the normal tick wait, but GTM schedules structure scans in wall-clock time.
        // This only changes the wall delay *between* two ticks: every server, world and block-entity
        // tick still runs in full and unchanged, so no game logic depends on this pacing.
        if (!(event.getServer() instanceof GameTestServer)) return;
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
        } else {
            // The trial switch is set only by the isolated campaign launch; ordinary runs stay at 20 TPS.
            long budgetNanos = CircuitReplacementTrial.enabled() ? TRIAL_TICK_NANOS : NORMAL_TICK_NANOS;
            try {
                TimeUnit.NANOSECONDS.sleep(budgetNanos - (System.nanoTime() - tickStart));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
