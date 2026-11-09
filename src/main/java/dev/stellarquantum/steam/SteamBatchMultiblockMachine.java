package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerGroupColor;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;

import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.crafting.StrictNBTIngredient;
import net.minecraftforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Steam processing multiblock that cannot lose a completed batch at a blocked outlet.
 *
 * <p>GTM's {@link RecipeLogic} ignores the result of its output insertion in
 * {@code onRecipeFinish()}. If the item bus or fluid hatch filled while the batch was running,
 * the recipe is still cleared and the already-consumed inputs' products are gone. This machine
 * keeps those products in a controller-owned pending buffer instead:</p>
 *
 * <ul>
 *   <li>the batch's outputs, including the actual chance rolls, are resolved exactly once and
 *       stored as concrete item/fluid stacks before any output insertion is attempted;</li>
 *   <li>delivery reuses the machine's real output handlers, so bus colours, distinct buses,
 *       filters, locked slots and priorities keep their usual behaviour; whatever cannot be
 *       inserted remains pending with its exact remainder;</li>
 *   <li>every tick retries the pending remainder until a shared or re-opened outlet accepts it;
 *       no next batch starts while anything is still pending;</li>
 *   <li>the pending stacks, their true item counts and the batch's routing colour are persisted
 *       with the controller, so an unformed/reformed structure or a save/restart does not lose,
 *       truncate or re-roll them.</li>
 * </ul>
 *
 * <p>Nothing is voided here, matching a steam multiblock's ordinary no-void output policy. In
 * particular, paid products are delivered directly through the handlers instead of
 * {@code RecipeRunner}, so a controller voiding mode can never discard them.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class SteamBatchMultiblockMachine extends SteamParallelMultiblockMachine {

    private static final String PENDING_TAG = "StellarPendingOutput";
    private static final String PENDING_ITEMS = "items";
    private static final String PENDING_FLUIDS = "fluids";
    private static final String PENDING_GROUP_COLOR = "groupColor";
    /** True item count of a pending stack; {@code ItemStack.save()} only stores a byte. */
    private static final String PENDING_ITEM_COUNT = "trueCount";

    // Lazily created so a superclass constructor calling into this class cannot see null buffers.
    @Nullable
    private List<ItemStack> pendingItems;
    @Nullable
    private List<FluidStack> pendingFluids;
    /** The colour group GTM matched the outstanding batch to; {@code -1} is the undyed group. */
    private int pendingGroupColor = -1;
    private boolean pendingGroupColorSet;

    public SteamBatchMultiblockMachine(IMachineBlockEntity holder, int maxParallels) {
        super(holder, maxParallels);
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new SteamBatchRecipeLogic(this);
    }

    /** Whether a completed batch still owes outputs that no outlet has accepted yet. */
    public boolean hasPendingOutput() {
        return hasPendingItems() || (pendingFluids != null && !pendingFluids.isEmpty());
    }

    /** Whether any outstanding output is an item stack. */
    public boolean hasPendingItems() {
        return pendingItems != null && !pendingItems.isEmpty();
    }

    /**
     * Appends the exact stacks resolved for one finished batch. The chance roll has already
     * happened once, so these stacks must never be re-rolled.
     */
    void addPendingOutput(List<ItemStack> items, List<FluidStack> fluids) {
        boolean newBatch = !hasPendingOutput();
        if (newBatch) {
            // A fresh paid batch determines its own routing; never inherit a stale colour.
            pendingGroupColorSet = false;
        }
        boolean changed = false;
        for (ItemStack stack : items) {
            if (!stack.isEmpty() && stack.getCount() > 0) {
                itemsBuffer().add(stack.copy());
                changed = true;
            }
        }
        for (FluidStack stack : fluids) {
            if (!stack.isEmpty() && stack.getAmount() > 0) {
                fluidsBuffer().add(stack.copy());
                changed = true;
            }
        }
        if (!changed) return;
        if (!pendingGroupColorSet) {
            // If the recipe identity is already gone, leave it unset so the first flush can
            // still take the colour from the recipe it is handed.
            applyCurrentBatchGroupColor();
        }
        markDirty();
    }

    /**
     * Tries to hand every outstanding stack to the current output handlers. Partial insertion is
     * kept exactly: a pending stack is reduced by precisely what an outlet accepted. Returns
     * whether the buffer is empty afterwards.
     */
    boolean flushPendingOutput(GTRecipe recipe) {
        if (!hasPendingOutput()) return true;
        if (!isFormed()) return false;

        boolean changed = false;
        if (!pendingGroupColorSet) {
            // A legacy/restored batch had no persisted routing colour; the current recipe
            // identity still carries the colour group GTM originally matched it to.
            pendingGroupColor = recipe.groupColor;
            pendingGroupColorSet = true;
            changed = true;
        }
        List<ItemStack> items = pendingItems;
        if (items != null && !items.isEmpty()) {
            changed |= flushItems(recipe, items);
        }
        List<FluidStack> fluids = pendingFluids;
        if (fluids != null && !fluids.isEmpty()) {
            changed |= flushFluids(recipe, fluids);
        }
        if (!hasPendingOutput() && pendingGroupColorSet) {
            // The routing colour belongs to the batch, not to the controller.
            pendingGroupColorSet = false;
            changed = true;
        }
        if (changed) markDirty();
        return !hasPendingOutput();
    }

    ///////////////////////////////////////////////////////////////////
    // ******** DELIVERY *********//
    ///////////////////////////////////////////////////////////////////

    private boolean flushItems(GTRecipe recipe, List<ItemStack> pending) {
        Map<RecipeCapability<?>, List<Object>> contents = new HashMap<>(1);
        contents.put(ItemRecipeCapability.CAP, itemIngredients(pending));
        List<ItemStack> remaining = itemStacks(deliver(contents, routingFor(ItemRecipeCapability.CAP), recipe));
        if (sameItems(pending, remaining)) return false;
        pending.clear();
        pending.addAll(remaining);
        return true;
    }

    private boolean flushFluids(GTRecipe recipe, List<FluidStack> pending) {
        Map<RecipeCapability<?>, List<Object>> contents = new HashMap<>(1);
        contents.put(FluidRecipeCapability.CAP, fluidIngredients(pending));
        List<FluidStack> remaining = fluidStacks(deliver(contents, routingFor(FluidRecipeCapability.CAP), recipe));
        if (sameFluids(pending, remaining)) return false;
        pending.clear();
        pending.addAll(remaining);
        return true;
    }

    /**
     * Mirrors the part of GTM's {@code RecipeRunner} output selection that matters for already
     * produced goods: only the batch's own colour group (plus undyed and distinct-bypassing
     * handlers) is eligible, distinct buses remain separate targets and the handler lists keep
     * GTM's priority ordering.
     */
    private OutputRouting routingFor(RecipeCapability<?> capability) {
        List<RecipeHandlerList> handlers = new ArrayList<>(getCapabilitiesForIO(IO.OUT));
        handlers.removeIf(handler -> !handler.hasCapability(capability));
        // GTM sorts non-tick output handler lists by priority (high first) and non-empty first.
        handlers.sort(RecipeHandlerList.COMPARATOR.reversed());

        List<RecipeHandlerList> distinct = new ArrayList<>();
        List<RecipeHandlerList> partial = new ArrayList<>();
        List<RecipeHandlerList> bypass = new ArrayList<>();
        for (RecipeHandlerList handler : handlers) {
            if (handler.doesCapabilityBypassDistinct()) {
                bypass.add(handler);
            } else if (handler.isDistinct()) {
                distinct.add(handler);
            } else if (handler.getGroup() instanceof RecipeHandlerGroupColor color
                    && (color.color() == -1 || (pendingGroupColorSet && color.color() == pendingGroupColor))) {
                // Undyed handlers serve every colour group; a dyed handler only serves the
                // colour the paid batch was originally matched to.
                partial.add(handler);
            }
        }
        return new OutputRouting(distinct, partial, bypass);
    }

    private static Map<RecipeCapability<?>, List<Object>> deliver(
            Map<RecipeCapability<?>, List<Object>> contents, OutputRouting routing, GTRecipe recipe) {
        // Distinct buses are separate logical targets. GTM only ever completes a distinct bus
        // as a unit, so simulate the whole remaining batch first: a distinct bus must never
        // receive half a product and leave the other half for another bus.
        for (RecipeHandlerList bus : routing.distinct()) {
            Map<RecipeCapability<?>, List<Object>> left = bus.handleRecipe(IO.OUT, recipe, copy(contents), true);
            left = routeThroughBypass(left, routing.bypass(), recipe, true);
            if (!left.isEmpty()) continue;
            // The simulation proved this bus can take the whole batch; insert exactly once.
            return routeThroughBypass(bus.handleRecipe(IO.OUT, recipe, copy(contents), false),
                    routing.bypass(), recipe, false);
        }
        // Ordinary coloured/undyed handlers accept the remainder incrementally. Every handler
        // reports the exact amount it could not take, which becomes the next handler's input.
        Map<RecipeCapability<?>, List<Object>> left = copy(contents);
        for (RecipeHandlerList handler : routing.partial()) {
            if (left.isEmpty()) break;
            left = handler.handleRecipe(IO.OUT, recipe, left, false);
        }
        return routeThroughBypass(left, routing.bypass(), recipe, false);
    }

    private static Map<RecipeCapability<?>, List<Object>> routeThroughBypass(
            Map<RecipeCapability<?>, List<Object>> contents, List<RecipeHandlerList> bypass,
            GTRecipe recipe, boolean simulate) {
        Map<RecipeCapability<?>, List<Object>> left = contents;
        for (RecipeHandlerList handler : bypass) {
            if (left.isEmpty()) break;
            left = handler.handleRecipe(IO.OUT, recipe, left, simulate);
        }
        return left;
    }

    private static Map<RecipeCapability<?>, List<Object>> copy(
            Map<RecipeCapability<?>, List<Object>> contents) {
        Map<RecipeCapability<?>, List<Object>> copy = new HashMap<>(contents.size());
        for (Map.Entry<RecipeCapability<?>, List<Object>> entry : contents.entrySet()) {
            copy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        return copy;
    }

    private static List<Object> itemIngredients(List<ItemStack> stacks) {
        List<Object> contents = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) {
            contents.add(sizedIngredient(stack));
        }
        return contents;
    }

    /**
     * Builds the delivery ingredient from a one-count identity stack and wraps a tagged stack in
     * {@link StrictNBTIngredient}. The full stack identity/tag therefore survives the handler's
     * ingredient copy, while the count travels separately through {@link SizedIngredient}.
     */
    private static SizedIngredient sizedIngredient(ItemStack stack) {
        ItemStack identity = stack.copyWithCount(1);
        Ingredient inner = identity.hasTag()
                ? StrictNBTIngredient.of(identity)
                : Ingredient.of(identity);
        return SizedIngredient.create(inner, stack.getCount());
    }

    private static List<ItemStack> itemStacks(Map<RecipeCapability<?>, List<Object>> contents) {
        List<Object> left = contents.get(ItemRecipeCapability.CAP);
        if (left == null || left.isEmpty()) return Collections.emptyList();
        List<ItemStack> stacks = new ArrayList<>(left.size());
        for (Object content : left) {
            if (content instanceof SizedIngredient sized) {
                ItemStack[] items = sized.getItems();
                if (items.length == 0 || items[0].isEmpty() || sized.getAmount() <= 0) continue;
                stacks.add(items[0].copyWithCount(sized.getAmount()));
            } else if (content instanceof Ingredient ingredient) {
                ItemStack[] items = ingredient.getItems();
                if (items.length == 0 || items[0].isEmpty() || items[0].getCount() <= 0) continue;
                stacks.add(items[0].copy());
            } else if (content instanceof ItemStack stack && !stack.isEmpty() && stack.getCount() > 0) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    private static List<Object> fluidIngredients(List<FluidStack> stacks) {
        List<Object> contents = new ArrayList<>(stacks.size());
        for (FluidStack stack : stacks) {
            contents.add(FluidIngredient.of(stack.copy()));
        }
        return contents;
    }

    private static List<FluidStack> fluidStacks(Map<RecipeCapability<?>, List<Object>> contents) {
        List<Object> left = contents.get(FluidRecipeCapability.CAP);
        if (left == null || left.isEmpty()) return Collections.emptyList();
        List<FluidStack> stacks = new ArrayList<>(left.size());
        for (Object content : left) {
            if (content instanceof FluidIngredient ingredient) {
                FluidStack[] fluids = ingredient.getStacks();
                if (fluids.length == 0 || fluids[0].isEmpty() || fluids[0].getAmount() <= 0) continue;
                stacks.add(fluids[0].copy());
            } else if (content instanceof FluidStack stack && !stack.isEmpty() && stack.getAmount() > 0) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    private static boolean sameItems(List<ItemStack> first, List<ItemStack> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            ItemStack a = first.get(i);
            ItemStack b = second.get(i);
            if (a.getCount() != b.getCount() || !ItemStack.isSameItemSameTags(a, b)) return false;
        }
        return true;
    }

    private static boolean sameFluids(List<FluidStack> first, List<FluidStack> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            if (!first.get(i).isFluidStackIdentical(second.get(i))) return false;
        }
        return true;
    }

    /** The colour group GTM matched the accepted batch to, while its recipe is still known. */
    private boolean applyCurrentBatchGroupColor() {
        RecipeLogic logic = recipeLogic;
        GTRecipe recipe = logic == null ? null : logic.getLastRecipe();
        if (recipe == null) return false;
        pendingGroupColor = recipe.groupColor;
        pendingGroupColorSet = true;
        return true;
    }

    private List<ItemStack> itemsBuffer() {
        List<ItemStack> items = pendingItems;
        if (items == null) {
            items = new ArrayList<>();
            pendingItems = items;
        }
        return items;
    }

    private List<FluidStack> fluidsBuffer() {
        List<FluidStack> fluids = pendingFluids;
        if (fluids == null) {
            fluids = new ArrayList<>();
            pendingFluids = fluids;
        }
        return fluids;
    }

    /**
     * Output handler routing for one batch: distinct buses, the eligible ordinary handlers and
     * handlers that bypass distinctness. Lists are ordered by GTM's output comparator.
     */
    private record OutputRouting(List<RecipeHandlerList> distinct, List<RecipeHandlerList> partial,
                                 List<RecipeHandlerList> bypass) {}

    ///////////////////////////////////////////////////////////////////
    // ******** PERSISTENCE *********//
    ///////////////////////////////////////////////////////////////////

    @Override
    public void saveCustomPersistedData(@NotNull CompoundTag tag, boolean forDrop) {
        super.saveCustomPersistedData(tag, forDrop);
        // Preserve any optional children an older/newer version stored in this tag; we only
        // replace the keys this class owns.
        CompoundTag pending = tag.contains(PENDING_TAG, Tag.TAG_COMPOUND)
                ? tag.getCompound(PENDING_TAG).copy()
                : new CompoundTag();
        ListTag items = new ListTag();
        List<ItemStack> itemStacks = pendingItems;
        if (itemStacks != null) {
            for (ItemStack stack : itemStacks) {
                if (stack.isEmpty() || stack.getCount() <= 0) continue;
                // ItemStack.save() writes Count as a byte, so an oversized batch output such
                // as 4x64 (256) would wrap to 0 and vanish on reload. Persist the complete
                // identity/tag with a single count and the true count as an int beside it.
                CompoundTag entry = stack.copyWithCount(1).save(new CompoundTag());
                entry.putInt(PENDING_ITEM_COUNT, stack.getCount());
                items.add(entry);
            }
        }
        ListTag fluids = new ListTag();
        List<FluidStack> fluidStacks = pendingFluids;
        if (fluidStacks != null) {
            for (FluidStack stack : fluidStacks) {
                if (stack.isEmpty() || stack.getAmount() <= 0) continue;
                fluids.add(stack.writeToNBT(new CompoundTag()));
            }
        }
        pending.put(PENDING_ITEMS, items);
        pending.put(PENDING_FLUIDS, fluids);
        if (pendingGroupColorSet) {
            pending.putInt(PENDING_GROUP_COLOR, pendingGroupColor);
        } else {
            pending.remove(PENDING_GROUP_COLOR);
        }
        tag.put(PENDING_TAG, pending);
    }

    @Override
    public void loadCustomPersistedData(@NotNull CompoundTag tag) {
        super.loadCustomPersistedData(tag);
        itemsBuffer().clear();
        fluidsBuffer().clear();
        pendingGroupColor = -1;
        pendingGroupColorSet = false;
        if (!tag.contains(PENDING_TAG, Tag.TAG_COMPOUND)) return;

        CompoundTag pending = tag.getCompound(PENDING_TAG);
        if (pending.contains(PENDING_GROUP_COLOR, Tag.TAG_ANY_NUMERIC)) {
            pendingGroupColor = pending.getInt(PENDING_GROUP_COLOR);
            pendingGroupColorSet = true;
        }
        for (Tag entry : pending.getList(PENDING_ITEMS, Tag.TAG_COMPOUND)) {
            ItemStack stack = readPendingItem((CompoundTag) entry);
            if (stack != null && !stack.isEmpty() && stack.getCount() > 0) {
                itemsBuffer().add(stack);
            }
        }
        for (Tag entry : pending.getList(PENDING_FLUIDS, Tag.TAG_COMPOUND)) {
            FluidStack stack = FluidStack.loadFluidStackFromNBT((CompoundTag) entry);
            if (stack != null && !stack.isEmpty() && stack.getAmount() > 0) {
                fluidsBuffer().add(stack);
            }
        }
        if (!hasPendingOutput()) {
            pendingGroupColor = -1;
            pendingGroupColorSet = false;
            return;
        }
        if (!pendingGroupColorSet) {
            // Older saves have no routing colour; the restored recipe still carries the group.
            applyCurrentBatchGroupColor();
        }
    }

    /**
     * Reads one pending item entry. New entries store a one-count identity plus an int true
     * count; legacy entries are a plain {@code ItemStack.save()} compound whose byte count is
     * used as a fallback.
     */
    @Nullable
    private static ItemStack readPendingItem(CompoundTag entry) {
        int count;
        CompoundTag identity;
        if (entry.contains(PENDING_ITEM_COUNT, Tag.TAG_ANY_NUMERIC)) {
            count = entry.getInt(PENDING_ITEM_COUNT);
            if (count <= 0) return null;
            identity = entry.copy();
            identity.putByte("Count", (byte) 1);
        } else {
            count = entry.getByte("Count") & 0xFF;
            if (count <= 0) return null;
            identity = entry;
        }
        ItemStack stack = ItemStack.of(identity);
        if (stack.isEmpty()) return null;
        // Restore the real count after ItemStack.of() has read the one-count identity.
        stack.setCount(count);
        return stack;
    }

    @Override
    public boolean keepSubscribing() {
        return hasPendingOutput() || super.keepSubscribing();
    }
}
