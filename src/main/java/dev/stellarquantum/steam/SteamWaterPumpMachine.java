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
 * chamber. One steam hatch feeds it and one fluid export hatch receives water. Every 20 ticks it
 * converts exactly as much steam into water as the output hatch accepts; a full output hatch
 * therefore never consumes steam.</p>
 *
 * <p>Produced water per update is {@code (int) (biome * hatch * (raining ? 1.5 : 1)) * 4}, with the
 * GTSteam 1.9 biome table (water 4000, swamp/wet 3200, jungle 1400, snowy 1200, plains/forest
 * 1000, cold 700, beach 680, other 400). The pump hatch is not a legal part in the 1.9 pattern, so
 * the hatch factor is 2 for an 8000 mB hatch and 4 for everything larger; a pump hatch would be
 * 1.</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class SteamWaterPumpMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder MANAGED_FIELD_HOLDER = new ManagedFieldHolder(
            SteamWaterPumpMachine.class, MultiblockControllerMachine.MANAGED_FIELD_HOLDER);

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
                long capacity = hatch.tank.getTankCapacity(0);
                if (capacity == FluidType.BUCKET_VOLUME) {
                    hatchModifier = 1;
                } else if (capacity == 8L * FluidType.BUCKET_VOLUME) {
                    hatchModifier = 2;
                } else {
                    hatchModifier = 4;
                }
            }
        }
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
    }

    private void updatePump() {
        if (getLevel() == null || getLevel().isClientSide || !isFormed()) return;
        if (getOffsetTimer() % 20 != 0) return;
        if (biomeModifier == 0) {
            biomeModifier = biomeWaterAmount();
            return;
        }
        if (biomeModifier < 0 || steamTank == null || waterTank == null) return;
        int production = fluidProduction();
        if (production <= 0) {
            lastProduction = 0;
            return;
        }
        FluidStack water = new FluidStack(Fluids.WATER, production);
        int accepted = waterTank.fillInternal(water.copy(), FluidAction.SIMULATE);
        if (accepted <= 0) {
            lastProduction = 0;
            return;
        }
        FluidStack steam = new FluidStack(
                com.gregtechceu.gtceu.common.data.GTMaterials.Steam.getFluid(), accepted);
        if (steamTank.drainInternal(steam.copy(), FluidAction.SIMULATE).getAmount() < accepted) {
            lastProduction = 0;
            return;
        }
        waterTank.fillInternal(new FluidStack(Fluids.WATER, accepted), FluidAction.EXECUTE);
        steamTank.drainInternal(new FluidStack(
                com.gregtechceu.gtceu.common.data.GTMaterials.Steam.getFluid(), accepted), FluidAction.EXECUTE);
        lastProduction = accepted;
    }

    /**
     * The 1.9 biome table, in mB per update before the hatch multiplier and the final x4.
     */
    private int biomeWaterAmount() {
        var level = getLevel();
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
        var level = getLevel();
        if (level == null || !level.isRaining()) return false;
        return level.getBiome(getPos()).value().getPrecipitationAt(getPos()) != Precipitation.NONE;
    }

    /**
     * @return mB of water produced by the next 20-tick update, after all 1.9 multipliers.
     */
    public int fluidProduction() {
        if (biomeModifier == 0) biomeModifier = biomeWaterAmount();
        if (biomeModifier <= 0 || hatchModifier <= 0) return 0;
        int value = (int) ((double) (biomeModifier * hatchModifier) * (isRainingInBiome() ? 1.5 : 1.0));
        return Math.max(0, value * 4);
    }

    public int getBiomeModifier() {
        return biomeModifier;
    }

    public int getHatchModifier() {
        return hatchModifier;
    }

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
