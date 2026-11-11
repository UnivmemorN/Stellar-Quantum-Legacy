package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.IControllable;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IEnvironmentalHazardEmitter;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMufflerMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockState;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.lowdragmc.lowdraglib.gui.util.ClickData;
import com.lowdragmc.lowdraglib.gui.widget.ComponentPanelWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatMath;
import net.minecraft.ChatFormatting;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
import static com.gregtechceu.gtceu.api.pattern.Predicates.air;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;
import static com.gregtechceu.gtceu.api.pattern.Predicates.controller;
import static com.gregtechceu.gtceu.api.pattern.Predicates.custom;

/**
 * GTSteam 1.9 industrial heat generators: the four large metal combustors and the two fuel
 * engines (combustion / extreme combustion), ported from {@code MetaTileEntityLargeCombustor}
 * and {@code MetaTileEntityCombustionCombustor}.
 *
 * <p>No recipe map, energy or recipe logic is involved: a server tick drives the source burn law
 * directly, like {@link PrimitiveCombustorMachine}. The large combustors burn the native gas
 * turbine map first, then the addon semi-fluid map, then solid furnace fuel; the fuel engines
 * burn only the native combustion generator map.</p>
 *
 * <p>Published behavior: an ignition consumes 100x the recipe amount of fluid; output is
 * {@code max(25, nominalHU/t * throttle / 100)} with the throttle latched at ignition (20..100);
 * generated heat is split by the number of output hatches, burning warms +4 K/t (+6 K/t extreme),
 * idling cools 1 K/t and the paid burn survives a break and reform. Large shells are 5x6x3 (and
 * scorch the block behind the front face), engine shells 9x3x3 with five mufflers where only the
 * first gates progress, sampled on the muffler's own 20-tick clock and copied into the controller
 * gate every 20 controller ticks, and a heat hatch is optional; every active combustor emits its
 * source environmental hazard.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public final class IndustrialCombustorMachine extends MultiblockControllerMachine
        implements IDisplayUIMachine, IControllable, IEnvironmentalHazardEmitter {

    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            IndustrialCombustorMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

    /** Source UI throttle floor: the slider and text field clamp to 20 %. */
    public static final int MIN_THROTTLE = 20;
    /** Source UI throttle ceiling. */
    public static final int MAX_THROTTLE = 100;
    /** Source display control step. */
    public static final int THROTTLE_STEP = 5;
    /** Source idle/empty temperature ({@code orElse(293)}). */
    public static final int ROOM_TEMPERATURE = HeatMath.ROOM_TEMPERATURE;
    /** Source {@code FLUID_DRAIN_MULTIPLIER}: one recipe amount is consumed 100 times. */
    public static final int FLUID_DRAIN_MULTIPLIER = 100;
    /** Source {@code FLUID_BURNTIME_TO_EU = 800 / FLUID_DRAIN_MULTIPLIER}. */
    private static final int FLUID_BURNTIME_TO_EU = 8;
    /** Source {@code getCurrentTemp() + 4} warm-up for the large combustors and the engine. */
    private static final int WARMUP_PER_TICK = 4;
    /** Source {@code getCurrentTemp() + 6} warm-up for the extreme combustion engine. */
    private static final int EXTREME_WARMUP_PER_TICK = 6;
    /** Source {@code setLastTickHeat(0)}. */
    private static final int NO_HEAT = 0;
    /** Source {@code DamageSource.LAVA}, 3.0 F. */
    private static final float SCORCH_DAMAGE = 3.0F;
    /** Source snow break period ({@code getOffsetTimer() % 10 == 0}). */
    private static final int SNOW_BREAK_PERIOD = 10;
    /** Source pollution period: one hazard operation every second while active. */
    private static final int HAZARD_PERIOD = 20;
    /** Source poll cadence for the muffler face cache and the controller progress gate. */
    private static final int MUFFLER_SAMPLE_PERIOD = 20;

    private final IndustrialCombustorProfile profile;

    @Persisted
    @DescSynced
    private int throttle = MAX_THROTTLE;
    @Persisted
    @DescSynced
    private boolean workingEnabled = true;
    @Persisted
    @DescSynced
    private boolean burning;
    @Persisted
    @DescSynced
    private int burnProgress;
    @Persisted
    @DescSynced
    private int burnDuration;
    @Persisted
    @DescSynced
    private int currentHeatPerTick;
    @Persisted
    @DescSynced
    private int excessFuel;
    @Persisted
    @DescSynced
    private int excessProjectedHeat;

    /** HU/t actually delivered on the last server tick; exactly the source readout. */
    @DescSynced
    private int lastTickHeat;

    // Client-visible mirrors of the part-owned shared bank, so a tracking client sees real values
    // even before its part attachments are populated.
    @DescSynced
    private int syncedTemperature = ROOM_TEMPERATURE;
    @DescSynced
    private long syncedHeatStored;
    @DescSynced
    private long syncedHeatCapacity;
    /** Client-visible cached first-muffler gate (fuel engines only). */
    @DescSynced
    private boolean mufflerBlocked;

    /**
     * Cached first-muffler face result (source {@code MetaTileEntityMufflerHatch.frontFaceFree}),
     * sampled only on the muffler's own 20-tick clock. Transient on purpose: a reloaded or re-formed
     * controller must never inherit a previous muffler's cached face, and the source field also
     * starts {@code false}.
     */
    private boolean mufflerFaceFree;

    /**
     * Cached progress gate (source {@code AbstractRecipeLogic.canRecipeProgress}), sampled on the
     * controller's own 20-tick clock from {@link #mufflerFaceFree} and saved with the controller
     * exactly like the source. True means the paid burn may advance; false freezes it and cools.
     */
    @Persisted
    private boolean canRecipeProgress = true;

    private HeatBank outputBank = HeatBank.empty();
    private List<HeatHatchMachine> outputHatches = List.of();
    private List<IMufflerMachine> mufflerHatches = List.of();
    private List<NotifiableItemStackHandler> itemInputs = List.of();
    private List<NotifiableFluidTank> fluidInputs = List.of();
    /**
     * Transient readiness latch, deliberately never persisted or synced: true only after the real
     * parts of a genuinely formed shell are attached. GTM persists the formed flag but not the part
     * list, so a newly loaded controller can already report {@link #isFormed()} while every part is
     * still detached; no paid tick may be spent on that detached state.
     */
    private boolean partsReady;
    @Nullable
    private TickableSubscription tickSubscription;

    public IndustrialCombustorMachine(IMachineBlockEntity holder, IndustrialCombustorProfile profile) {
        super(holder);
        this.profile = profile;
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    /** Registration entry point: dispatches to the large or the fuel-engine shape. */
    public static BlockPattern pattern(MultiblockMachineDefinition definition,
                                       IndustrialCombustorProfile profile) {
        Block controllerBlock = definition.getBlock();
        return profile.fuelEngine()
                ? fuelEnginePattern(controllerBlock, profile)
                : largeCombustorPattern(controllerBlock, profile);
    }

    /**
     * Source {@code MetaTileEntityLargeCombustor} shape: 5x6x3, firebox floor, pipe interior,
     * casing walls and casing slots that host the fluid/item inputs and 1..6 output heat hatches.
     */
    private static BlockPattern largeCombustorPattern(Block controllerBlock,
                                                      IndustrialCombustorProfile profile) {
        TraceabilityPredicate casingOrPort = blocks(profile.casing())
                .or(abilities(PartAbility.IMPORT_FLUIDS)
                        .setMinGlobalLimited(1)
                        .setMaxGlobalLimited(2)
                        .setPreviewCount(1))
                .or(abilities(PartAbility.IMPORT_ITEMS)
                        .setMinGlobalLimited(1)
                        .setMaxGlobalLimited(2)
                        .setPreviewCount(1))
                .or(abilities(ThermalMachines.OUTPUT_HEAT)
                        .setMinGlobalLimited(1)
                        .setMaxGlobalLimited(6)
                        .setPreviewCount(1));
        return FactoryBlockPattern.start()
                .aisle("XXXXX", "CCCCC", " CCC ", "   C ", "   C ", "   C ")
                .aisle("XCCCX", "CPPPC", "P  &P", "PPC C", "  C C", "  C C")
                .aisle("XXXXX", "CCCSC", " CCC ", "   C ", "   C ", "   C ")
                .where('S', controller(blocks(controllerBlock)))
                .where('X', blocks(profile.firebox()))
                .where('P', blocks(profile.pipe()))
                .where('C', casingOrPort)
                // Source {@code chain(air(), SNOW_PREDICATE)}: the scorch cell may hold snow,
                // which GTUtil.tryBreakSnow then removes while the structure stays formed.
                .where('&', air().or(custom(state -> GTUtil.isBlockSnow(state.getBlockState()), null)))
                .where(' ', air())
                .build();
    }

    /**
     * Source {@code MetaTileEntityCombustionCombustor} shape: 9x3x3, engine block with firebox
     * and intake casing rows, fluid inputs and heat outputs on the casing walls, and a muffler
     * row on the top slice.
     */
    private static BlockPattern fuelEnginePattern(Block controllerBlock,
                                                  IndustrialCombustorProfile profile) {
        // The source chains the casing and the ability without a minimum, so the engine may form
        // with zero output hatches (and every aggregate readout stays empty-safe) or with no
        // fluid input (it simply never ignites).
        TraceabilityPredicate casingOrHeat = blocks(profile.casing())
                .or(abilities(ThermalMachines.OUTPUT_HEAT)
                        .setMaxGlobalLimited(5)
                        .setPreviewCount(1));
        TraceabilityPredicate casingOrFluid = blocks(profile.casing())
                .or(abilities(PartAbility.IMPORT_FLUIDS)
                        .setMaxGlobalLimited(5)
                        .setPreviewCount(1));
        return FactoryBlockPattern.start()
                .aisle("CCCFFFFFC", "CCCOOOOOC", "CCCAAAAAC")
                .aisle("CCCCCCCCC", "CPPPPPPCC", "CCCMMMMMC")
                .aisle("CCCFFFFFC", "CSCIIIIIC", "CCCAAAAAC")
                .where('S', controller(blocks(controllerBlock)))
                .where('C', blocks(profile.casing()))
                .where('F', blocks(profile.firebox()))
                .where('P', blocks(profile.pipe()))
                .where('A', blocks(profile.intake()))
                .where('M', abilities(PartAbility.MUFFLER).setPreviewCount(1))
                .where('O', casingOrHeat)
                .where('I', casingOrFluid)
                .build();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        collectParts();
        // super.onStructureFormed() reattached the real parts from the structure match: this is the
        // one authoritative attachment point, so the paid burn may advance again.
        this.partsReady = true;
        this.throttle = Mth.clamp(throttle, MIN_THROTTLE, MAX_THROTTLE);
        sampleMufflerObstruction();
        refreshSyncedHeat();
        updateRenderStatus();
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        detachParts();
        updateRenderStatus();
    }

    @Override
    public void onPartUnload() {
        super.onPartUnload();
        // A part left the world while this controller is still loaded. The native scan will either
        // reform the shell (reattaching every part) or invalidate it; until then no stale container
        // reference may be used.
        detachParts();
        updateRenderStatus();
    }

    /**
     * Detaches every part reference and the bank, but keeps the paid burn state: a broken, unloaded
     * or still-scanning structure must never heat anything, and a reformed one continues the same
     * fuel without consuming a second one. This mirrors PrimitiveCombustorMachine's compatibility
     * choice. {@code partsReady} is cleared, so the next tick freezes the burn until a real
     * structure pass attaches the parts again.
     */
    private void detachParts() {
        this.outputBank = HeatBank.empty();
        this.outputHatches = List.of();
        this.mufflerHatches = List.of();
        this.mufflerBlocked = false;
        // The face cache belongs to the muffler part, not to this controller: drop it so a re-formed
        // shell or a reload can never start from another muffler's cached face.
        this.mufflerFaceFree = false;
        this.itemInputs = List.of();
        this.fluidInputs = List.of();
        this.lastTickHeat = NO_HEAT;
        this.partsReady = false;
        refreshSyncedHeat();
    }

    /**
     * Collects the real part handlers: export heat hatches, mufflers, item buses and fluid input
     * hatches. The muffler list follows the part registration order, so index 0 is the source
     * {@code getAbilities(MUFFLER_HATCH).get(0)} gate.
     */
    private void collectParts() {
        List<HeatContainer> containers = new ArrayList<>();
        List<HeatHatchMachine> hatches = new ArrayList<>();
        List<IMufflerMachine> mufflers = new ArrayList<>();
        List<NotifiableItemStackHandler> items = new ArrayList<>();
        List<NotifiableFluidTank> fluids = new ArrayList<>();
        for (IMultiPart part : getParts()) {
            if (part instanceof HeatHatchMachine heat) {
                if (heat.isExport) {
                    hatches.add(heat);
                    containers.add(heat.getHeatContainer());
                }
            } else if (part instanceof IMufflerMachine muffler) {
                mufflers.add(muffler);
            } else if (part instanceof ItemBusPartMachine bus) {
                NotifiableItemStackHandler inventory = bus.getInventory();
                if (inventory.getHandlerIO().support(IO.IN)) items.add(inventory);
            } else if (part instanceof FluidHatchPartMachine hatch) {
                if (hatch.tank.getHandlerIO().support(IO.IN)) fluids.add(hatch.tank);
            }
        }
        this.outputHatches = List.copyOf(hatches);
        this.outputBank = new HeatBank(containers);
        this.mufflerHatches = List.copyOf(mufflers);
        // A freshly attached part list starts with no cached face, like the source muffler that
        // initializes {@code frontFaceFree = false} and only then samples it on its own clock.
        this.mufflerFaceFree = false;
        this.itemInputs = List.copyOf(items);
        this.fluidInputs = List.copyOf(fluids);
    }

    /**
     * Attaches the real parts when the native controller already resolved them without a
     * {@link #onStructureFormed()} pass: a restore can lazily re-list the recorded part positions
     * and only then hand the parts over from {@code getParts()}. The recorded position count is the
     * completeness guard, so a still-partial list keeps the controller frozen instead of banking a
     * partial structure. A last check that failed for another reason (an unloaded part chunk or a
     * broken shell) also keeps the controller frozen: only a real structure pass may reattach then.
     * Returns true when the machine may spend paid ticks again.
     */
    private boolean tryReattachParts() {
        List<IMultiPart> parts = getParts();
        if (parts.isEmpty()) return false;
        if (getPartPositions().length > parts.size()) return false;
        MultiblockState state = getMultiblockState();
        if (state.error != null && state.error != MultiblockState.UNINIT_ERROR) return false;
        collectParts();
        this.partsReady = true;
        return true;
    }

    /** True once the real parts of a genuinely formed shell are attached and paid ticks may run. */
    public boolean isPartsReady() {
        return partsReady;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.throttle = Mth.clamp(throttle, MIN_THROTTLE, MAX_THROTTLE);
        // A persisted burn must be self-consistent after a hand-edited or downgraded save: it
        // needs a positive duration, a progress in 1..duration and a latched HU/t.
        if (burnDuration <= 0 || burnProgress <= 0 || currentHeatPerTick <= 0) {
            this.burnDuration = 0;
            this.burnProgress = 0;
            this.currentHeatPerTick = 0;
            this.burning = false;
        } else {
            this.burnProgress = Math.min(burnProgress, burnDuration);
            this.burning = true;
        }
        // A restore hydrates the formed flag before any native structure scan runs. If the native
        // part list is already resolved (a restore may hand it over from the recorded positions),
        // attach it before the first tick so the paid burn resumes immediately.
        if (isFormed() && !isRemote()) tryReattachParts();
        tickSubscription = subscribeServerTick(tickSubscription, this::tickCombustor);
        refreshSyncedHeat();
        updateRenderStatus();
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        // A render update here would ask GTM to load the chunk being removed.
        // onLoad refreshes the controller before it resumes ticking.
        detachParts();
        super.onUnload();
    }

    private void tickCombustor() {
        Level level = getLevel();
        if (level == null || level.isClientSide) return;
        // "Heat produced on the last tick" is a per-tick observation, not a latch: a tick that
        // neither burns nor re-ignites reports zero, exactly like the source cooling branch.
        this.lastTickHeat = NO_HEAT;

        // An unformed controller neither produces nor consumes fuel; the burn state is frozen and
        // survives revalidation (the parts, and therefore all temperature, are detached).
        if (!isFormed()) {
            this.mufflerBlocked = false;
            updateRenderStatus();
            return;
        }

        // The formed flag is persisted while the part list is not, so a reloaded controller reports
        // isFormed() before its real parts (and the shared bank) are reattached. Never advance,
        // ignite, warm or cool on that detached state: an empty bank must not consume a paid tick,
        // and the native async structure scan is what reattaches the parts. This deliberately does
        // not ask for a nonempty heat hatch list, because a 1.9 fuel engine may form without one.
        if (!partsReady) {
            tryReattachParts();
            if (!partsReady) {
                this.mufflerBlocked = false;
                refreshSyncedHeat();
                updateRenderStatus();
                return;
            }
        }

        // Cached two-clock first-muffler gate for the fuel engines. The large family and a detached
        // controller short-circuit without touching the level.
        boolean obstructed = sampleMufflerObstruction();

        // Upstream per-tick pre-update cooling: a burning enabled fuel engine cools when the cached
        // first muffler FACE is obstructed, never from the controller-clock {@code canRecipeProgress}
        // copy that pays for progress. The two 20t clocks can disagree inside the sample interval,
        // so one tick can cool (obstructed face cache) and also warm (stale open progress gate), or
        // neither cool nor warm (free face cache with a still-closed gate). Large profiles keep the
        // source cooling rule: only idle or disabled.
        if (!burning || !workingEnabled || (profile.fuelEngine() && !mufflerFaceFree)) {
            cool();
        }
        if (!workingEnabled) {
            refreshSyncedHeat();
            updateRenderStatus();
            return;
        }
        if (burning) {
            // A closed cached gate only freezes the pending burn so reopening resumes it.
            if (!obstructed) advanceBurn();
        } else {
            // Source {@code progressTime == 0 && shouldSearchForRecipes()}: while idle and enabled
            // the next fuel is searched unconditionally, even with the muffler gate closed. The
            // prepaid ignition must not be silently refused; only later fuels need a paid burn.
            if (!tryIgniteFuel()) {
                refreshSyncedHeat();
                updateRenderStatus();
                return;
            }
        }

        if (isActive()) {
            applySideEffects();
            emitEnvironmentalHazard();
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
                : mufflerBlocked
                        ? RecipeLogic.Status.SUSPEND
                        : burning
                                ? (workingEnabled ? RecipeLogic.Status.WORKING : RecipeLogic.Status.SUSPEND)
                                : RecipeLogic.Status.IDLE;
        if (renderState.getValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS) != status) {
            setRenderState(renderState.setValue(GTMachineModelProperties.RECIPE_LOGIC_STATUS, status));
        }
    }

    /**
     * Source {@code updateRecipeProgress}: generate and warm, then advance. Completion runs the
     * next fuel search in the same tick (source {@code progressTime == 0} branch of
     * {@code AbstractRecipeLogic.update()}), so consecutive fuels do not idle.
     */
    private void advanceBurn() {
        if (burnProgress == Integer.MAX_VALUE) {
            completeBurn(true);
            return;
        }
        burnProgress++;
        generateHeatAndWarm();
        if (burnProgress > burnDuration) {
            completeBurn(true);
        }
    }

    private void completeBurn(boolean searchNextFuel) {
        this.burnProgress = 0;
        this.burnDuration = 0;
        this.currentHeatPerTick = 0;
        this.burning = false;
        if (searchNextFuel && workingEnabled) {
            tryIgniteFuel();
        }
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

    /**
     * Source dispatch: the large combustor tries fluid fuel first and solid fuel last; the fuel
     * engine only knows fluid fuel.
     */
    private boolean tryIgniteFuel() {
        return profile.fuelEngine() ? tryIgniteFluidFuel() : tryIgniteFluidFuel() || tryIgniteSolidFuel();
    }

    private void generateHeatAndWarm() {
        int nominal = currentHeatPerTick;
        if (nominal > 0) {
            long factor = Math.max((long) currentTemperature() / profile.maxTemperature(), 1L);
            long generated = nominal * factor;
            distributeGeneratedHeat(generated);
            this.lastTickHeat = (int) Math.min(Integer.MAX_VALUE, generated);
        }
        warm();
    }

    /**
     * Source 1.9 {@code changeHeat}: integer average per output hatch, applied once to each. A
     * saturated hatch loses its share; nothing is redistributed to the other hatches. An empty
     * output list is safe, and {@code lastTickHeat} still reports the nominal generated value.
     */
    private void distributeGeneratedHeat(long generated) {
        int hatchCount = outputHatches.size();
        if (generated <= 0L || hatchCount == 0) return;
        long share = generated / hatchCount;
        if (share <= 0L) return;
        for (HeatHatchMachine hatch : outputHatches) {
            hatch.getHeatContainer().changeHeat(share);
        }
    }

    /**
     * Source warm-up: {@code +4 K/t}, or {@code +6 K/t} for the extreme engine, only while the
     * pre-tick temperature is below the profile's theoretical maximum. The last step is clipped
     * only by the highest attached hatch maximum, so the temperature may come to rest up to one
     * warm-up step above the profile ceiling (the source tests before warming); a hatch rated
     * below the profile clips it first.
     */
    private void warm() {
        if (outputBank.isEmpty()) return;
        int temperature = currentTemperature();
        if (temperature >= profile.maxTemperature()) return;
        int maxOutputTemperature = maxOutputTemperature();
        if (maxOutputTemperature <= 0) return;
        int target = Math.min(temperature + warmupPerTick(), maxOutputTemperature);
        if (target > temperature) setOutputTemperature(target);
    }

    /** Source idle cooling: one kelvin per tick above room temperature. */
    private void cool() {
        if (outputBank.isEmpty()) return;
        int temperature = currentTemperature();
        if (temperature > ROOM_TEMPERATURE) setOutputTemperature(temperature - 1);
    }

    /**
     * Legacy two separate 20-tick sampler clocks for the two fuel engines. The first registered
     * muffler samples its own front face only on {@code muffler.self().getOffsetTimer() % 20 == 0}
     * (source {@code MetaTileEntityMufflerHatch.update}), and the controller copies that cached
     * value into {@link #canRecipeProgress} only on {@code getOffsetTimer() % 20 == 0} (source
     * {@code AbstractRecipeLogic.update}). The face is therefore never queried per tick. In 1.9
     * {@code AbstractRecipeLogic.update} calls {@code canProgressRecipe} from inside
     * {@code shouldWorking()} (which returns {@code workingEnabled}), so the controller copy is
     * gated on {@code workingEnabled}, while the first muffler part still samples its own face
     * independently while the controller is disabled. A snow layer is passable (1.9 semantics) and
     * is broken while the engine is active. The four large combustors have no muffler rule and
     * short-circuit without touching the level.
     *
     * @return true when the cached gate currently forbids burn progress
     */
    private boolean sampleMufflerObstruction() {
        if (!profile.fuelEngine() || mufflerHatches.isEmpty()) {
            this.mufflerFaceFree = false;
            this.canRecipeProgress = true;
            this.mufflerBlocked = false;
            return false;
        }
        Level level = getLevel();
        if (level == null || level.isClientSide) return mufflerBlocked;

        IMufflerMachine first = mufflerHatches.get(0);
        var muffler = first.self();
        // Clock 1: the muffler part refreshes its own face cache every 20 of its ticks.
        if (muffler.getOffsetTimer() % MUFFLER_SAMPLE_PERIOD == 0) {
            BlockPos front = muffler.getPos().relative(muffler.getFrontFacing());
            BlockState state = level.getBlockState(front);
            boolean free = first.isFrontFaceFree();
            if (!free && GTUtil.isBlockSnow(state)) {
                // 1.9 passable-snow rule: snow never obstructs, and an active engine clears it.
                if (isActive()) GTUtil.tryBreakSnow(level, front, state, true);
                free = true;
            }
            this.mufflerFaceFree = free;
        }
        // Clock 2: the controller copies the cached face into its own progress gate every 20 ticks.
        if (workingEnabled && getOffsetTimer() % MUFFLER_SAMPLE_PERIOD == 0) {
            this.canRecipeProgress = this.mufflerFaceFree;
        }
        this.mufflerBlocked = !canRecipeProgress;
        return mufflerBlocked;
    }

    /** Source pollution cadence: one operation every 20 active ticks. */
    private void emitEnvironmentalHazard() {
        if (getOffsetTimer() % HAZARD_PERIOD == 0) spreadEnvironmentalHazard();
    }

    /**
     * Source pollution strength per operation: 0.01 / 0.012 / 0.015 / 0.02 for the four large
     * combustors and 0.02 / 0.03 for the regular / extreme fuel engines. The native
     * {@link #spreadEnvironmentalHazard()} helper applies GTM's environmental-hazard config gate.
     */
    @Override
    public float getHazardStrengthPerOperation() {
        if (profile.fuelEngine()) {
            return profile.extreme() ? 0.03F : 0.02F;
        }
        return switch (profile) {
            case BRONZE -> 0.01F;
            case STEEL -> 0.012F;
            case TITANIUM -> 0.015F;
            case TUNGSTENSTEEL -> 0.02F;
            default -> 0.0F;
        };
    }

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

                long boosted = runtimeBoost(fuelBurnTime / 8);
                long duration = excessProgress + adjustBurnTime(boosted);
                if (inventory.extractItemInternal(slot, 1, false).isEmpty()) continue;
                ignite(duration);
                return true;
            }
        }
        return false;
    }

    private boolean tryIgniteFluidFuel() {
        for (NotifiableFluidTank tank : fluidInputs) {
            for (int slot = 0; slot < tank.getTanks(); slot++) {
                FluidStack stack = tank.getFluidInTank(slot);
                if (stack.isEmpty()) continue;
                if (profile.fuelEngine()) {
                    // Source CombustionCombustorRecipeLogic: the native combustion generator
                    // (diesel) map only.
                    if (tryIgniteFluid(tank, stack, GTRecipeTypes.COMBUSTION_GENERATOR_FUELS, 1L, 2L)) {
                        return true;
                    }
                } else {
                    // Source LargeCombustorRecipeLogic order: gas turbine fuel, then the 1.9
                    // semi-fluid map, now addon-owned because GTM 7.5.3 has no 32 EU/t map.
                    if (tryIgniteFluid(tank, stack, GTRecipeTypes.GAS_TURBINE_FUELS, 1L, 2L)) return true;
                    if (tryIgniteFluid(tank, stack, IndustrialCombustorFuels.SEMI_FLUID_FUELS, 2L, 1L)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Source {@code trySearchNewRecipe} fluid branch for one fuel map. {@code multiplier} and
     * {@code divisor} encode the source's {@code / 2} (turbine and engine) versus {@code * 2}
     * (addon semi-fluid map) burn-time conversion.
     */
    private boolean tryIgniteFluid(NotifiableFluidTank tank, FluidStack stack, GTRecipeType fuelMap,
                                   long multiplier, long divisor) {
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

        long rawDuration = outputEU * recipe.duration / FLUID_BURNTIME_TO_EU * multiplier / divisor;
        // Source order: boost first, then the source's max(1, ...) floor before the throttle
        // stretch. A native recipe that rounds down to zero ticks becomes one tick, not two.
        long boosted = runtimeBoost(rawDuration);
        long duration = adjustBurnTime(Math.max(1L, boosted));
        ignite(duration);
        return true;
    }

    /**
     * The source-path lookup shared by {@link #tryIgniteFluid} and the regression tests: one
     * positive-energy recipe from {@code fuelMap} whose fluid input matches {@code stack}.
     */
    @Nullable
    public static GTRecipe findFuelRecipe(GTRecipeType fuelMap, FluidStack stack) {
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

    /** Source {@code runtimeBoost}, saturated instead of overflowing past the int argument. */
    private long runtimeBoost(long rawTicks) {
        if (rawTicks <= 0L) return 0L;
        int argument = (int) Math.min(rawTicks, Integer.MAX_VALUE);
        int boosted = profile.runtimeBoost(argument);
        return boosted > 0 ? boosted : argument;
    }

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

    /**
     * Source {@code damageEntitiesAndBreakSnow}: while a large combustor is active, every living
     * entity in the block behind the front face takes 3 lava damage, and every 10 ticks snow
     * there is broken. The fuel engines have no such effect in the source.
     */
    private void applySideEffects() {
        if (profile.fuelEngine()) return;
        Level level = getLevel();
        if (level == null) return;
        BlockPos front = getPos().relative(getFrontFacing().getOpposite());
        AABB scorchBox = new AABB(front.getX(), front.getY(), front.getZ(),
                front.getX() + 1, front.getY() + 1, front.getZ() + 1);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, scorchBox)) {
            entity.hurt(level.damageSources().lava(), SCORCH_DAMAGE);
        }
        if (getOffsetTimer() % SNOW_BREAK_PERIOD == 0) {
            BlockState state = level.getBlockState(front);
            GTUtil.tryBreakSnow(level, front, state, true);
        }
    }

    /** The profile this controller was constructed with. */
    public IndustrialCombustorProfile getProfile() {
        return profile;
    }

    /** Source {@code getCurrentTemp()}: the hottest attached hatch, room temperature when cold. */
    public int currentTemperature() {
        Level level = getLevel();
        if (level != null && level.isClientSide) return syncedTemperature;
        return outputBank.getTemperature();
    }

    /** HU/t actually delivered on the last server tick (0 while not burning). */
    public int lastTickHeat() {
        return lastTickHeat;
    }

    /**
     * Ticks of heat output still scheduled by the current fuel, including the ignition tick's
     * pending share: a freshly ignited fuel reports its whole {@link #getBurnDuration()} and the
     * value reaches zero exactly when the fuel completes. Every working tick consumes one.
     */
    public int remainingFuelTicks() {
        if (!burning) return 0;
        return Math.max(0, burnDuration - burnProgress + 1);
    }

    /** Source {@code getCurrentHeatPerTick()}: the latched beat while burning, else the next one. */
    public int getCurrentHeatPerTick() {
        return burning ? currentHeatPerTick : adjustedHeatPerTick();
    }

    /** Total burn length of the current fuel, in heat-emitting ticks (0 while idle). */
    public int getBurnDuration() {
        return burnDuration;
    }

    /** Source {@code progressTime}: 1 on the ignition tick, {@code duration + 1} at completion. */
    public int getBurnProgress() {
        return burnProgress;
    }

    /** Source {@code excessFuel}: the carried lower three bits of furnace burn times (0..7). */
    public int getExcessFuel() {
        return excessFuel;
    }

    /** Source {@code excessProjectedEU}: the carried duration-division remainder in HU. */
    public int getExcessProjectedHeat() {
        return excessProjectedHeat;
    }

    /** Source {@code getTemperature() + step}: 4 K/t, or 6 K/t for the extreme engine. */
    public int warmupPerTick() {
        return profile.extreme() ? EXTREME_WARMUP_PER_TICK : WARMUP_PER_TICK;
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

    /** The pooled output containers; empty for a detached controller. */
    public HeatBank getHeatBank() {
        return outputBank;
    }

    public List<HeatHatchMachine> getOutputHatches() {
        return outputHatches;
    }

    /** Registered mufflers in part order; index 0 is the source progress gate. */
    public List<IMufflerMachine> getMufflerHatches() {
        return mufflerHatches;
    }

    /** True when the cached first-muffler gate currently forbids engine progress. */
    public boolean isMufflerObstructed() {
        return mufflerBlocked;
    }

    /** True when the formed shell really attached at least one output heat hatch. */
    public boolean hasHeatOutput() {
        return !outputBank.isEmpty();
    }

    public boolean isBurning() {
        return burning;
    }

    /** Source {@code isActive()}: formed, burning and not switched off. */
    public boolean isActive() {
        return isFormed() && burning && workingEnabled;
    }

    /** Source {@code getThrottle()}: the latched percentage, 20..100. */
    public int throttle() {
        return throttle;
    }

    /** Source clamp {@code max(20, min(amount, 100))}; a running burn keeps its own snapshot. */
    public void setThrottle(int amount) {
        this.throttle = Mth.clamp(amount, MIN_THROTTLE, MAX_THROTTLE);
        markDirty();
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

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.invalid"));
            return;
        }
        if (mufflerBlocked) {
            textList.add(Component.translatable("gtceu.multiblock.universal.muffler_obstructed")
                    .withStyle(ChatFormatting.RED));
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.heat_output",
                getCurrentHeatPerTick()));
        textList.add(Component.translatable("stellar_quantum_steam.machine.primitive_combustor.temperature",
                currentTemperature(), profile.maxTemperature()));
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
