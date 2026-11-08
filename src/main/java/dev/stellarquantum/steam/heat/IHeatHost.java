package dev.stellarquantum.steam.heat;

import net.minecraft.core.Direction;

import org.jetbrains.annotations.Nullable;

/**
 * A machine that owns a {@link HeatContainer} and decides which faces may exchange heat.
 *
 * <p>Only addon heat machines implement this interface. GTM machines are never patched or
 * replaced; the Forge capability bridge in {@link HeatCapability} exposes the container of an
 * implementing machine lazily through {@code AttachCapabilitiesEvent}.</p>
 *
 * <p>{@code side} may be {@code null} (an unsided capability query). An input hatch accepts
 * every face, while a source / output hatch that is direction-bound rejects {@code null}.</p>
 */
public interface IHeatHost {

    /** The owned container. Must be stable for the lifetime of the machine. */
    HeatContainer getHeatContainer();

    /** Whether heat may be pushed into this host through {@code side}. */
    boolean canInputHeat(@Nullable Direction side);

    /** Whether heat may be pulled out of this host through {@code side}. */
    boolean canOutputHeat(@Nullable Direction side);
}
