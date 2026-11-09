package dev.stellarquantum.steam.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Test-side {@link ExplosionEvent.Detonate} recorder.
 *
 * <p>The acceptance criteria need the real blast point of every machine, not only "the block is
 * gone". The probe records the center, the real game time and (when the runtime exposes it) the
 * actual explosion strength of every explosion that reaches this level while it is installed, and
 * never alters the affected-block list: the production code must obey the GTM terrain setting on
 * its own. Tests that disable terrain damage in a dedicated batch therefore get exact centers
 * without destroying neighbouring fixtures; tests that keep terrain damage on can additionally
 * assert that a witness block was really destroyed.</p>
 *
 * <p>Explosion strength is not part of the vanilla {@link Explosion} API, so it is read from the
 * private {@code radius} field through test-only reflection. When reflection is unavailable the
 * recorded strength is {@link Float#NaN} and callers skip only that optional check; the centers and
 * event times stay valid. No production accessor is added.</p>
 *
 * <p>Registration is object-based so {@link #uninstall()} really removes the listener instead of
 * leaking a lambda into the global Forge bus. Batch-scoped callers install in
 * {@code @BeforeBatch} and release in {@code @AfterBatch}, which also runs when the test fails.</p>
 */
public final class TestExplosionProbe {

    /** One real Forge Detonate event: the exact game tick, blast center and, if available, radius. */
    public record Blast(long gameTime, Vec3 center, float strength) {

        /** Whether the actual explosion strength could be read for this event. */
        public boolean hasStrength() {
            return !Float.isNaN(strength);
        }
    }

    private static final Field EXPLOSION_RADIUS = findExplosionRadiusField();

    private final ServerLevel level;
    private final List<Blast> blasts = new ArrayList<>();
    private boolean installed;

    TestExplosionProbe(ServerLevel level) {
        this.level = level;
    }

    void install() {
        if (installed) return;
        MinecraftForge.EVENT_BUS.register(this);
        installed = true;
    }

    void uninstall() {
        if (!installed) return;
        MinecraftForge.EVENT_BUS.unregister(this);
        installed = false;
    }

    @SubscribeEvent
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (event.getLevel() != level) return;
        Explosion explosion = event.getExplosion();
        blasts.add(new Blast(event.getLevel().getGameTime(), explosion.getPosition(),
                readStrength(explosion)));
    }

    private static Field findExplosionRadiusField() {
        try {
            Field field = Explosion.class.getDeclaredField("radius");
            return field.trySetAccessible() ? field : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The strength check is optional; the batch still verifies timing and blast points.
            return null;
        }
    }

    private static float readStrength(Explosion explosion) {
        if (EXPLOSION_RADIUS == null) return Float.NaN;
        try {
            return EXPLOSION_RADIUS.getFloat(explosion);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return Float.NaN;
        }
    }

    /** Number of recorded explosions whose center is within {@code radius} blocks of {@code pos}. */
    int countNear(BlockPos pos, double radius) {
        Vec3 expected = Vec3.atCenterOf(pos);
        double radiusSquared = radius * radius;
        int count = 0;
        for (Blast blast : blasts) {
            if (blast.center().distanceToSqr(expected) <= radiusSquared) count++;
        }
        return count;
    }

    /** Number of distinct blast centers; duplicate events at the same point are counted once. */
    int distinctCenters(double tolerance) {
        List<Vec3> unique = new ArrayList<>();
        double toleranceSquared = tolerance * tolerance;
        for (Blast blast : blasts) {
            boolean seen = false;
            for (Vec3 center : unique) {
                if (center.distanceToSqr(blast.center()) <= toleranceSquared) {
                    seen = true;
                    break;
                }
            }
            if (!seen) unique.add(blast.center());
        }
        return unique.size();
    }

    int total() {
        return blasts.size();
    }

    /** Immutable snapshot of the recorded events, in explosion order. */
    List<Blast> blasts() {
        return List.copyOf(blasts);
    }

    /** Event-time/point/strength summary used in diagnostics after the machines are gone. */
    String summary() {
        StringBuilder text = new StringBuilder();
        text.append(blasts.size()).append(" event(s) [");
        for (int index = 0; index < blasts.size(); index++) {
            Blast blast = blasts.get(index);
            if (index > 0) text.append(", ");
            text.append("t=").append(blast.gameTime()).append(" at ").append(blast.center());
            if (blast.hasStrength()) text.append(" strength=").append(blast.strength());
        }
        return text.append(']').toString();
    }
}
