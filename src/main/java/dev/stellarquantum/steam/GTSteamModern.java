package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.common.data.GTCreativeModeTabs;
import com.gregtechceu.gtceu.common.data.GTMaterialBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterialItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.MinecraftForge;
import dev.stellarquantum.steam.heat.HeatCapability;
import dev.stellarquantum.steam.heat.ThermalRecipeRegistries;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(GTSteamModern.MOD_ID)
public final class GTSteamModern {
    public static final String MOD_ID = "stellar_quantum_steam";
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MOD_ID);

    public GTSteamModern(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        SteamItems.init();
        PrimitiveFuels.init();
        SteamCeramics.init();
        SteamWoodBlocks.init();
        SteamRubberCasingBlocks.init();
        // The final thermal utility casing must also exist before Forge's block registry event.
        HeatUtilityBlocks.init();
        // The ten copper heat conductors share the player-facing thermal line.
        CopperHeatPipes.init();
        // The four primitive-combustor casings must be registered before Forge's block event,
        // exactly like every other block of the addon.
        PrimitiveCombustorBlocks.init();
        EvaporationBlocks.init();
        UtilityBlocks.init();
        StorageUpgrades.init();
        bus.addGenericListener(GTRecipeType.class, this::registerRecipeTypes);
        bus.addGenericListener(RecipeConditionType.class, this::registerHeatConditions);
        bus.addListener(HeatCapability::registerCapabilities);
        // The retired trial condition is kept as an always-true compatibility serializer for old
        // datapacks; it must join Forge's condition map during the recipe-serializer pass.
        bus.addListener(CircuitReplacementTrialCondition::register);
        MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, HeatCapability::attachCapabilities);
        bus.addGenericListener(MachineDefinition.class, this::registerMachines);
        bus.addListener(this::addCreativeItems);
        REGISTRATE.registerEventListeners(bus);
    }

    private void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        PrimitiveHatches.init();
        UlvMachines.init();
        UlvGenerators.init();
        PrimitiveCombustors.init();
        IndustrialCombustors.init();
        // Register the two process fluid hatches (and their part abilities) before the steam
        // structures that admit them build their patterns.
        SteamProcessHatches.init();
        SteamMachines.init();
        LatexCollectorMachines.init();
        VulcanizingPresses.init();
        ThermalMachines.init();
        // The bronze pressure machines are part of the permanent progression on every server.
        BronzePressureMachines.init();
    }

    private void registerRecipeTypes(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        KilnRecipes.init();
        UlvRecipeTypes.init();
        IndustrialCombustorFuels.init();
        SteamRubberRecipes.init();
        VulcanizingRecipes.init();
        // The native HU maps must be registered while the recipe type registry is open, before
        // any machine definition references them.
        NativeHeatRecipes.init();
        EvaporationLavaRecipes.init();
        CoalHeatRecipes.init();
        // The electronic processor map must exist before ThermalMachines references it.
        ElectronicHeatRecipes.init();
        // The bronze pressure chamber map must likewise exist before the machine definitions are
        // built, on both sides, because the pressure line is a permanent part of the progression.
        BronzePressureRecipes.init();
    }

    private void registerHeatConditions(GTCEuAPI.RegisterEvent<String, RecipeConditionType> event) {
        ThermalRecipeRegistries.registerConditions(event);
    }

    private void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == GTCreativeModeTabs.MACHINE.get()) {
            SteamMachines.CONTROLLERS.forEach(machine -> event.accept(machine.asStack()));
            UlvMachines.DEFINITIONS.forEach(machine -> event.accept(machine.asStack()));
            UlvGenerators.DEFINITIONS.forEach(machine -> event.accept(machine.asStack()));
            LatexCollectorMachines.ALL.forEach(machine -> event.accept(machine.asStack()));
            VulcanizingPresses.DEFINITIONS.forEach(machine -> event.accept(machine.asStack()));
            ThermalMachines.SINGLE_MACHINES.forEach(machine -> event.accept(machine.asStack()));
            // The bronze pressure machines stay visible even though their recipes only exist in
            // pressure trial mode.
            event.accept(BronzePressureMachines.BRONZE_STEAM_EJECTOR.asStack());
            event.accept(BronzePressureMachines.BRONZE_VACUUM_CHAMBER.asStack());
            event.accept(BronzePressureMachines.BRONZE_PRESSURE_PIPE.asStack());
            event.accept(PrimitiveHatches.IMPORT_HATCH.asStack());
            event.accept(PrimitiveHatches.EXPORT_HATCH.asStack());
            event.accept(SteamProcessHatches.IMPORT_HATCH.asStack());
            event.accept(SteamProcessHatches.EXPORT_HATCH.asStack());
        }
        if (event.getTab() == GTCreativeModeTabs.MATERIAL_PIPE.get()) {
            CopperHeatPipes.ALL.forEach(pipe -> event.accept(pipe.asStack()));
        }
        if (event.getTab() == GTCreativeModeTabs.ITEM.get()) {
            event.accept(SteamItems.ULV_ELECTRIC_MOTOR.asStack());
            event.accept(SteamItems.ULV_ELECTRIC_PUMP.asStack());
            event.accept(SteamItems.ULV_ELECTRIC_PISTON.asStack());
            event.accept(SteamItems.ULV_ROBOT_ARM.asStack());
            event.accept(SteamItems.ULV_CONVEYOR_MODULE.asStack());
            event.accept(SteamItems.ULV_EMITTER.asStack());
            event.accept(SteamItems.ULV_SENSOR.asStack());
            event.accept(SteamItems.ULV_FIELD_GENERATOR.asStack());
            event.accept(SteamItems.VACUUM_TUBE_COMPONENTS.asStack());
            event.accept(SteamItems.IMPREGNATED_SUBSTRATE.asStack());
            event.accept(SteamCeramics.UNBURNED_CERAMIC_TILES.asStack());
            event.accept(SteamCeramics.BURNED_CERAMIC_TILES.asStack());
            event.accept(SteamCeramics.GALVANIZED_CERAMIC_TILE.asStack());
            event.accept(SteamCeramics.GALVANIZED_PORCELAIN_TILES.asStack());
            event.accept(SteamWoodBlocks.SEALED_WOOD_WALL.asStack());
            event.accept(SteamWoodBlocks.SEALED_WOOD_BOTTOM.asStack());
            event.accept(PrimitiveFuels.CACTUS_CHARCOAL.asStack());
            event.accept(PrimitiveFuels.CACTUS_COAL.asStack());
            event.accept(PrimitiveFuels.SUGAR_CHARCOAL.asStack());
            event.accept(PrimitiveFuels.SUGAR_COAL.asStack());
            event.accept(StorageUpgrades.STORAGE_UPGRADE_TIER_1.asStack());
            event.accept(StorageUpgrades.STORAGE_UPGRADE_TIER_2.asStack());
            event.accept(StorageUpgrades.STORAGE_UPGRADE_TIER_3.asStack());
            event.accept(StorageUpgrades.VOID_UPGRADE.asStack());
            event.accept(UtilityBlocks.SOLAR_COLLECTOR.asStack());
            event.accept(UtilityBlocks.TANK_WALL.asStack());
        }
        if (event.getTab() == GTCreativeModeTabs.MATERIAL_ITEM.get()) {
            GTMaterialItems.MATERIAL_ITEMS.column(PrimitiveLignite.LIGNITE).values()
                    .forEach(item -> event.accept(item.asStack()));
            for (var material : new com.gregtechceu.gtceu.api.data.chemical.material.Material[] {
                    SteamRubberMaterials.LATEX, SteamRubberMaterials.RESIN,
                    SteamRubberMaterials.RAW_RUBBER_PRECIPITATE}) {
                GTMaterialItems.MATERIAL_ITEMS.column(material).values()
                        .forEach(item -> event.accept(item.asStack()));
            }
            event.accept(ChemicalHelper.get(TagPrefix.dust, SteamCeramics.BONE_CERAMIC_CLAY));
            event.accept(ChemicalHelper.get(TagPrefix.dustSmall, SteamCeramics.BONE_CERAMIC_CLAY));
            event.accept(ChemicalHelper.get(TagPrefix.dustTiny, SteamCeramics.BONE_CERAMIC_CLAY));
            // The coal chain's only item form; every other coal chemistry material is a fluid/gas.
            event.accept(ChemicalHelper.get(TagPrefix.dust, CoalChemistryMaterials.ASPHALT));
            GTMaterialItems.MATERIAL_ITEMS.column(SteamBasicMaterials.GALVANIZED_STEEL).values()
                    .forEach(item -> event.accept(item.asStack()));
            GTMaterialItems.MATERIAL_ITEMS.column(SteamBasicMaterials.SEALED_WOOD).values()
                    .forEach(item -> event.accept(item.asStack()));
        }
        if (event.getTab() == GTCreativeModeTabs.MATERIAL_BLOCK.get()) {
            GTMaterialBlocks.MATERIAL_BLOCKS.column(PrimitiveLignite.LIGNITE).values()
                    .forEach(block -> event.accept(block.asStack()));
        }
        // The four primitive-combustor casings are decoration blocks, not machines.
        if (event.getTab() == GTCreativeModeTabs.DECORATION.get()) {
            event.accept(PrimitiveCombustorBlocks.LOW_PRESSURE_TANK.asStack());
            event.accept(PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.asStack());
            event.accept(PrimitiveCombustorBlocks.ITEM_FIREBOX.asStack());
            event.accept(PrimitiveCombustorBlocks.FLUID_FIREBOX.asStack());
            // The heat evaporation pond's dirt bed is a decoration block, not a machine.
            event.accept(EvaporationBlocks.DIRT_EVAPORATION_BED.asStack());
            // The radiator's serpentine structure casing is likewise decoration, not a machine.
            event.accept(HeatUtilityBlocks.BASIC_SERPENTINE.asStack());
        }
    }
}
