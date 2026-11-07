package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID)
public final class GameTestServerClock {
    private static final long TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private static long tickStart;

    private GameTestServerClock() {}

    @SubscribeEvent
    public static void paceGameTests(TickEvent.ServerTickEvent event) {
        // GameTestServer skips the normal tick wait, but GTM schedules structure scans in wall-clock time.
        if (!(event.getServer() instanceof GameTestServer)) return;
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
        } else {
            try {
                TimeUnit.NANOSECONDS.sleep(TICK_NANOS - (System.nanoTime() - tickStart));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
