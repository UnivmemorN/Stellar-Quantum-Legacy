package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID)
public final class GameTestServerClock {
    /** Ordinary runs keep the real 20 TPS tick interval of a production server. */
    private static final long NORMAL_TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    /**
     * The isolated trial/campaign profiles only need a minimal wall interval per real server tick.
     * GTM's formation scans are asynchronous and driven by wall-clock time, so the tick loop must
     * still yield a little wall time each tick instead of free-running. The ordinary default profile
     * keeps the production 20 TPS interval even though the circuit replacement and pressure line are
     * active everywhere.
     */
    private static final long TRIAL_TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(2);
    /**
     * Forge's standard GameTest profile property. The build's isolated profiles enable only lab
     * template namespaces, while the ordinary default profile enables the addon's own namespace.
     */
    private static final String NAMESPACES_PROPERTY = "forge.enabledGameTestNamespaces";
    /** Template namespaces owned by the isolated circuit, pressure and phenolic profiles. */
    private static final Set<String> ISOLATED_NAMESPACES = Set.of(
            "stellar_quantum_circuit_lab",
            "stellar_quantum_pressure_lab",
            "stellar_quantum_phenolic_lab");
    /**
     * {@code true} only when this launch enabled one of the isolated lab namespaces. The default
     * profile enables the addon's own namespace, so it keeps the production 20 TPS interval.
     */
    private static final boolean ISOLATED_LAUNCH = readIsolatedLaunch();
    private static long tickStart;
    /** The GameTestServer that asked to skip the artificial pause, if still its exact tick. */
    private static MinecraftServer fastServer;
    private static long fastTick = -1;

    private GameTestServerClock() {}

    /**
     * Derives the profile from Forge's standard {@code forge.enabledGameTestNamespaces} property.
     * Only an actual lab namespace token selects the fast trial pacing; the addon's own namespace,
     * an empty list or any unknown namespace keeps the production 20 TPS interval.
     */
    private static boolean readIsolatedLaunch() {
        String enabled = System.getProperty(NAMESPACES_PROPERTY, "");
        for (String namespace : enabled.split(",")) {
            if (ISOLATED_NAMESPACES.contains(namespace.trim())) return true;
        }
        return false;
    }

    /**
     * Lets the end of this exact server tick skip the artificial wall-clock pause. Only an isolated
     * trial/campaign profile may ask, only for a real GameTestServer tick, and the request dies
     * with it.
     */
    static void allowFastCurrentTick(MinecraftServer server) {
        if (!ISOLATED_LAUNCH || !(server instanceof GameTestServer)) return;
        fastServer = server;
        fastTick = server.getTickCount();
    }

    @SubscribeEvent
    public static void paceGameTests(TickEvent.ServerTickEvent event) {
        // GameTestServer skips the normal tick wait, but GTM schedules structure scans in wall-clock time.
        // This only changes the wall delay *between* two ticks: every server, world and block-entity
        // tick still runs in full and unchanged, so no game logic depends on this pacing.
        if (!(event.getServer() instanceof GameTestServer)) return;
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
            // A request can never carry over into another tick; drop any stale one first.
            fastServer = null;
            fastTick = -1;
        } else {
            // Consume the request immediately: only the server tick that armed it may use it.
            boolean fast = fastServer == event.getServer()
                    && fastTick == event.getServer().getTickCount();
            fastServer = null;
            fastTick = -1;
            if (fast) return;
            // The isolated profile namespace is set only for a trial/campaign launch; the ordinary
            // default profile stays at 20 TPS even though the replacement recipes are active
            // everywhere.
            long budgetNanos = ISOLATED_LAUNCH ? TRIAL_TICK_NANOS : NORMAL_TICK_NANOS;
            try {
                TimeUnit.NANOSECONDS.sleep(budgetNanos - (System.nanoTime() - tickStart));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
