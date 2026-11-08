package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Solar combustor of the GTSteam 1.9 thermal series.
 *
 * <p>The source has no fuel item or tank: it simply refreshes twenty ticks of burn time whenever
 * its position can clearly see the sun. Residual burn time is deliberately preserved at night and
 * during rain, so the machine keeps the heat it already generated and only stops refuelling.</p>
 *
 * <p>The predicate is the legacy one, deliberately not GTM 7.5.3's {@code GTUtil.canSeeSunClearly}:
 * that modern helper drops the biome precipitation gate and adds a JAVD void-dimension night
 * reversal, neither of which the 1.9 source had. The legacy-equivalent check is therefore
 * implemented directly here:</p>
 * <ol>
 *     <li>the block above the machine must see the sky;</li>
 *     <li>global rain blocks only when the biome actually has precipitation (legacy
 *     {@code canRain() || getEnableSnow()}), so a dry biome stays usable in rain;</li>
 *     <li>End biomes never work;</li>
 *     <li>it must be daytime.</li>
 * </ol>
 */
@ParametersAreNonnullByDefault
public class SolarCombustorMachine extends HeatSourceMachine {

    protected static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            SolarCombustorMachine.class, HeatSourceMachine.MANAGED_FIELD_HOLDER);

    /** Burn time granted by one successful sun check, in ticks. */
    public static final int SOLAR_MAX_BURN_TIME = 20;

    public SolarCombustorMachine(IMachineBlockEntity holder, HeatSourceProfile profile) {
        super(holder, profile);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    protected void tryConsumeNewFuel() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        if (canSeeSunClearly(level, getPos())) {
            setFuelMaxBurnTime(SOLAR_MAX_BURN_TIME);
        }
    }

    /** Whether the machine currently sees the sun; read-only and valid on both sides for display. */
    public boolean canSeeSun() {
        Level level = getLevel();
        return level != null && canSeeSunClearly(level, getPos());
    }

    /** Legacy-equivalent clear-sun predicate (see the class documentation for the differences). */
    public static boolean canSeeSunClearly(Level level, BlockPos pos) {
        BlockPos above = pos.above();
        if (!level.canSeeSky(above)) return false;
        Holder<Biome> biome = level.getBiome(above);
        // Legacy: rain only matters in a biome that can actually rain or snow.
        if (level.isRaining() && biome.value().hasPrecipitation()) return false;
        if (biome.is(BiomeTags.IS_END)) return false;
        return level.isDay();
    }

    //////////////////////////////////////
    // ***** GUI ******//
    //////////////////////////////////////

    @Override
    public ModularUI createUI(Player player) {
        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND)
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new LabelWidget(8, 24, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.heat",
                        getHeatContainer().getHeatStored(), getHeatContainer().getHeatCapacity()).getString()))
                .widget(new LabelWidget(8, 38, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.temperature",
                        getHeatContainer().getTemperature(), getHeatContainer().getMaxTemperature()).getString()))
                .widget(new LabelWidget(8, 52, () -> Component.translatable(
                        "stellar_quantum_steam.machine.heat_source.sun",
                        canSeeSun() ? Component.translatable("stellar_quantum_steam.machine.state.on").getString()
                                : Component.translatable("stellar_quantum_steam.machine.state.off").getString())
                        .getString()))
                .widget(new ProgressWidget(this::getFuelLeftPercent, 80, 64, 20, 18,
                        GuiTextures.PROGRESS_BAR_BOILER_FUEL.get(false)))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.SLOT, 7, 84, true));
    }
}
