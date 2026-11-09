package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeCapabilityHolder;
import com.gregtechceu.gtceu.api.capability.recipe.IRecipeHandler;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.trait.RecipeHandlerList;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntProviderFluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntProviderIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;

import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.ParametersAreNonnullByDefault;

/**
 * Recipe logic for {@link SteamBatchMultiblockMachine}.
 *
 * <p>GTM's finish path inserts outputs and ignores the result: a batch that completes while its
 * bus or hatch is full is cleared anyway and the already-paid products are lost. This logic keeps
 * the batch atomic. The normal outputs are resolved exactly once against a capturing holder, so
 * the chance cache advances once and the concrete item/fluid stacks are known before any handler
 * is touched. The stacks are then delivered immediately; only what does not fit stays in the
 * controller's pending buffer and is retried there until it fits. No next batch starts while
 * products are still outstanding.</p>
 *
 * <p>The native {@link #onRecipeFinish()} remains the only state-machine finalizer. Its own output
 * insertion is suppressed once this logic has already delivered the same stacks, so timing,
 * counters and the per-tick {@code machine.afterWorking()} hook are unchanged for a normal finish.
 * A batch that finished against a blocked outlet defers that native finish until the buffer
 * drains. A paid batch is also never hard-suspended by GTM's power-fail counter, so an interrupted
 * steam supply resumes the same batch automatically while an explicit pause still wins.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public final class SteamBatchRecipeLogic extends RecipeLogic {

    private final SteamBatchMultiblockMachine steamMachine;
    /** One-shot: the native finish path must not insert outputs that were already delivered. */
    private boolean outputSuppressed;
    /** Identity handed to the pending flush when no finished batch recipe is left to describe it. */
    private GTRecipe flushFallback;

    public SteamBatchRecipeLogic(SteamBatchMultiblockMachine machine) {
        super(machine);
        this.steamMachine = machine;
    }

    @Override
    public void onRecipeFinish() {
        if (lastRecipe == null) {
            super.onRecipeFinish();
            return;
        }
        // Resolve the batch exactly once, then deliver the concrete stacks inside this finish
        // tick. A blocked outlet leaves the remainder in the controller buffer instead of at the
        // mercy of an ignored insertion result.
        captureCompletedOutputs(lastRecipe);
        if (steamMachine.flushPendingOutput(lastRecipe)) {
            finishNatively();
            return;
        }
        // The paid batch is not finished yet: its products are safe in the controller buffer and
        // are retried every tick. GTM's native finish is deferred until they are out, but a pause
        // requested during the batch must still take effect after that delivery.
        boolean pauseRequested = suspendAfterFinish;
        if (pauseRequested) {
            setStatus(Status.SUSPEND);
        } else {
            setWaiting(pendingReason());
        }
        suspendAfterFinish = pauseRequested;
    }

    @Override
    public void serverTick() {
        if (!steamMachine.hasPendingOutput()) {
            super.serverTick();
            return;
        }
        if (!steamMachine.flushPendingOutput(flushRecipe())) {
            if (!isWaiting() && !isSuspend()) {
                setWaiting(pendingReason());
            }
            return;
        }
        onPendingOutputDelivered();
    }

    @Override
    public void updateTickSubscription() {
        if (steamMachine.hasPendingOutput() && steamMachine.isFormed()) {
            // A blocked delivery must keep ticking even while the work-paused flag is set.
            subscription = getMachine().subscribeServerTick(subscription, this::serverTick);
        } else {
            super.updateTickSubscription();
        }
    }

    @Override
    public void handleRecipeWorking() {
        // GTM hard-suspends a multiblock on the fifth consecutive failed power tick (attempts
        // delayed by 0+60+120+180+240 ticks). A steam batch has already paid its inputs, so keep
        // the counter one attempt short of that: the batch keeps backing off and resumes by
        // itself as soon as steam returns. Explicit pauses never reach this counter.
        runAttempt = Math.min(runAttempt, 3);
        super.handleRecipeWorking();
        if (isWorking()) {
            // Power is back; a later shortage starts again from the short delay.
            runAttempt = 0;
            runDelay = 0;
        }
    }

    @Override
    protected ActionResult handleRecipeIO(GTRecipe recipe, IO io) {
        if (io == IO.OUT && outputSuppressed) {
            // The stacks were already handed to the real output handlers from the buffer.
            outputSuppressed = false;
            return ActionResult.SUCCESS;
        }
        return super.handleRecipeIO(recipe, io);
    }

    /**
     * Runs GTM's native finish path with only its redundant output insertion suppressed. This is
     * the only finalizer, so {@code machine.afterWorking()} and the work counters run once.
     */
    private void finishNatively() {
        outputSuppressed = true;
        try {
            super.onRecipeFinish();
        } finally {
            outputSuppressed = false;
        }
    }

    private void onPendingOutputDelivered() {
        if (lastRecipe != null && duration > 0 && progress >= duration) {
            if (isSuspend() && !suspendAfterFinish) {
                // Suspended externally (cover or manual status) while the batch waited: deliver
                // its products, but finalize through the native pause branch so nothing restarts.
                suspendAfterFinish = true;
            }
            finishNatively();
            return;
        }
        // Pending products with no un-finished batch behind them: a legacy save, or a structure
        // change that reset the logic while the buffer was still blocked. Nothing else is owed.
        if (isSuspend() || suspendAfterFinish) return;
        progress = 0;
        duration = 0;
        isActive = false;
        runAttempt = 0;
        runDelay = 0;
        consecutiveRecipes = 0;
        setStatus(Status.IDLE);
        findAndHandleRecipe();
    }

    /**
     * Resolves all normal outputs once. This uses the same {@code RecipeRunner} chance logic and
     * the logic's own chance cache as GTM's regular output insertion, but the results are captured
     * instead of being written to a bus or hatch.
     */
    private void captureCompletedOutputs(GTRecipe recipe) {
        if (recipe.outputs.isEmpty()) return;
        List<ItemStack> items = new ArrayList<>();
        List<FluidStack> fluids = new ArrayList<>();
        OutputCaptureHolder holder = new OutputCaptureHolder(items, fluids);
        RecipeHelper.handleRecipe(holder, recipe, IO.OUT, recipe.outputs, chanceCaches, false, false);
        steamMachine.addPendingOutput(items, fluids);
    }

    private Component pendingReason() {
        return Component.translatable("gtceu.recipe_logic.insufficient_out");
    }

    /**
     * The recipe that identifies the outstanding batch to the delivery handlers. It is only a
     * description: the concrete stacks are already persisted in the controller buffer. After a
     * detach/reset no recipe identity is left, so a valid throwaway identity is supplied instead.
     */
    private GTRecipe flushRecipe() {
        if (lastRecipe != null) return lastRecipe;
        if (flushFallback == null) {
            var recipeType = machine.getRecipeType();
            flushFallback = new GTRecipe(recipeType, recipeType.registryName,
                    Map.of(), Map.of(), Map.of(), Map.of(),
                    Map.of(), Map.of(), Map.of(), Map.of(),
                    List.of(), List.of(), new CompoundTag(), 0, recipeType.getCategory(), -1);
        }
        return flushFallback;
    }

    private static final class OutputCaptureHolder implements IRecipeCapabilityHolder {

        private final Map<IO, List<RecipeHandlerList>> capabilitiesProxy = new EnumMap<>(IO.class);
        private final Map<IO, Map<RecipeCapability<?>, List<IRecipeHandler<?>>>> capabilitiesFlat =
                new EnumMap<>(IO.class);

        private OutputCaptureHolder(List<ItemStack> items, List<FluidStack> fluids) {
            addHandlerList(RecipeHandlerList.of(IO.OUT, new CapturingItemHandler(items)));
            addHandlerList(RecipeHandlerList.of(IO.OUT, new CapturingFluidHandler(fluids)));
        }

        @Override
        public @NotNull Map<IO, List<RecipeHandlerList>> getCapabilitiesProxy() {
            return capabilitiesProxy;
        }

        @Override
        public @NotNull Map<IO, Map<RecipeCapability<?>, List<IRecipeHandler<?>>>> getCapabilitiesFlat() {
            return capabilitiesFlat;
        }
    }

    private static final class CapturingItemHandler implements IRecipeHandler<Ingredient> {

        private final List<ItemStack> sink;

        private CapturingItemHandler(List<ItemStack> sink) {
            this.sink = sink;
        }

        @Override
        public List<Ingredient> handleRecipeInner(IO io, GTRecipe recipe, List<Ingredient> left,
                                                  boolean simulate) {
            if (io != IO.OUT) return left;
            if (simulate) return null;
            for (Ingredient ingredient : left) {
                if (ingredient.isEmpty()) continue;
                ItemStack[] items;
                int amount;
                if (ingredient instanceof IntProviderIngredient provider) {
                    provider.setItemStacks(null);
                    provider.setSampledCount(-1);
                    items = provider.getItems();
                    if (items.length == 0 || items[0].isEmpty()) continue;
                    amount = items[0].getCount();
                } else {
                    items = ingredient.getItems();
                    if (items.length == 0 || items[0].isEmpty()) continue;
                    amount = ingredient instanceof SizedIngredient sized ? sized.getAmount() :
                            items[0].getCount();
                }
                if (amount > 0) sink.add(items[0].copyWithCount(amount));
            }
            return null;
        }

        @Override
        public @NotNull List<Object> getContents() {
            return List.of();
        }

        @Override
        public double getTotalContentAmount() {
            return 0;
        }

        @Override
        public RecipeCapability<Ingredient> getCapability() {
            return ItemRecipeCapability.CAP;
        }
    }

    private static final class CapturingFluidHandler implements IRecipeHandler<FluidIngredient> {

        private final List<FluidStack> sink;

        private CapturingFluidHandler(List<FluidStack> sink) {
            this.sink = sink;
        }

        @Override
        public List<FluidIngredient> handleRecipeInner(IO io, GTRecipe recipe, List<FluidIngredient> left,
                                                       boolean simulate) {
            if (io != IO.OUT) return left;
            if (simulate) return null;
            for (FluidIngredient ingredient : left) {
                if (ingredient.isEmpty()) continue;
                FluidStack[] stacks;
                if (ingredient instanceof IntProviderFluidIngredient provider) {
                    provider.setFluidStacks(null);
                    provider.setSampledCount(-1);
                    stacks = provider.getStacks();
                } else {
                    stacks = ingredient.getStacks();
                }
                if (stacks.length == 0 || stacks[0].isEmpty()) continue;
                sink.add(stacks[0].copy());
            }
            return null;
        }

        @Override
        public @NotNull List<Object> getContents() {
            return List.of();
        }

        @Override
        public double getTotalContentAmount() {
            return 0;
        }

        @Override
        public RecipeCapability<FluidIngredient> getCapability() {
            return FluidRecipeCapability.CAP;
        }
    }
}
