package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome.Precipitation;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.List;

/**
 * GTSteam 1.9 steam water pump.
 *
 * <p>The fixed 5x5x6 structure is a treated-wood frame around a two-high bronze brick pump
 * chamber. One steam hatch feeds it and one fluid export hatch receives water.</p>
 *
 * <p>The 1.9 update law is kept verbatim: every 20 ticks the pump requires a whole rated batch of
 * steam. A short batch does nothing at all (no steam is spent and no water appears). A complete
 * batch spends the full rated steam amount, and the produced water is only accepted up to the real
 * export hatch room; a partial hatch or a full hatch therefore loses the unaccepted water, it never
 * reduces the steam debit.</p>
 *
 * <p>Produced water per update is {@code (int) (biome * hatch * (raining ? 1.5 : 1)) * 4}, with the
 * GTSteam 1.9 biome table (water 4000, swamp/wet 3200, jungle 1400, snowy 1200, plains/forest
 * 1000, cold 700, beach 680, other 400). The rating uses the real export hatch capacity:
 * 8000 mB (ULV 1x) gives {@code 2} and anything else gives {@code 4}. The source
 * {@code PUMP_FLUID_HATCH -> 1} branch is unreachable because the source pattern never accepts that
 * part either, so it is not invented here.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class SteamWaterPumpMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            SteamWaterPumpMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);
    /** The 1.9 source compares the export hatch capacity against exactly 8000 mB. */
    private static final long SOURCE_RATED_HATCH_CAPACITY = 8L * FluidType.BUCKET_VOLUME;

    @Persisted @DescSynced private int biomeModifier;
    @Persisted @DescSynced private int hatchModifier;
    @Persisted @DescSynced private int lastProduction;
    @Nullable private NotifiableFluidTank steamTank;
    @Nullable private NotifiableFluidTank waterTank;
    @Nullable private TickableSubscription tickSubscription;

    public SteamWaterPumpMachine(IMachineBlockEntity holder) {
        super(holder);
    }

    @Override
    public ManagedFieldHolder getFieldHolder() {
        return MANAGED_FIELD_HOLDER;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        tickSubscription = subscribeServerTick(tickSubscription, this::updatePump);
    }

    @Override
    public void onUnload() {
        unsubscribe(tickSubscription);
        tickSubscription = null;
        super.onUnload();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        steamTank = null;
        waterTank = null;
        hatchModifier = 0;
        biomeModifier = 0;
        for (IMultiPart part : getParts()) {
            if (part instanceof SteamHatchPartMachine steam) {
                steamTank = steam.tank;
            } else if (part instanceof FluidHatchPartMachine hatch &&
                    hatch.tank.getHandlerIO().support(IO.OUT) && waterTank == null) {
                waterTank = hatch.tank;
                // 1.9: hatchModifier = tanks.get(0).getCapacity() == 8000 ? 2 : 4.
                long capacity = hatch.tank.getTankCapacity(0);
                hatchModifier = capacity == SOURCE_RATED_HATCH_CAPACITY ? 2 : 4;
            }
        }
        markDirty();
        if (waterTank == null || steamTank == null) {
            onStructureInvalid();
        }
    }

    @Override
    public void onStructureInvalid() {
        super.onStructureInvalid();
        steamTank = null;
        waterTank = null;
        hatchModifier = 0;
        biomeModifier = 0;
        lastProduction = 0;
        markDirty();
    }

    private void updatePump() {
        Level level = getLevel();
        if (level == null || level.isClientSide || !isFormed()) return;
        if (getOffsetTimer() % 20 != 0) return;
        if (biomeModifier == 0) {
            // Source first interval only rates the biome; production starts on the next interval.
            biomeModifier = biomeWaterAmount();
            markDirty();
            return;
        }
        if (biomeModifier < 0 || steamTank == null || waterTank == null) return;
        int production = fluidProduction();
        if (production <= 0) {
            lastProduction = 0;
            return;
        }

        // Source batch law: less than the whole rated batch spends nothing and pumps nothing.
        FluidStack steam = new FluidStack(
                com.gregtechceu.gtceu.common.data.GTMaterials.Steam.getFluid(), production);
        if (steamTank.drainInternal(steam.copy(), FluidAction.SIMULATE).getAmount() < production) {
            lastProduction = 0;
            return;
        }
        // A complete batch is always spent in full, even when the export hatch is full or can only
        // accept part of the produced water. The unaccepted water is lost, never refunded as steam.
        steamTank.drainInternal(steam.copy(), FluidAction.EXECUTE);
        int accepted = waterTank.fillInternal(new FluidStack(Fluids.WATER, production), FluidAction.EXECUTE);
        lastProduction = accepted;
    }

    /**
     * The 1.9 biome table, in mB per update before the hatch multiplier and the final x4.
     */
    private int biomeWaterAmount() {
        Level level = getLevel();
        if (level == null) return 0;
        if (level.dimensionType().ultraWarm()) return 0;
        var biome = level.getBiome(getPos());
        if (biome.is(BiomeTags.IS_NETHER)) return 0;
        if (biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_OCEAN) ||
                biome.is(BiomeTags.IS_RIVER)) {
            return 1000 * 4;
        }
        if (biome.is(Tags.Biomes.IS_SWAMP) || biome.is(Tags.Biomes.IS_WET)) return 800 * 4;
        if (biome.is(BiomeTags.IS_JUNGLE)) return 350 * 4;
        if (biome.is(Tags.Biomes.IS_SNOWY)) return 300 * 4;
        if (!biome.is(Tags.Biomes.IS_PLAINS) && !biome.is(BiomeTags.IS_FOREST)) {
            if (biome.is(Tags.Biomes.IS_COLD)) return 175 * 4;
            return biome.is(CustomTags.IS_SANDY) ? 170 * 4 : 100 * 4;
        }
        return 250 * 4;
    }

    private boolean isRainingInBiome() {
        Level level = getLevel();
        if (level == null || !level.isRaining()) return false;
        return level.getBiome(getPos()).value().getPrecipitationAt(getPos()) != Precipitation.NONE;
    }

    /**
     * @return mB of water produced by the next 20-tick update, after all 1.9 multipliers.
     */
    public int fluidProduction() {
        int biome = biomeModifier == 0 ? biomeWaterAmount() : biomeModifier;
        if (biome <= 0 || hatchModifier <= 0) return 0;
        int value = (int) ((double) (biome * hatchModifier) * (isRainingInBiome() ? 1.5 : 1.0));
        return Math.max(0, value * 4);
    }

    public int getBiomeModifier() {
        return biomeModifier;
    }

    public int getHatchModifier() {
        return hatchModifier;
    }

    /** Water actually delivered to the export hatch by the last 20-tick batch. */
    public int getLastProduction() {
        return lastProduction;
    }

    @Nullable
    public NotifiableFluidTank getSteamTank() {
        return steamTank;
    }

    @Nullable
    public NotifiableFluidTank getWaterTank() {
        return waterTank;
    }

    @Override
    public void addDisplayText(List<Component> textList) {
        IDisplayUIMachine.super.addDisplayText(textList);
        if (!isFormed()) {
            textList.add(Component.translatable("stellar_quantum_steam.machine.steam_water_pump.invalid"));
            return;
        }
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_water_pump.production",
                lastProduction));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_water_pump.biome",
                biomeModifier, hatchModifier));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_water_pump.steam",
                steamTank == null ? 0 : steamTank.getFluidInTank(0).getAmount(),
                steamTank == null ? 0 : steamTank.getTankCapacity(0)));
        textList.add(Component.translatable("stellar_quantum_steam.machine.steam_water_pump.water",
                waterTank == null ? 0 : waterTank.getFluidInTank(0).getAmount(),
                waterTank == null ? 0 : waterTank.getTankCapacity(0))
                .withStyle(waterTank != null &&
                        waterTank.getFluidInTank(0).getAmount() >= waterTank.getTankCapacity(0) ?
                        ChatFormatting.RED : ChatFormatting.GREEN));
    }
}
