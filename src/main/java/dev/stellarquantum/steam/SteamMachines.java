package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

public final class SteamMachines {
    private static final int CENTRIFUGE_PARALLELS = 4;
    public static final MultiblockMachineDefinition STEAM_CENTRIFUGE = GTSteamModern.REGISTRATE
            .multiblock("steam_centrifuge", holder ->
                    new SteamBatchMultiblockMachine(holder, CENTRIFUGE_PARALLELS))
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.CENTRIFUGE_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(CENTRIFUGE_PARALLELS), true)
            .pattern(definition -> FactoryBlockPattern.start()
                    .aisle(" XXX ", " XXX ", "  X  ", "     ", " XXX ")
                    .aisle("XXXXX", "XFTFX", " X X ", "  X  ", "XXXXX")
                    .aisle("XXXXX", "XTGTX", "X G X", " XGX ", "XXXXX")
                    .aisle("XXXXX", "XFTFX", " X X ", "  X  ", "XXXXX")
                    .aisle(" XXX ", " XSX ", "  X  ", "     ", " XXX ")
                    .where('S', Predicates.controller(blocks(definition.getBlock())))
                    .where('X', blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                            .or(abilities(PartAbility.STEAM).setExactLimit(1))
                            // Steam and general ULV/LV input buses share this predicate's quota.
                            .or(abilities(PartAbility.STEAM_IMPORT_ITEMS, PartAbility.IMPORT_ITEMS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.STEAM_EXPORT_ITEMS, PartAbility.EXPORT_ITEMS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.IMPORT_FLUIDS, SteamProcessHatches.IMPORT_FLUIDS)
                                    .setMaxGlobalLimited(4, 1))
                            .or(abilities(PartAbility.EXPORT_FLUIDS, SteamProcessHatches.EXPORT_FLUIDS)
                                    .setMaxGlobalLimited(4, 1)))
                    .where('T', blocks(GTBlocks.CASING_BRONZE_PIPE.get()))
                    .where('F', Predicates.frames(GTMaterials.Bronze))
                    .where('G', blocks(GTBlocks.CASING_BRONZE_GEARBOX.get()))
                    .where(' ', Predicates.any())
                    .build())
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/electric_furnace"))
            .register();

    public static final MultiblockMachineDefinition STEAM_WIRE_MILL = SteamWireMill.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_COMPRESSOR = SteamCompressor.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_ORE_WASHER = SteamOreWasher.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_MIXER = SteamMixer.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_SIFTER = SteamSifter.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_LATHE = SteamLathe.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_BENDER = SteamBender.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_HAMMER = SteamHammer.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_EXTRACTOR = SteamExtractor.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_ALLOY_FURNACE = SteamAlloyFurnace.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_BREWING = SteamBrewing.DEFINITION;
    public static final MultiblockMachineDefinition STEAM_LAVA_FURNACE = GTSteamModern.REGISTRATE
            .multiblock("steam_lava_furnace", SteamLavaFurnaceMachine::new)
            .rotationState(RotationState.ALL)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(EvaporationLavaRecipes.STEAM_LAVA_RECIPES)
            .recipeModifier(SteamProcessing.recipeModifier(SteamLavaFurnaceMachine.PARALLEL_LIMIT), true)
            .pattern(SteamLavaFurnaceMachine::pattern)
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/machines/electric_furnace"))
            .register();
    public static final MultiblockMachineDefinition STEAM_SOLAR_BOILER = SteamUtilities.STEAM_SOLAR_BOILER;
    public static final MultiblockMachineDefinition STEAM_WATER_PUMP = SteamUtilities.STEAM_WATER_PUMP;
    public static final MultiblockMachineDefinition LARGE_FLUID_TANK = SteamUtilities.LARGE_FLUID_TANK;
    public static final MultiblockMachineDefinition SCALABLE_STORAGE = SteamUtilities.SCALABLE_STORAGE;

    /**
     * Every controller exposed by the steam creative tab and by the native-EMI machine list.
     * The four primitive combustors are owned by {@link PrimitiveCombustors}; the heat chemical
     * reactor is the native-HU machine of the thermal series.
     */
    public static final List<MultiblockMachineDefinition> CONTROLLERS;

    static {
        List<MultiblockMachineDefinition> controllers = new ArrayList<>(24);
        Collections.addAll(controllers,
                STEAM_CENTRIFUGE, STEAM_WIRE_MILL, STEAM_COMPRESSOR, STEAM_ORE_WASHER, STEAM_MIXER, STEAM_SIFTER,
                STEAM_LATHE, STEAM_BENDER, STEAM_HAMMER, STEAM_EXTRACTOR, STEAM_ALLOY_FURNACE, STEAM_BREWING,
                STEAM_LAVA_FURNACE, STEAM_SOLAR_BOILER, STEAM_WATER_PUMP, LARGE_FLUID_TANK, SCALABLE_STORAGE,
                PrimitiveKilns.ALLOY_KILN, PrimitiveKilns.BRICK_KILN, PrimitiveKilns.PRIMITIVE_FURNACE,
                IndustrialPrimitiveMachines.COKE_OVEN, IndustrialPrimitiveMachines.BLAST_FURNACE,
                RubberMultiblocks.COAGULATION_TANK, RubberMultiblocks.SEPTIC_TANK,
                ThermalMachines.HEAT_FURNACE, ThermalMachines.HEAT_ALLOY_FURNACE);
        controllers.addAll(PrimitiveCombustors.CONTROLLERS);
        controllers.add(ThermalMachines.HEAT_CHEMICAL_REACTOR);
        controllers.add(ThermalMachines.HEAT_DISTILLATION_TOWER);
        controllers.add(ThermalMachines.HEAT_CRACKING_UNIT);
        controllers.add(ThermalMachines.HEAT_BREWING_VAT);
        controllers.add(ThermalMachines.HEAT_FERMENTER);
        controllers.add(ThermalMachines.HEAT_COKE_OVEN);
        controllers.add(ThermalMachines.HEAT_THERMAL_CENTRIFUGE);
        controllers.add(ThermalMachines.HEAT_LAVA_FURNACE);
        controllers.add(ThermalMachines.HEAT_EVAPORATION_POND);
        controllers.add(ThermalMachines.HEAT_STEAM_BOILER);
        controllers.add(ThermalMachines.HEAT_RADIATOR);
        controllers.add(ThermalMachines.HEAT_FLUID_DRILL);
        controllers.add(ThermalMachines.HEAT_ELECTRONIC_PROCESSOR);
        controllers.addAll(IndustrialCombustors.CONTROLLERS);
        CONTROLLERS = List.copyOf(controllers);
    }

    private SteamMachines() {}

    public static void init() {
        LatexCollectorMachines.init();
    }
}
