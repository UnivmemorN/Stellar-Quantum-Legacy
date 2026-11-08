package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.content.SerializerLong;

import java.util.List;
import java.util.Map;

/**
 * The recipe capability for HU, registered under the addon namespace only.
 *
 * <p>HU is represented as a {@link Long}; {@link SerializerLong} provides JSON, network and NBT
 * round-tripping. The capability is registered through
 * {@link ThermalRecipeRegistries#registerCapabilities()} from
 * {@code IGTAddon.registerRecipeCapabilities()}. It never spoofs EU and does not touch GTM's
 * namespace.</p>
 */
public final class HeatRecipeCapability extends RecipeCapability<Long> {

    public static final HeatRecipeCapability CAP = new HeatRecipeCapability();

    private HeatRecipeCapability() {
        super(ThermalRecipeRegistries.HEAT_CAPABILITY_KEY, 0xFFFF8C00, false, 4, SerializerLong.INSTANCE);
    }

    @Override
    public Long copyInner(Long content) {
        return content == null ? 0L : content;
    }

    @Override
    public Long copyWithModifier(Long content, ContentModifier modifier) {
        if (content == null || modifier == null) return copyInner(content);
        return modifier.apply(content.longValue());
    }

    /** Builds a singleton content list for the given HU amount (used by recipes and modifiers). */
    public static List<Content> makeHeatContent(long amount) {
        // Negative amounts are kept as-is so HeatContainer rejects the recipe instead of
        // silently turning it into free processing.
        return List.of(new Content(amount, ChanceLogic.getMaxChancedValue(), ChanceLogic.getMaxChancedValue(), 0));
    }

    /** Puts a guaranteed HU content into a recipe input/output/tick map. */
    public static void putHeat(Map<RecipeCapability<?>, List<Content>> contents, long amount) {
        if (contents == null) return;
        contents.put(CAP, makeHeatContent(amount));
    }
}
