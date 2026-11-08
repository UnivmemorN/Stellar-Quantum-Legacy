package dev.stellarquantum.steam.heat;

import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.content.ContentModifier;
import com.gregtechceu.gtceu.api.recipe.content.SerializerLong;
import com.gregtechceu.gtceu.common.recipe.condition.DimensionCondition;
import com.gregtechceu.gtceu.utils.FormattingUtil;

import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import com.lowdragmc.lowdraglib.utils.LocalizationUtils;

import org.apache.commons.lang3.mutable.MutableInt;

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
 *
 * <p>The capability is deliberately not a slot capability ({@code doRenderSlot == false}), so it
 * has no item/fluid widget. HU is declared per tick, which GTM's recipe pages do not render for a
 * custom capability on their own; {@link #addXEIInfo} therefore adds the translated HU line that
 * the recipe viewers show. The declared temperature is already rendered by
 * {@link TemperatureCondition#getTooltips()} through GTM's condition display.</p>
 */
public final class HeatRecipeCapability extends RecipeCapability<Long> {

    public static final HeatRecipeCapability CAP = new HeatRecipeCapability();

    /** {@code GTRecipeWidget}'s line height; every condition/data-info label occupies one line. */
    private static final int LINE_HEIGHT = 10;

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

    /**
     * Strictly reads one declared HU value from a recipe {@link Content}.
     *
     * <p>{@link SerializerLong#of(Object)} never throws, but it maps a non-numeric
     * {@link CharSequence} to {@code 1} through {@code NumberUtils.toLong(text, 1)}. That default
     * would silently turn a typo into one HU/t, so strings are parsed strictly here and a
     * non-numeric string is reported as {@code null} (no usable declaration). Numbers, including
     * zero and negative values, are returned as-is so the caller owns the positivity check; the
     * serializer maps every other type to {@code 0}. No input can make this method throw.</p>
     */
    public static Long declaredAmount(Object content) {
        if (content instanceof CharSequence text) {
            String value = text.toString().trim();
            if (value.isEmpty()) return null;
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return CAP.of(content);
    }

    /**
     * Renders the declared HU of a native heat recipe on the GTM recipe page.
     *
     * <p>Native HU recipes declare their HU as a tick input ({@code HU/t}); a non-tick input is
     * also supported defensively. Only input contents are labelled: HU has no output form, so an
     * output list is never populated.</p>
     *
     * <p>Placement matters: {@code GTRecipeWidget.setRecipeWidget()} draws the declared
     * condition/data-info labels from its own local {@code yOffset} and only passes the capability
     * hooks a separate {@code MutableInt} (it never copies it back). A native HU recipe has no EU
     * lines, so the conventional {@code yOffset.addAndGet(10)} label would land on the very same
     * line as the {@link TemperatureCondition} tooltip. The HU line is therefore placed after the
     * labels GTM will draw (one 10 px line per textual condition and data info), clamped to the
     * widget height so it always stays inside the page.</p>
     *
     * <p>The shared {@link MutableInt} is that same separate cursor: GTM passes one instance to
     * every capability hook of the page and never reads it back itself, but later capabilities do.
     * It is therefore advanced to the actual drawn label position (not blindly by one line), so a
     * capability rendered after HU starts below the HU line instead of on top of it. This keeps
     * the computed non-overlapping position of the HU label itself unchanged.</p>
     */
    @Override
    public void addXEIInfo(WidgetGroup group, int xOffset, GTRecipe recipe, List<Content> contents,
                           boolean perTick, boolean isInput, MutableInt yOffset) {
        if (group == null || !isInput || contents == null || contents.isEmpty()) return;
        long total = 0L;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Long amount = declaredAmount(content.getContent());
            if (amount == null || amount <= 0L) continue;
            // Saturate instead of overflowing to a negative sum, which would hide the whole line.
            total = total > Long.MAX_VALUE - amount ? Long.MAX_VALUE : total + amount;
        }
        if (total <= 0L) return;

        int labelY = yOffset.getValue() + LINE_HEIGHT * (textLines(recipe) + 1);
        int bottomLimit = group.getSize().height - LINE_HEIGHT;
        if (labelY > bottomLimit) labelY = bottomLimit;
        if (labelY <= yOffset.getValue()) labelY = yOffset.getValue() + LINE_HEIGHT;

        String key = perTick ? "stellar_quantum_steam.recipe.heat_per_tick"
                : "stellar_quantum_steam.recipe.heat";
        group.addWidget(new LabelWidget(3 - xOffset, labelY,
                LocalizationUtils.format(key, FormattingUtil.formatNumbers(total))));
        // The shared cursor belongs to the capabilities, not to GTM's condition layout (which
        // keeps its own local int and ignores this instance). Advancing it to the actual label
        // position lets any later capability start below the HU line.
        yOffset.setValue(labelY);
    }

    /**
     * Number of label lines GTM's recipe widget draws between the capability base and the
     * condition/data-info block: one per condition with textual tooltips (dimension markers are
     * not labels) plus one per declared data info.
     */
    private static int textLines(GTRecipe recipe) {
        int lines = 0;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition.getTooltips() == null) continue;
            if (condition instanceof DimensionCondition) continue;
            lines++;
        }
        return lines + recipe.recipeType.getDataInfos().size();
    }
}
