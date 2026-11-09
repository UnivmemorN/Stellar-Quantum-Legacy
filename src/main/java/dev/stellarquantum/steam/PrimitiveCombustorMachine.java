package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * GTSteam 1.9 primitive combustor, the heat source of the early thermal chain.
 *
 * <p>The structure is the source one, kept in the original bottom-to-top row order on GTM's
 * native {@code FactoryBlockPattern.start()} LEFT/UP/FRONT basis:</p>
 * <pre>
 * aisle 1: XXX / CCC / CCC / CCC
 * aisle 2: XXX / C C / C C / CCC
 * aisle 3: XXX / CSC / CCC / CCC
 * </pre>
 * <p>{@code X} is the firebox floor with exactly one native item input bus (solid builds) or
 * one native fluid input hatch (fluid builds), {@code C} is the pressure tank with one to six
 * addon heat output hatches, the inner cells are air and {@code S} is the controller on the
 * front slice. The roof is closed, so the heat output hatches sit above the casing and are
 * designed to feed a receiver placed on top after preheating.</p>
 *
 * <p>Working law, taken verbatim from {@code PrimitiveCombustorRecipeLogic} and
 * {@code MetaTileEntityPrimitiveCombustor}:</p>
 * <ul>
 *     <li>a burn snapshots the throttle-adjusted HU/t and the throttle-adjusted duration at
 *     ignition; a later throttle change only affects the next fuel;</li>
 *     <li>every burning tick adds the nominal HU to the output hatch stores (exact quantities,
 *     no legacy per-hatch average) and warms all output hatches by +1 K (+2 K high pressure)
 *     until the theoretical maximum, clipped by the highest attached hatch maximum
 *     temperature. A full store never pauses burning or warming; unstoreable HU is discarded
 *     by the store clamp;</li>
 *     <li>an idle/disabled controller cools by 1 K per tick while above 293 K;</li>
 *     <li>solid fuel uses the furnace burn time floor-divided by 8 and carries the lower three
 *     bits between fuels; fluid fuel searches the native gas turbine map first and then the
 *     addon 1.9 semi-fluid map, consumes exactly 100 times the recipe amount and derives only
 *     the burn duration from the generator recipe energy.</li>
 * </ul>
 *
 * <p>The actual heat is owned by the output hatch {@link HeatContainer}s; the controller only
 * aggregates them and mirrors the readouts through {@code @DescSynced} fields so a tracking
 * client shows the real temperature and stored HU even before its part attachments are
 * populated.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public final class PrimitiveCombustorMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, IControllable {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            PrimitiveCombustorMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    public static final int MIN_THROTTLE = 1;
    public static final int MAX_THROTTLE = 100;
    public static final int THROTTLE_STEP = 5;
    public static final int ROOM_TEMPERATURE = 293;
    /** Source {@code FLUID_DRAIN_MULTIPLIER}: one recipe amount is consumed 100 times. */
    public static final int FLUID_DRAIN_MULTIPLIER = 100;
    /** Source {@code FLUID_BURNTIME_TO_EU = 800 / FLUID_DRAIN_MULTIPLIER}. */
    private static final int FLUID_BURNTIME_TO_EU = 8;

    private final PrimitiveCombustorProfile profile;

    @Persisted @DescSynced private int throttle = MAX_THROTTLE;
    @Persisted @DescSynced private boolean workingEnabled = true;
    @Persisted @DescSynced private int burnProgress;
    @Persisted @DescSynced private int burnDuration;
    @Persisted @DescSynced private int currentHeatPerTick;
    @Persisted @DescSynced private int excessFuel;
    @Persisted @DescSynced private int excessProjectedHeat;
    @Persisted @DescSynced private boolean burning;
    @Persisted @DescSynced private int syncedTemperature = ROOM_TEMPERATURE;
    @Persisted @DescSynced private long syncedHeatStored;
    @Persisted @DescSynced private long syncedHeatCapacity;

    private HeatBank outputBank = HeatBank.empty();
    private List<HeatHatchMachine> outputHatches = List.of();
    private List<NotifiableItemStackHandler> itemInputs = List.of();
    private List<NotifiableFluidTank> fluidInputs = List.of();
    @Nullable private TickableSubscription tickSubscription;

    public PrimitiveCombustorMachine(IMachineBlockEntity holder, PrimitiveCombustorProfile profile) {
        super(holder);
        this.profile = profile;
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    //////////////////////////////////////
    // ***** Structure ******//
    //////////////////////////////////////

    /**
     * Source structure, rows kept bottom-to-top. The first string of each aisle is the bottom
     * row, the first aisle is the back slice and the last aisle is the front/controller slice,
     * exactly like the native large boiler pattern this source structure derives from.
     */
    static BlockPattern pattern(MultiblockMachineDefinition definition, PrimitiveCombustorProfile profile) {
        TraceabilityPredicate tank = blocks(PrimitiveCombustorBlocks.tankFor(profile).get())
                .or(abilities(ThermalMachines.OUTPUT_HEAT)
                        .setMinGlobalLimited(1)
                        .setMaxGlobalLimited(6)
                        .setPreviewCount(1));
        PartAbility inputAbility = profile.fluidFuel() ? PartAbility.IMPORT_FLUIDS : PartAbility.IMPORT_ITEMS;
        TraceabilityPredicate firebox = blocks(PrimitiveCombustorBlocks.fireboxFor(profile).get())
                .or(abilities(inputAbility).setExactLimit(1).setPreviewCount(1));
        return FactoryBlockPattern.start()
                .aisle("XXX", "CCC", "CCC", "CCC")
                .aisle("XXX", "C C", "C C", "CCC")
                .aisle("XXX", "CSC", "CCC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('X', firebox)
                .where('C', tank)
                .where(' ', Predicates.air())
                .build();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        collectParts();
        refreshSyncedHeat();
        updateRenderStatus();
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        // Detach every part reference and the bank, but keep the burn state: a broken structure
        // must not heat anything, and a reformed one must continue the same fuel.
        this.outputBank = HeatBank.empty();
        this.outputHatches = List.of();
        this.itemInputs = List.of();
        this.fluidInputs = List.of();
        updateRenderStatus();
    }

    /** Collects only the hatches of the profile's input type and the export heat hatches. */
    private void collectParts() {
        List<HeatContainer> containers = new ArrayList<>();
        List<HeatHatchMachine> hatches = new ArrayList<>();
        List<NotifiableItemStackHandler> items = new ArrayList<>();
        List<NotifiableFluidTank> fluids = new ArrayList<>();
        for (IMultiPart part : getParts()) {
            if (part instanceof HeatHatchMachine heat) {
                if (heat.isExport) {
                    hatches.add(heat);
                    containers.add(heat.getHeatContainer());
                }
            } else if (part instanceof ItemBusPartMachine bus) {
                NotifiableItemStackHandler inventory = bus.getInventory();
                if (inventory.getHandlerIO().support(IO.IN)) items.add(inventory);
            } else if (part instanceof FluidHatchPartMachine hatch) {
                if (hatch.tank.getHandlerIO().support(IO.IN)) fluids.add(hatch.tank);
            }
        }
        this.outputHatches = List.copyOf(hatches);
        this.outputBank = new HeatBank(containers);
        this.itemInputs = List.copyOf(items);
        this.fluidInputs = List.copyOf(fluids);
    }

    //////////////////////////////////////
    // ***** Lifecycle ******//
    //////////////////////////////////////

    @Override
    public void onLoad() {
        super.onLoad();
        tickSubscription = subscribeServerTick(tickSubscription, this::tickCombustor);
        updateRenderStatus();
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    //////////////////////////////////////
    // ***** Working ******//
    //////////////////////////////////////

    private void tickCombustor() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        // An unformed controller neither produces nor consumes fuel; the burn state is frozen
        // and survives revalidation.
        if (!isFormed()) {
            updateRenderStatus();
            return;
        }

        boolean advancing = burning && workingEnabled;
        if (!advancing) {
            // Source order: cool before the recipe logic update.
            cool();
            if (!workingEnabled) {
                refreshSyncedHeat();
                updateRenderStatus();
                return;
            }
            if (!tryIgniteFuel()) {
                refreshSyncedHeat();
                updateRenderStatus();
                return;
            }
        } else {
            advanceBurn();
        }
        refreshSyncedHeat();
        updateRenderStatus();
    }

    /**
     * Keeps the machine render state honest without a recipe logic: a burning enabled combustor
     * lights the active front overlay, a disabled burn shows the paused overlay and every other
     * state, including an unformed controller that still remembers its burn, shows the idle one.
     */
    private void updateRenderStatus() {
        var renderState = getRenderState();
        if (!renderState.hasProperty(GTMachineModelProperties.RECIPE_LOGIC_STATUS)) return;
        RecipeLogic.Status status = !isFormed()
                ? RecipeLogic.Status.IDLE
                : burning
                        ? (workingEnabled ? RecipeLogic.Status.WORKING : RecipeLogic.Status.SUSPEND)
                        : RecipeLogic.Status.IDLE;
        if (renderState.getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS) != status) {
            setRenderState(renderState.setValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS, status));
        }
    }

    /** Source warm-up: +1 K per tick, +2 K when high pressure, clipped by the hatch maximum. */
    private void warm() {
        int temperature = getTemperature();
        if (temperature >= profile.maxTemperature()) return;
        int maxOutputTemperature = maxOutputTemperature();
        if (maxOutputTemperature <= 0) return;
        int step = profile.highPressure() ? 2 : 1;
        int target = Math.min(temperature + step, maxOutputTemperature);
        if (target > temperature) setOutputTemperature(target);
    }

    /** Source idle cooling: one kelvin per tick above room temperature. */
    private void cool() {
        int temperature = getTemperature();
        if (temperature > ROOM_TEMPERATURE) setOutputTemperature(temperature - 1);
    }

    private void generateHeatAndWarm() {
        // Source: generated = snapshotHU * max(currentT / theoreticalMaxT, 1) with integer
        // division. The nominal generated amount is not the accepted amount: a full store
        // clamps and discards it, and burning/warming continue regardless.
        int nominal = currentHeatPerTick;
        if (nominal > 0) {
            long factor = Math.max((long) getTemperature() / profile.maxTemperature(), 1L);
            outputBank.changeHeat((long) nominal * factor);
        }
        warm();
    }

    private void advanceBurn() {
        if (burnProgress == Integer.MAX_VALUE) {
            completeBurn();
            return;
        }
        burnProgress++;
        generateHeatAndWarm();
        if (burnProgress > burnDuration) completeBurn();
    }

    private void completeBurn() {
        this.burnProgress = 0;
        this.burnDuration = 0;
        this.currentHeatPerTick = 0;
        this.burning = false;
        markDirty();
    }

    /**
     * Snapshots the burn at ignition; later throttle changes only affect the next fuel. The
     * ignition tick consumes the fuel and sets {@code progress = 1} but produces no HU: the
     * legacy recipe logic generates on the following update, so exactly {@code burnDuration}
     * ticks emit heat.
     */
    private void ignite(long durationTicks) {
        this.currentHeatPerTick = adjustedHeatPerTick();
        this.burnDuration = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, durationTicks));
        this.burnProgress = 1;
        this.burning = true;
        markDirty();
    }

    private boolean tryIgniteFuel() {
        return profile.fluidFuel() ? tryIgniteFluidFuel() : tryIgniteSolidFuel();
    }

    //////////////////////////////////////
    // ***** Solid fuel ******//
    //////////////////////////////////////

    private boolean tryIgniteSolidFuel() {
        for (NotifiableItemStackHandler inventory : itemInputs) {
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                // Source: skip fluid containers (buckets and similar).
                if (FluidUtil.getFluidHandler(stack).isPresent()) continue;
                int fuelBurnTime = ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
                // Source: fuelBurnTime / 8 must be at least one burning tick.
                if (fuelBurnTime / 8 <= 0) continue;

                // Carry the lower three bits of the furnace burn time between fuels.
                this.excessFuel += fuelBurnTime % 8;
                int excessProgress = this.excessFuel / 8;
                this.excessFuel %= 8;

                long rawDuration = (long) profile.runtimeMultiplier() * (fuelBurnTime / 8);
                long duration = excessProgress + adjustBurnTime(rawDuration);
                if (inventory.extractItemInternal(slot, 1, false).isEmpty()) continue;
                ignite(duration);
                return true;
            }
        }
        return false;
    }

    //////////////////////////////////////
    // ***** Fluid fuel ******//
    //////////////////////////////////////

    private boolean tryIgniteFluidFuel() {
        for (NotifiableFluidTank tank : fluidInputs) {
            for (int slot = 0; slot < tank.getTanks(); slot++) {
                FluidStack stack = tank.getFluidInTank(slot);
                if (stack.isEmpty()) continue;
                // Source order: native gas turbine fuels first, then the addon-owned 1.9
                // semi-fluid map (GTM 7.5.3 ships no native semi-fluid generator map).
                if (tryIgniteFluid(tank, stack, GTRecipeTypes.GAS_TURBINE_FUELS, true)) return true;
                if (tryIgniteFluid(tank, stack, IndustrialCombustorFuels.SEMI_FLUID_FUELS, false)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean tryIgniteFluid(NotifiableFluidTank tank, FluidStack stack, GTRecipeType fuelMap,
                                   boolean gasTurbineFuel) {
        GTRecipe recipe = findFuelRecipe(fuelMap, stack);
        if (recipe == null) return false;
        int baseAmount = baseFluidAmount(recipe);
        if (baseAmount <= 0) return false;
        long required = (long) baseAmount * FLUID_DRAIN_MULTIPLIER;
        if (required > Integer.MAX_VALUE || stack.getAmount() < required) return false;

        long outputEU = Math.abs(recipe.getOutputEUt().getTotalEU());
        // Verify the native generator recipe actually carries energy; never fake 1 EU.
        if (outputEU <= 0L) return false;

        FluidStack request = stack.copy();
        request.setAmount((int) required);
        if (tank.drainInternal(request, FluidAction.SIMULATE).getAmount() < required) return false;
        tank.drainInternal(request, FluidAction.EXECUTE);

        long rawDuration = gasTurbineFuel
                ? outputEU * recipe.duration / FLUID_BURNTIME_TO_EU / 2L
                : outputEU * recipe.duration / FLUID_BURNTIME_TO_EU * 2L;
        rawDuration *= profile.runtimeMultiplier();
        long duration = adjustBurnTime(Math.max(1L, rawDuration));
        ignite(duration);
        return true;
    }

    @Nullable
    private static GTRecipe findFuelRecipe(GTRecipeType fuelMap, FluidStack stack) {
        Map<RecipeCapability<?>, List<Object>> lookup = Collections.singletonMap(
                FluidRecipeCapability.CAP, Collections.singletonList((Object) stack.copy()));
        return fuelMap.db().find(lookup, recipe -> {
            if (recipe.getOutputEUt().getTotalEU() <= 0L) return false;
            List<Content> contents = recipe.getInputContents(FluidRecipeCapability.CAP);
            if (contents.isEmpty()) return false;
            // Native ingredient matching keeps the fluid's NBT intact.
            return contents.get(0).content instanceof FluidIngredient ingredient && ingredient.test(stack);
        });
    }

    private static int baseFluidAmount(GTRecipe recipe) {
        List<Content> contents = recipe.getInputContents(FluidRecipeCapability.CAP);
        if (contents.isEmpty()) return 0;
        if (!(contents.get(0).content instanceof FluidIngredient ingredient) || ingredient.isEmpty()) return 0;
        FluidStack[] stacks = ingredient.getStacks();
        return stacks.length == 0 ? 0 : stacks[0].getAmount();
    }

    //////////////////////////////////////
    // ***** Throttle arithmetic ******//
    //////////////////////////////////////

    /** Source output: {@code max(25, nominal * throttle / 100)} integer HU/t. */
    private int adjustedHeatPerTick() {
        long raw = (long) profile.heatPerTick() * throttle / MAX_THROTTLE;
        return (int) Math.max(25L, raw);
    }

    /**
     * Source duration adjustment: keeps the total HU constant, floors, and carries the integer
     * remainder into the next fuel. All arithmetic is done in long; the int saturation happens
     * only at the final burn-duration boundary.
     */
    private long adjustBurnTime(long rawDuration) {
        int output = adjustedHeatPerTick();
        long nominal = profile.heatPerTick();
        long scaled = rawDuration * nominal;
        long adjusted = scaled / output;
        long remainder = scaled - adjusted * output;
        long carry = (long) excessProjectedHeat + remainder;
        adjusted += carry / output;
        this.excessProjectedHeat = (int) (carry % output);
        return Math.min(adjusted, Integer.MAX_VALUE);
    }

    //////////////////////////////////////
    // ***** Heat store access ******//
    //////////////////////////////////////

    /** Maximum temperature of the attached output heat hatches (0 when none is attached). */
    public int maxOutputTemperature() {
        int max = 0;
        for (HeatContainer container : outputBank.getContainers()) {
            max = Math.max(max, container.getMaxTemperature());
        }
        return max;
    }

    /** Sets every attached output hatch to the same temperature (legacy {@code setTemp}). */
    private void setOutputTemperature(int kelvin) {
        for (HeatContainer container : outputBank.getContainers()) {
            container.setTemperature(kelvin);
        }
    }

    private void refreshSyncedHeat() {
        this.syncedTemperature = outputBank.getTemperature();
        this.syncedHeatStored = outputBank.getHeatStored();
        this.syncedHeatCapacity = outputBank.getHeatCapacity();
    }

    public PrimitiveCombustorProfile getProfile() {
        return profile;
    }

    public int getThrottle() {
        return throttle;
    }

    public void setThrottle(int amount) {
        this.throttle = Mth.clamp(amount, MIN_THROTTLE, MAX_THROTTLE);
        markDirty();
    }

    public int getBurnProgress() {
        return burnProgress;
    }

    public int getBurnDuration() {
        return burnDuration;
    }

    /** The nominal HU/t: the snapshot while burning, the configured value while idle. */
    public int getCurrentHeatPerTick() {
        return burning ? currentHeatPerTick : adjustedHeatPerTick();
    }

    /** Temperature as seen by a client: the synced mirror keeps transient bank gaps accurate. */
    public int getTemperature() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedTemperature;
        return outputBank.getTemperature();
    }

    public long getHeatStored() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedHeatStored;
        return outputBank.getHeatStored();
    }

    public long getHeatCapacity() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedHeatCapacity;
        return outputBank.getHeatCapacity();
    }

    public HeatBank getHeatBank() {
        return outputBank;
    }

    public List<HeatHatchMachine> getOutputHatches() {
        return outputHatches;
    }

    public boolean isBurning() {
        return burning;
    }

    public int getExcessFuel() {
        return excessFuel;
    }

    public int getExcessProjectedHeat() {
        return excessProjectedHeat;
    }

    @Override
    public boolean isWorkingEnabled() {
        return workingEnabled;
    }

    @Override
    public void setWorkingEnabled(boolean workingAllowed) {
        this.workingEnabled = workingAllowed;
        updateRenderStatus();
        markDirty();
    }

    //////////////////////////////////////
    // ***** GUI ******//
    //////////////////////////////////////

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.invalid"));
            return;
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.heat_output",
                getCurrentHeatPerTick()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.temperature",
                getTemperature(), profile.maxTemperature()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.heat_bank",
                getHeatStored(), getHeatCapacity()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.burn",
                Math.min(burnProgress, burnDuration), burnDuration));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.throttle",
                throttle));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.status",
                Component.translatable(burning
                        ? "stellar_quantum_steam.machine.primitive_combustor.status.burning"
                        : "stellar_quantum_steam.machine.primitive_combustor.status.idle"))
                .withStyle(burning ? ChatFormatting.GREEN : ChatFormatting.YELLOW));

        MutableComponent throttleButtons = Component.translatable(
                "stellar_quantum_steam.machine.primitive_combustor.throttle_modify");
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(Component.literal("[-]"), "throttle_down"));
        throttleButtons.append(" ");
        throttleButtons.append(ComponentPanelWidget.withButton(Component.literal("[+]"), "throttle_up"));
        textList.add(throttleButtons);
        textList.add(ComponentPanelWidget.withButton(
                Component.translatable(workingEnabled
                        ? "stellar_quantum_steam.machine.primitive_combustor.status.enabled"
                        : "stellar_quantum_steam.machine.primitive_combustor.status.disabled"),
                "toggle_working"));
    }

    @Override
    public void handleDisplayClick(String componentData, ClickData clickData) {
        if (clickData.isRemote) return;
        switch (componentData) {
            case "throttle_down" -> setThrottle(throttle - THROTTLE_STEP);
            case "throttle_up" -> setThrottle(throttle + THROTTLE_STEP);
            case "toggle_working" -> setWorkingEnabled(!workingEnabled);
            default -> {
            }
        }
    }
}
