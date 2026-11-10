package dev.stellarquantum.steam.integration.jade;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

import dev.stellarquantum.steam.CopperHeatPipeBlock;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.IHeatHost;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.Locale;

@WailaPlugin
public class HeatDiagnosticsPlugin implements IWailaPlugin {

    public static final ResourceLocation UID =
            new ResourceLocation(GTSteamModern.MOD_ID, "heat_diagnostics");

    private static final String NBT_STORED = "stored";
    private static final String NBT_CAPACITY = "capacity";
    private static final String NBT_TEMPERATURE = "temperature";
    private static final String NBT_MAX_TEMPERATURE = "maxTemperature";
    private static final String NBT_RATED_INPUT = "ratedInput";
    private static final String NBT_RATED_OUTPUT = "ratedOutput";
    private static final String NBT_INPUT_PER_SECOND = "inputPerSecond";
    private static final String NBT_OUTPUT_PER_SECOND = "outputPerSecond";
    private static final String NBT_FULL_INPUT_HATCH = "fullInputHatch";
    private static final String NBT_MINIMUM_EU = "minimumExclusiveEu";

    private static final String PREFIX = "stellar_quantum_steam.jade.heat.";

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(HeatDiagnosticsProvider.INSTANCE, MetaMachineBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(HeatDiagnosticsProvider.INSTANCE, Block.class);
    }

    private enum HeatDiagnosticsProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {

        INSTANCE;

        @Override
        public ResourceLocation getUid() {
            return UID;
        }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            MetaMachine machine = MetaMachine.getMachine(accessor.getLevel(), accessor.getPosition());
            if (!(machine instanceof IHeatHost host)) {
                return;
            }
            CompoundTag root = new CompoundTag();
            HeatContainer container = host.getHeatContainer();
            long stored = container.getHeatStored();
            long capacity = container.getHeatCapacity();
            root.putLong(NBT_STORED, stored);
            root.putLong(NBT_CAPACITY, capacity);
            root.putInt(NBT_TEMPERATURE, container.getTemperature());
            root.putInt(NBT_MAX_TEMPERATURE, container.getMaxTemperature());
            root.putLong(NBT_RATED_INPUT, container.getMaxInputHeatFlow());
            root.putLong(NBT_RATED_OUTPUT, container.getMaxOutputHeatFlow());
            root.putLong(NBT_INPUT_PER_SECOND, container.getHeatInputPerSec());
            root.putLong(NBT_OUTPUT_PER_SECOND, container.getHeatOutputPerSec());
            root.putBoolean(NBT_FULL_INPUT_HATCH,
                    stored == capacity && machine instanceof HeatHatchMachine hatch && !hatch.isExport);
            if (machine instanceof ElectricHeaterMachine heater) {
                int tier = heater.getTier();
                long voltage = GTValues.V[tier];
                if (stored < capacity && heater.energyContainer.getEnergyStored() <= voltage) {
                    root.putLong(NBT_MINIMUM_EU, voltage);
                }
            }
            data.put(UID.toString(), root);
        }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (accessor.getBlockState().getBlock() instanceof CopperHeatPipeBlock pipe) {
                String percent = String.format(Locale.ROOT, "%.2f", pipe.lossBasisPoints() / 100.0D);
                tooltip.add(Component.translatable(PREFIX + "pipe_rating",
                        pipe.nominalFlow(), percent, CopperHeatPipeBlock.MAX_TEMPERATURE_K));
                return;
            }
            CompoundTag data = accessor.getServerData();
            if (!data.contains(UID.toString(), Tag.TAG_COMPOUND)) {
                return;
            }
            CompoundTag root = data.getCompound(UID.toString());
            tooltip.add(Component.translatable(PREFIX + "temperature",
                    root.getInt(NBT_TEMPERATURE), root.getInt(NBT_MAX_TEMPERATURE)));
            tooltip.add(Component.translatable(PREFIX + "stored",
                    root.getLong(NBT_STORED), root.getLong(NBT_CAPACITY)));
            tooltip.add(Component.translatable(PREFIX + "rate_in", root.getLong(NBT_INPUT_PER_SECOND)));
            tooltip.add(Component.translatable(PREFIX + "rate_out", root.getLong(NBT_OUTPUT_PER_SECOND)));
            tooltip.add(Component.translatable(PREFIX + "rated",
                    root.getLong(NBT_RATED_INPUT), root.getLong(NBT_RATED_OUTPUT)));
            if (root.getBoolean(NBT_FULL_INPUT_HATCH)) {
                tooltip.add(Component.translatable(PREFIX + "full_input_hatch"));
            }
            if (root.contains(NBT_MINIMUM_EU, Tag.TAG_LONG)) {
                tooltip.add(Component.translatable(PREFIX + "heater_eu", root.getLong(NBT_MINIMUM_EU)));
            }
        }
    }
}
