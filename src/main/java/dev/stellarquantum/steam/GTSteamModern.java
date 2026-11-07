package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTCreativeModeTabs;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(GTSteamModern.MOD_ID)
public final class GTSteamModern {
    public static final String MOD_ID = "stellar_quantum_steam";
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID);

    public GTSteamModern(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        SteamItems.init();
        bus.addGenericListener(MachineDefinition.class, this::registerMachines);
        bus.addListener(this::addCreativeItems);
        REGISTRATE.registerEventListeners(bus);
    }

    private void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        SteamMachines.init();
    }

    private void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == GTCreativeModeTabs.MACHINE.get()) {
            event.accept(SteamMachines.STEAM_CENTRIFUGE.asStack());
            event.accept(SteamMachines.STEAM_WIRE_MILL.asStack());
            event.accept(SteamMachines.STEAM_COMPRESSOR.asStack());
            event.accept(SteamMachines.STEAM_ORE_WASHER.asStack());
        }
        if (event.getTab() == GTCreativeModeTabs.ITEM.get()) {
            event.accept(SteamItems.ULV_ELECTRIC_MOTOR.asStack());
            event.accept(SteamItems.ULV_ELECTRIC_PUMP.asStack());
        }
    }
}
