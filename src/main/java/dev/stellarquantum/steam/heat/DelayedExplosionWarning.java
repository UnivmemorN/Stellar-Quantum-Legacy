package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.config.ConfigHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Delayed explosion warning: announces a fatal heat condition, runs a 40 game-tick countdown with
 * escalating visual feedback, then explodes.
 *
 * <p>Mirrors the 1.9 {@code MetaTileEntity.doExplosion} behaviour: explosion sound at volume
 * {@code 0.4} and pitch {@code 2.0}, lava/flame/smoke particles, the machine block removed before
 * the blast, and the final explosion honouring
 * {@link ConfigHolder.MachineConfigs#doesExplosionDamagesTerrain}.</p>
 *
 * <p>Each owning machine has its own subscription and at most one countdown: a second trigger while
 * one is running is ignored. The countdown is absolute ({@code start + 40}), so a warning started
 * later in the same game tick still waits the full 40 ticks, and it is runtime-only: the machine,
 * level and position captured at trigger time are re-checked every tick, and a removed, moved or
 * reloaded machine cancels instead of exploding somewhere else.</p>
 */
public final class DelayedExplosionWarning {

    /** Source overload countdown: two seconds, 40 game ticks. */
    public static final int WARNING_TICKS = 40;

    private static final String WARNING_KEY = "stellar_quantum_steam.chat.delayed_explosion.warning";
    private static final String EXPLODED_KEY = "stellar_quantum_steam.chat.delayed_explosion.exploded";

    /** One packet per particle type per tick; the packet carries the count, spread and speed. */
    private static final double PARTICLE_SPREAD = 0.3D;
    private static final double PARTICLE_SPEED = 0.05D;

    private final MetaMachine machine;

    @Nullable
    private TickableSubscription subscription;
    @Nullable
    private Level warnedLevel;
    @Nullable
    private BlockPos warnedPos;
    @Nullable
    private Component machineName;
    private int remainingTicks;
    private long startedGameTime;
    private long dueGameTime;
    private long lastAdvancedGameTime = Long.MIN_VALUE;
    private float power;

    public DelayedExplosionWarning(MetaMachine machine) {
        this.machine = machine;
    }

    /**
     * Starts the source 40-tick warning with its own server-tick subscription, or does nothing when
     * a warning is already running.
     *
     * @param power the final source explosion power
     * @return {@code true} when this call actually started a new countdown
     */
    public boolean start(float power) {
        Level level = machine.getLevel();
        if (level == null || level.isClientSide || machine.isInValid()) return false;
        if (remainingTicks > 0) return false;

        this.power = power;
        this.remainingTicks = WARNING_TICKS;
        this.startedGameTime = level.getGameTime();
        this.dueGameTime = startedGameTime + WARNING_TICKS;
        this.lastAdvancedGameTime = Long.MIN_VALUE;
        this.warnedLevel = level;
        this.warnedPos = machine.getPos().immutable();
        this.machineName = machine.getBlockState().getBlock().getName();
        this.subscription = machine.subscribeServerTick(subscription, this::tick);
        if (subscription == null) {
            reset();
            return false;
        }

        announce(WARNING_KEY);
        playWarningSound();
        spawnWarningParticles();
        return true;
    }

    /** Cancels a running countdown without exploding; safe to call on unload or after an explosion. */
    public void cancel() {
        if (subscription != null) {
            machine.unsubscribe(subscription);
        }
        reset();
    }

    /** Whether a countdown is currently running. */
    public boolean isWarningActive() {
        return remainingTicks > 0;
    }

    /** Remaining countdown ticks; {@code 0} when no warning is running. */
    public int getRemainingTicks() {
        if (remainingTicks <= 0 || warnedLevel == null) return 0;
        long remaining = dueGameTime - warnedLevel.getGameTime();
        if (remaining <= 0L) return 0;
        return remaining > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) remaining;
    }

    /** The source explosion power captured by the first trigger. */
    public float getPower() {
        return power;
    }

    /** Server game time at which the current (or most recent) countdown started. */
    public long getStartedGameTime() {
        return startedGameTime;
    }

    private void tick() {
        Level level = machine.getLevel();
        if (!validate(level)) return;
        advance(level.getGameTime());
    }

    /**
     * Verifies the countdown still belongs to the same loaded machine at the same position in the
     * same level; unloaded or replaced machines cancel instead of exploding and are never force
     * loaded.
     */
    private boolean validate(@Nullable Level level) {
        if (level == null || level.isClientSide || level != warnedLevel || warnedPos == null ||
                machine.isInValid() || !machine.getPos().equals(warnedPos)) {
            cancel();
            return false;
        }
        return true;
    }

    private void advance(long gameTime) {
        // Never consume the trigger tick itself or send two visual batches for one game tick.
        if (gameTime <= startedGameTime || gameTime <= lastAdvancedGameTime) {
            return;
        }
        this.lastAdvancedGameTime = gameTime;

        if (gameTime >= dueGameTime) {
            if (warnedLevel != null && warnedPos != null) {
                explode(warnedLevel, warnedPos);
            } else {
                cancel();
            }
            return;
        }
        // Absolute remaining time, so a warning started later in the same game tick is not short.
        remainingTicks = (int) (dueGameTime - gameTime);
        spawnWarningParticles();
    }

    private void explode(Level level, BlockPos pos) {
        float explosionPower = power;
        // Stop the subscription before removing the block, so its unload hook cannot observe a
        // half-cancelled warning and no later tick can try to explode the same machine twice.
        if (subscription != null) {
            machine.unsubscribe(subscription);
            subscription = null;
        }
        announce(EXPLODED_KEY);
        level.removeBlock(pos, false);
        level.explode(null, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                explosionPower, ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain ?
                        Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        reset();
    }

    private void reset() {
        subscription = null;
        warnedLevel = null;
        warnedPos = null;
        machineName = null;
        remainingTicks = 0;
        lastAdvancedGameTime = Long.MIN_VALUE;
        power = 0.0F;
    }

    private void announce(String key) {
        if (!(warnedLevel instanceof ServerLevel server) || warnedPos == null || machineName == null) {
            return;
        }
        UUID owner = machine.getOwnerUUID();
        if (owner == null) return;
        ServerPlayer player = server.getServer().getPlayerList().getPlayer(owner);
        if (player == null || player.level() != server) return;
        player.sendSystemMessage(Component.translatable(key, machineName, warnedPos.toShortString()));
    }

    private void playWarningSound() {
        if (warnedLevel == null || warnedPos == null) return;
        // Source client warning sound: ENTITY_GENERIC_EXPLODE, blocks, volume 0.4, pitch 2.0.
        warnedLevel.playSound(null, warnedPos, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS,
                0.4F, 2.0F);
    }

    private void spawnWarningParticles() {
        if (!(warnedLevel instanceof ServerLevel server) || warnedPos == null) return;
        float progress = progressFor(server.getGameTime());
        int count = 1 + (int) (progress * 5.0F);
        double x = warnedPos.getX() + 0.5D;
        double y = warnedPos.getY() + 0.5D;
        double z = warnedPos.getZ() + 0.5D;
        server.sendParticles(ParticleTypes.LAVA, x, y, z, count,
                PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPEED);
        if (progress > 0.3F) {
            server.sendParticles(ParticleTypes.FLAME, x, y, z, count,
                    PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPEED);
        }
        if (progress > 0.7F) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, count,
                    PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPREAD, PARTICLE_SPEED * 0.5D);
        }
    }

    private float progressFor(long gameTime) {
        long elapsed = gameTime - startedGameTime;
        if (elapsed <= 0L) return 0.0F;
        if (elapsed >= WARNING_TICKS) return 1.0F;
        return elapsed / (float) WARNING_TICKS;
    }
}
