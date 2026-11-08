package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;

import com.lowdragmc.lowdraglib.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;

import net.minecraft.network.chat.Component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.NotNull;

/**
 * Requires the recipe machine's {@link IHeatConsumer} bank to be at least {@code minKelvin}.
 *
 * <p>GTM re-evaluates recipe conditions both when a recipe is initially matched and on every
 * working tick, so implementing only {@link #testCondition} covers the initial and working
 * checks. A machine without an {@link IHeatConsumer} bank never satisfies the condition.</p>
 *
 * <p>The codec/NBT/network round-trip is inherited from {@link RecipeCondition}; the condition
 * field is {@code min_kelvin}. The condition is registered under
 * {@code stellar_quantum_steam_temperature} in the addon namespace.</p>
 */
public class TemperatureCondition extends RecipeCondition<TemperatureCondition> {

    /** Serialized field name; shared recipes must use this key. */
    public static final String MIN_KELVIN_FIELD = "min_kelvin";

    public static final Codec<TemperatureCondition> CODEC = RecordCodecBuilder.create(instance -> RecipeCondition
            .isReverse(instance)
            .and(Codec.INT.fieldOf(MIN_KELVIN_FIELD).forGetter(TemperatureCondition::getMinKelvin))
            .apply(instance, TemperatureCondition::new));

    private int minKelvin;

    /** Codec/template constructor (room temperature). */
    public TemperatureCondition() {
        this(HeatMath.ROOM_TEMPERATURE);
    }

    public TemperatureCondition(int kelvin) {
        super(false);
        this.minKelvin = Math.max(0, kelvin);
    }

    /** Codec constructor, including the inherited {@code reverse} flag. */
    public TemperatureCondition(boolean isReverse, int kelvin) {
        super(isReverse);
        this.minKelvin = Math.max(0, kelvin);
    }

    public int getMinKelvin() {
        return minKelvin;
    }

    @Override
    public RecipeConditionType<TemperatureCondition> getType() {
        return ThermalRecipeRegistries.temperatureCondition();
    }

    /** Uses this addon's own lang namespace instead of a GTM-derived key. */
    @Override
    public String getTranslationKey() {
        return "stellar_quantum_steam.recipe.condition.temperature";
    }

    @Override
    public Component getTooltips() {
        return Component.translatable("stellar_quantum_steam.recipe.condition.temperature.tooltip", minKelvin);
    }

    /**
     * The slim GTM artifact ships no {@code gui/condition} bitmaps, and the base implementation
     * derives a texture name from the condition type (which has no PNG for our new key). Use
     * plain LDLib colour rectangles instead of a missing resource.
     */
    @Override
    public IGuiTexture getInValidTexture() {
        return new ColorRectTexture(0xFFB03A2E);
    }

    @Override
    public IGuiTexture getValidTexture() {
        return new ColorRectTexture(0xFF2E9E4F);
    }

    /**
     * Localized failure text helper for callers that surface a reason (for example the recipe
     * logic failure list). The {@code K} unit is part of the lang value.
     */
    public Component getFailureReason() {
        return Component.translatable("stellar_quantum_steam.recipe.condition.temperature.failure", minKelvin);
    }

    @Override
    protected boolean testCondition(@NotNull GTRecipe recipe, @NotNull RecipeLogic recipeLogic) {
        if (recipeLogic == null || !(recipeLogic.machine instanceof IHeatConsumer consumer)) return false;
        HeatBank bank = consumer.getHeatBank();
        return bank != null && bank.getTemperature() >= minKelvin;
    }

    @Override
    public TemperatureCondition createTemplate() {
        return new TemperatureCondition();
    }
}
