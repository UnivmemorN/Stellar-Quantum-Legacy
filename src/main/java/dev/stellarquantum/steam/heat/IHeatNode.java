package dev.stellarquantum.steam.heat;

/**
 * A heat-bearing object exposed to other machines / addons.
 *
 * <p>Heat is measured in HU (an integer energy-like quantity) and temperature in kelvin.
 * The interface itself is side-agnostic: a Forge capability view created for one side is
 * responsible for rejecting transfers that the owning {@link IHeatHost} does not allow on
 * that side. A view must also become inert after its block entity is unloaded or removed.</p>
 *
 * <p>All mutating methods are transaction-like: they return the amount that was actually
 * accepted / extracted and never report more than was really moved. Passing
 * {@code simulate = true} must not change the stored HU, the temperature, quotas, dirty
 * state or trigger an overheat explosion.</p>
 */
public interface IHeatNode {

    /** Current stored HU, always in {@code [0, getHeatCapacity()]}. */
    long getHeatStored();

    /** Maximum HU this node can store. */
    long getHeatCapacity();

    /** Current temperature in kelvin. */
    int getTemperature();

    /** Highest temperature this node can safely hold before overheat handling applies. */
    int getMaxTemperature();

    /** Maximum HU this node may receive per game tick from external senders. */
    long getMaxInputHeatFlow();

    /** Maximum HU this node may give to external receivers per game tick. */
    long getMaxOutputHeatFlow();

    /**
     * Receives heat from another node.
     *
     * @param amount            offered HU, must be positive to have any effect
     * @param sourceTemperature temperature of the sender in kelvin
     * @param simulate          when true, predict without changing any state
     * @return the amount actually accepted (0 when the node cannot receive)
     */
    long receiveHeat(long amount, int sourceTemperature, boolean simulate);

    /**
     * Extracts heat for an external receiver.
     *
     * @param amount   requested HU, must be positive to have any effect
     * @param simulate when true, predict without changing any state
     * @return the amount actually extracted (0 when the node cannot output)
     */
    long extractHeat(long amount, boolean simulate);
}
