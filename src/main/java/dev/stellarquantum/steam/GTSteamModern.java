package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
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
        SteamCeramics.init();
        bus.addGenericListener(MachineDefinition.class, this::registerMachines);
        bus.addListener(this::addCreativeItems);
        REGISTRATE.registerEventListeners(bus);
    }

    private void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        SteamMachines.init();
    }

    private void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == GTCreativeModeTabs.MACHINE.get()) {
            SteamMachines.CONTROLLERS.forEach(machine -> event.accept(machine.asStack()));
        }
        if (event.getTab() == GTCreativeModeTabs.ITEM.get()) {
            event.accept(SteamItems.ULV_ELECTRIC_MOTOR.asStack());
            event.accept(SteamItems.ULV_ELECTRIC_PUMP.asStack());
            event.accept(SteamItems.ULV_CONVEYOR_MODULE.asStack());
            event.accept(SteamCeramics.UNBURNED_CERAMIC_TILES.asStack());
            event.accept(SteamCeramics.BURNED_CERAMIC_TILES.asStack());
            event.accept(SteamCeramics.GALVANIZED_CERAMIC_TILE.asStack());
            event.accept(SteamCeramics.GALVANIZED_PORCELAIN_TILES.asStack());
        }
        if (event.getTab() == GTCreativeModeTabs.MATERIAL_ITEM.get()) {
            event.accept(ChemicalHelper.get(TagPrefix.dust, SteamCeramics.BONE_CERAMIC_CLAY));
            event.accept(ChemicalHelper.get(TagPrefix.dustSmall, SteamCeramics.BONE_CERAMIC_CLAY));
            event.accept(ChemicalHelper.get(TagPrefix.dustTiny, SteamCeramics.BONE_CERAMIC_CLAY));
        }
    }
}
