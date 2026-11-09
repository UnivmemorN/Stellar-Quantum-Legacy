package dev.stellarquantum.steam;

import com.google.common.collect.Tables;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.RecipeCapability;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;
import com.gregtechceu.gtceu.api.gui.widget.PredicatedImageWidget;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.ProgressWidget;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import com.lowdragmc.lowdraglib.utils.Position;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;

/**
 * Bronze steam vacuum chamber.
 *
 * <p>It is an ordinary low-pressure GTM steam machine with real item, process-fluid and steam
 * handlers. The sibling recipe type owns the recipes; this class reads the recipe's
 * {@code pressure} data value in pascals and gates starts and every working tick against the
 * chamber's actual pressure. Ambient recipes (101325 Pa) deliberately remain runnable while the
 * chamber is pumped down, so ordinary glue and vacuum tube work can share the same block.</p>
 */
public final class BronzeVacuumChamberMachine extends SimpleSteamMachine
        implements IPressureContainer {
    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            BronzeVacuumChamberMachine.class, SimpleSteamMachine.MANAGED_FIELD_HOLDER);

    public static final int FLUID_TANK_CAPACITY = 16 * FluidType.BUCKET_VOLUME;

    @Persisted
    public final NotifiableFluidTank importFluids;
    @Persisted
    public final NotifiableFluidTank exportFluids;

    @Persisted
    @DescSynced
    private double pressurePa = IPressureContainer.EARTH_PRESSURE;

    @Nullable
    private TickableSubscription tickSubscription;

    public BronzeVacuumChamberMachine(IMachineBlockEntity holder) {
        super(holder, false);
        this.importFluids = new NotifiableFluidTank(this,
                getRecipeType().getMaxInputs(FluidRecipeCapability.CAP),
                FLUID_TANK_CAPACITY, IO.IN)
                .setFilter(fluidStack -> !fluidStack.getFluid()
                        .is(GTMaterials.Steam.getFluidTag()));
        this.exportFluids = new NotifiableFluidTank(this,
                getRecipeType().getMaxOutputs(FluidRecipeCapability.CAP),
                FLUID_TANK_CAPACITY, IO.OUT);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    protected RecipeLogic createRecipeLogic(Object... args) {
        return new VacuumChamberRecipeLogic(this);
    }

    /** Keep the low-pressure duration rule but use one mB of steam per work tick. */
    @Override
    public double getConversionRate() {
        return 1.0D;
    }

    @Override
    public boolean keepSubscribing() {
        return true;
    }

    @Override
    public boolean canConnectPressure(Direction side) {
        return side != getFrontFacing() && side != getVentingDirection();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        tickSubscription = subscribeServerTick(tickSubscription, this::tick);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    private void tick() {
        if (isRemote()) return;
        if (getOffsetTimer() % 20 == 0) {
            PressureExchange.equalizeAdjacent(this, this, null);
        }
    }

    @Override
    public double getPressurePa() {
        return pressurePa;
    }

    @Override
    public void setPressurePa(double pressurePa) {
        double clamped = Math.max(IPressureContainer.MIN_SAFE_PRESSURE_PA,
                Math.min(IPressureContainer.EARTH_PRESSURE, pressurePa));
        if (Math.abs(clamped - this.pressurePa) < 1.0E-6D) return;
        this.pressurePa = clamped;
        markDirty();
    }

    private double getPressurePercent() {
        return PressureExchange.vacuumPercent(pressurePa);
    }

    /** Applies the source completion change: 20% of the current pressure toward the target. */
    boolean drawPressureForCompletion(double targetPressure) {
        if (isAmbient(targetPressure)) return true;
        double current = pressurePa;
        double change = current * 0.2D;
        double next = targetPressure < IPressureContainer.EARTH_PRESSURE
                ? current + change
                : current - change;
        if (next < targetPressure / 10.0D || next > targetPressure * 10.0D) {
            return false;
        }
        setPressurePa(next);
        return true;
    }

    private static boolean isAmbient(double targetPressure) {
        return Math.abs(targetPressure - IPressureContainer.EARTH_PRESSURE) < 1.0D;
    }

    private static boolean canStartAt(double targetPressure, double actualPressure) {
        // Ambient recipes are never blocked by a pumped-down chamber.
        if (isAmbient(targetPressure)) return true;
        if (targetPressure < IPressureContainer.EARTH_PRESSURE) {
            return actualPressure <= targetPressure * 1.05D;
        }
        return actualPressure >= targetPressure * 0.95D;
    }

    private static boolean canHoldAt(double targetPressure, double actualPressure) {
        if (isAmbient(targetPressure)) return true;
        if (targetPressure < IPressureContainer.EARTH_PRESSURE) {
            return actualPressure < targetPressure * 1.05D;
        }
        return actualPressure > targetPressure * 0.95D;
    }

    private static double targetPressure(GTRecipe recipe) {
        return recipe.data.contains("pressure")
                ? recipe.data.getDouble("pressure")
                : IPressureContainer.EARTH_PRESSURE;
    }

    @Override
    public ModularUI createUI(Player player) {
        var storages = Tables.newCustomTable(new EnumMap<>(IO.class),
                LinkedHashMap<RecipeCapability<?>, Object>::new);
        storages.put(IO.IN, ItemRecipeCapability.CAP, importItems.storage);
        storages.put(IO.OUT, ItemRecipeCapability.CAP, exportItems.storage);
        storages.put(IO.IN, FluidRecipeCapability.CAP, importFluids);
        storages.put(IO.OUT, FluidRecipeCapability.CAP, exportFluids);

        var group = getRecipeType().getRecipeUI().createUITemplate(recipeLogic::getProgressPercent,
                storages, new CompoundTag(), Collections.emptyList(), true, false);
        Position pos = new Position(
                (Math.max(group.getSize().width + 4 + 8, 176) - 4 - group.getSize().width) / 2 + 4,
                32);
        group.setSelfPosition(pos);

        return new ModularUI(176, 166, this, player)
                .background(GuiTextures.BACKGROUND_STEAM.get(false))
                .widget(group)
                .widget(new LabelWidget(5, 5, getBlockState().getBlock().getDescriptionId()))
                .widget(new PredicatedImageWidget(pos.x + group.getSize().width / 2 - 9,
                        pos.y + group.getSize().height / 2 - 9, 18, 18,
                        GuiTextures.INDICATOR_NO_STEAM.get(false))
                        .setPredicate(recipeLogic::isWaiting))
                .widget(new ProgressWidget(this::getPressurePercent, 4, 19, 10, 54)
                        .setProgressTexture(GuiTextures.PROGRESS_BAR_BOILER_EMPTY.get(false),
                                GuiTextures.PROGRESS_BAR_BOILER_HEAT)
                        .setFillDirection(ProgressTexture.FillDirection.DOWN_TO_UP)
                        .setDynamicHoverTips(pct -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(new LabelWidget(4, 74,
                        () -> PressureExchange.pressureReading(pressurePa).getString()))
                .widget(UITemplate.bindPlayerInventory(player.getInventory(),
                        GuiTextures.SLOT_STEAM.get(false), 7, 84, true));
    }

    /** Recipe logic with the pressure gate before input consumption and on every working tick. */
    public static final class VacuumChamberRecipeLogic extends RecipeLogic {
        public VacuumChamberRecipeLogic(IRecipeLogicMachine machine) {
            super(machine);
        }

        private BronzeVacuumChamberMachine chamber() {
            return (BronzeVacuumChamberMachine) getMachine();
        }

        @Override
        protected ActionResult checkRecipe(GTRecipe recipe) {
            double target = targetPressure(recipe);
            double actual = chamber().getPressurePa();
            if (!canStartAt(target, actual)) {
                return ActionResult.fail(
                        PressureExchange.insufficientPressure(actual, target), null, null);
            }
            return super.checkRecipe(recipe);
        }

        @Override
        public void handleRecipeWorking() {
            if (lastRecipe != null) {
                double target = targetPressure(lastRecipe);
                double actual = chamber().getPressurePa();
                if (!canHoldAt(target, actual)) {
                    setWaiting(PressureExchange.insufficientPressure(actual, target));
                    regressRecipe();
                    return;
                }
            }
            super.handleRecipeWorking();
        }

        @Override
        public void onRecipeFinish() {
            if (lastRecipe == null) {
                super.onRecipeFinish();
                return;
            }
            double target = targetPressure(lastRecipe);
            double actual = chamber().getPressurePa();
            if (!canHoldAt(target, actual)) {
                setWaiting(PressureExchange.insufficientPressure(actual, target));
                return;
            }
            var outputCheck = RecipeHelper.handleRecipe(machine, lastRecipe, IO.OUT,
                    lastRecipe.outputs, chanceCaches, false, true);
            if (!outputCheck.isSuccess()) {
                setWaiting(PressureExchange.outputBlocked());
                return;
            }
            if (!chamber().drawPressureForCompletion(target)) {
                setWaiting(Component.translatableWithFallback(
                        "stellar_quantum_steam.pressure.completion_blocked",
                        "Pressure change would leave the safe range"));
                return;
            }
            super.onRecipeFinish();
        }
    }
}
