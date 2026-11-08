package dev.stellarquantum.steam.heat;

/**
 * A multiblock controller that consumes pooled heat (for example the heat furnace).
 *
 * <p>The controller temperature is read from the {@link HeatBank}; there is deliberately no
 * second temperature store on the controller, so all parts observe the same value.</p>
 */
public interface IHeatConsumer {

    /**
     * The current heat pool. A controller without any input heat hatch must return an empty
     * bank (never {@code null}) so temperature checks fall back to room temperature.
     */
    HeatBank getHeatBank();
}
