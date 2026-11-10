package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Registration root of the thermal series: all six ordinary and six dense coal, lava and solar
 * heat sources, the nine input and nine output heat hatch tiers, the heat furnace, the heat
 * alloy furnace, the native-HU heat chemical reactor and the native-HU distillation tower,
 * cracking unit, heat brewing vat, heat fermenter, heat coke oven and heat thermal centrifuge.
 *
 * <p>{@link #LEAD_COAL_COMBUSTOR} and {@link #LV_HEAT_INPUT_HATCH}/{@link #LV_HEAT_OUTPUT_HATCH}
 * are aliases into the arrays and keep their historical ids ({@code coal_combustor_lead},
 * {@code lv_heat_input_hatch}, {@code lv_heat_output_hatch}). The arrays hold each definition
 * exactly once, so {@link #SINGLE_MACHINES} has no duplicate entries.</p>
 *
 * <p>{@link #INPUT_HEAT} and {@link #OUTPUT_HEAT} are addon-scoped part abilities, prefixed so
 * they can never collide with a future native GTM heat ability. Registration happens during
 * GTM's machine registry event; {@link #init()} only forces class loading from the shared
 * entrypoint.</p>
 */
public final class ThermalMachines {

    /** Addon-scoped heat input ability for {@link HeatHatchMachine}. */
    public static final PartAbility INPUT_HEAT = new PartAbility("stellar_quantum_steam_input_heat");
    /** Addon-scoped heat output ability for {@link HeatHatchMachine}. */
    public static final PartAbility OUTPUT_HEAT = new PartAbility("stellar_quantum_steam_output_heat");

    /** Number of source materials: Lead, Bronze, Steel, Invar, Chrome, Titanium. */
    public static final int SOURCE_TIERS = 6;
    /** Number of heat hatch tiers: ULV through UV. */
    public static final int HATCH_TIERS = 9;

    /** Machine id suffix per source material, in tier order. */
    private static final String[] MATERIAL_SUFFIXES = { "lead", "bronze", "steel", "invar", "chrome", "titanium" };

    public static final MachineDefinition[] COAL_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];
    public static final MachineDefinition[] DENSE_COAL_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];
    public static final MachineDefinition[] LAVA_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];
    public static final MachineDefinition[] DENSE_LAVA_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];
    public static final MachineDefinition[] SOLAR_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];
    public static final MachineDefinition[] DENSE_SOLAR_COMBUSTOR = new MachineDefinition[SOURCE_TIERS];

    public static final MachineDefinition[] HEAT_INPUT_HATCH = new MachineDefinition[HATCH_TIERS];
    public static final MachineDefinition[] HEAT_OUTPUT_HATCH = new MachineDefinition[HATCH_TIERS];
    public static final MachineDefinition[] ELECTRIC_HEATER = new MachineDefinition[HATCH_TIERS];

    /** Existing lead coal combustor id, preserved: {@code COAL_COMBUSTOR[0]}. */
    public static final MachineDefinition LEAD_COAL_COMBUSTOR;
    /** Existing LV heat input hatch id, preserved: {@code HEAT_INPUT_HATCH[GTValues.LV]}. */
    public static final MachineDefinition LV_HEAT_INPUT_HATCH;
    /** Existing LV heat output hatch id, preserved: {@code HEAT_OUTPUT_HATCH[GTValues.LV]}. */
    public static final MachineDefinition LV_HEAT_OUTPUT_HATCH;

    public static final MultiblockMachineDefinition HEAT_FURNACE;
    public static final MultiblockMachineDefinition HEAT_ALLOY_FURNACE;
    public static final MultiblockMachineDefinition HEAT_CHEMICAL_REACTOR;
    public static final MultiblockMachineDefinition HEAT_DISTILLATION_TOWER;
    public static final MultiblockMachineDefinition HEAT_CRACKING_UNIT;
    public static final MultiblockMachineDefinition HEAT_BREWING_VAT;
    public static final MultiblockMachineDefinition HEAT_FERMENTER;
    public static final MultiblockMachineDefinition HEAT_COKE_OVEN;
    public static final MultiblockMachineDefinition HEAT_THERMAL_CENTRIFUGE;
    public static final MultiblockMachineDefinition HEAT_LAVA_FURNACE;
    public static final MultiblockMachineDefinition HEAT_EVAPORATION_POND;
    public static final MultiblockMachineDefinition HEAT_STEAM_BOILER;
    public static final MultiblockMachineDefinition HEAT_RADIATOR;
    public static final MultiblockMachineDefinition HEAT_FLUID_DRILL;
    public static final MultiblockMachineDefinition HEAT_ELECTRONIC_PROCESSOR;

    /** The combustion and solar sources, heat hatches and electric heaters, in tab order. */
    public static final List<MachineDefinition> SINGLE_MACHINES;
    /** Controller machines of the batch. */
    public static final List<MultiblockMachineDefinition> CONTROLLERS;

    static {
        for (int i = 0; i < SOURCE_TIERS; i++) {
            int tier = i + 1;
            String suffix = MATERIAL_SUFFIXES[i];

            HeatSourceProfile coal = new HeatSourceProfile(HeatSourceProfile.Kind.COAL, tier, false);
            HeatSourceProfile denseCoal = new HeatSourceProfile(HeatSourceProfile.Kind.COAL, tier, true);
            HeatSourceProfile lava = new HeatSourceProfile(HeatSourceProfile.Kind.LAVA, tier, false);
            HeatSourceProfile denseLava = new HeatSourceProfile(HeatSourceProfile.Kind.LAVA, tier, true);
            HeatSourceProfile solar = new HeatSourceProfile(HeatSourceProfile.Kind.SOLAR, tier, false);
            HeatSourceProfile denseSolar = new HeatSourceProfile(HeatSourceProfile.Kind.SOLAR, tier, true);

            // Tier 1 ordinary coal is the historical lead combustor with its existing id.
            COAL_COMBUSTOR[i] = i == 0
                    ? registerSource("coal_combustor_lead", LeadCoalCombustorMachine.PROFILE,
                            LeadCoalCombustorMachine::new)
                    : registerSource("coal_combustor_" + suffix, coal,
                            holder -> new CoalCombustorMachine(holder, coal));
            DENSE_COAL_COMBUSTOR[i] = registerSource("dense_coal_combustor_" + suffix, denseCoal,
                    holder -> new CoalCombustorMachine(holder, denseCoal));
            LAVA_COMBUSTOR[i] = registerSource("lava_combustor_" + suffix, lava,
                    holder -> new LavaCombustorMachine(holder, lava));
            DENSE_LAVA_COMBUSTOR[i] = registerSource("dense_lava_combustor_" + suffix, denseLava,
                    holder -> new LavaCombustorMachine(holder, denseLava));
            SOLAR_COMBUSTOR[i] = registerSource("solar_combustor_" + suffix, solar,
                    holder -> new SolarCombustorMachine(holder, solar));
            DENSE_SOLAR_COMBUSTOR[i] = registerSource("dense_solar_combustor_" + suffix, denseSolar,
                    holder -> new SolarCombustorMachine(holder, denseSolar));
        }
        LEAD_COAL_COMBUSTOR = COAL_COMBUSTOR[0];

        for (int tier = 0; tier < HATCH_TIERS; tier++) {
            HEAT_INPUT_HATCH[tier] = registerHeatHatch(tier, false);
            HEAT_OUTPUT_HATCH[tier] = registerHeatHatch(tier, true);
            ELECTRIC_HEATER[tier] = registerElectricHeater(tier);
        }
        LV_HEAT_INPUT_HATCH = HEAT_INPUT_HATCH[GTValues.LV];
        LV_HEAT_OUTPUT_HATCH = HEAT_OUTPUT_HATCH[GTValues.LV];

        HEAT_FURNACE = GTSteamModern.REGISTRATE
                .multiblock("heat_furnace", HeatFurnaceMachine::new)
                .rotationState(RotationState.ALL)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.FURNACE_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat_furnace.heating_hint"))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                // Temperature, heat conversion and parallel policy are owned by the shared
                // ThermalProcessing implementation; never choose a formula here.
                .recipeModifier(ThermalProcessing.recipeModifier(HeatFurnaceMachine.PARALLEL_LIMIT), true)
                .pattern(HeatFurnaceMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/electric_furnace"))
                .register();

        // Source: the 1.9 heat alloy furnace is a heat-driven alloy smelter with a nominal
        // parallel limit of eight. Its structure and display are owned by HeatAlloyFurnaceMachine.
        HEAT_ALLOY_FURNACE = GTSteamModern.REGISTRATE
                .multiblock("heat_alloy_furnace", HeatAlloyFurnaceMachine::new)
                .rotationState(RotationState.ALL)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.ALLOY_SMELTER_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(ThermalProcessing.recipeModifier(HeatAlloyFurnaceMachine.PARALLEL_LIMIT), true)
                .pattern(HeatAlloyFurnaceMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/alloy_smelter"))
                .register();

        // Native HU heat chemical reactor: the 1.9 3x3x3 structure and the heat_chemical map of
        // NativeHeatRecipes. Its HU/t and temperature are declared by the recipes themselves,
        // so NativeHeatProcessing (not the electrical converter) is the modifier.
        HEAT_CHEMICAL_REACTOR = GTSteamModern.REGISTRATE
                .multiblock("heat_chemical_reactor", HeatChemicalReactorMachine::new)
                .rotationState(RotationState.ALL)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(NativeHeatProcessing.recipeModifier(HeatChemicalReactorMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatChemicalReactorMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/chemical_reactor"))
                .register();

        // Native HU heat distillation tower: the source stacked 3x3 tower with a repeatable
        // tank-wall body. Its fluid outputs are pooled by the generic workable recipe logic, so the
        // native distillation-tower logic (which trims fractions to the available hatch count) is
        // deliberately not used. Non-Y-axis facing keeps the structure upright and the generated
        // front-facing blockstate matches the two native overlays already shipped in GTM.
        HEAT_DISTILLATION_TOWER = GTSteamModern.REGISTRATE
                .multiblock("heat_distillation_tower", HeatDistillationTowerMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(CoalHeatRecipes.HEAT_DISTILLATION_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(NativeHeatProcessing.recipeModifier(HeatDistillationTowerMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatDistillationTowerMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/multiblock/distillation_tower"))
                .register();

        // Native HU heat cracking unit: the source 5x3x3 shell with exactly two fluid inputs, one
        // fluid output and one heat input. Same generic HU modifier and bank handling as the tower.
        HEAT_CRACKING_UNIT = GTSteamModern.REGISTRATE
                .multiblock("heat_cracking_unit", HeatCrackingUnitMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(CoalHeatRecipes.HEAT_CRACKING_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(NativeHeatProcessing.recipeModifier(HeatCrackingUnitMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatCrackingUnitMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/multiblock/cracking_unit"))
                .register();

        // Native HU heat brewing vat: the source 5x6x5 ULV-casing vat of the brewery map. Its
        // electrical brewing recipes are converted by the shared heat converter; the steam
        // machine's equal-tail-duration rule is deliberately not applied to this thermal machine.
        HEAT_BREWING_VAT = GTSteamModern.REGISTRATE
                .multiblock("heat_brewing_vat", HeatBrewingVatMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.MACHINE_CASING_ULV)
                .recipeType(GTRecipeTypes.BREWING_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(ThermalProcessing.recipeModifier(HeatBrewingVatMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatBrewingVatMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/voltage/ulv/side"),
                        GTCEu.id("block/multiblock/pyrolyse_oven"))
                .register();

        // Native HU heat fermenter: the source 5x4x5 steel-solid shell of the fermenting map.
        // Same shared converter and HU bank handling as the vat.
        HEAT_FERMENTER = GTSteamModern.REGISTRATE
                .multiblock("heat_fermenter", HeatFermenterMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.FERMENTING_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(ThermalProcessing.recipeModifier(HeatFermenterMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatFermenterMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/multiblock/pyrolyse_oven"))
                .register();

        // Native HU heat coke oven: the source 3x3x4 pipe/firebox shell of the coke oven map.
        // Fluid outputs are the necessary adaptation so creosote and CO2 can be recovered; all
        // outputs are preserved and output voiding is refused by the controller.
        HEAT_COKE_OVEN = GTSteamModern.REGISTRATE
                .multiblock("heat_coke_oven", HeatCokeOvenMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.COKE_OVEN_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(CokeOvenThermalProcessing.recipeModifier(HeatCokeOvenMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatCokeOvenMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/multiblock/coke_oven"))
                .register();

        // Native HU heat thermal centrifuge: the source 5x3x5 firebox shell of the thermal
        // centrifuge map. Same shared HU bank handling and the source parallel limit of eight.
        HEAT_THERMAL_CENTRIFUGE = GTSteamModern.REGISTRATE
                .multiblock("heat_thermal_centrifuge", HeatThermalCentrifugeMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(
                        ThermalCentrifugeProcessing.recipeModifier(HeatThermalCentrifugeMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatThermalCentrifugeMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/thermal_centrifuge"))
                .register();

        // Native HU heat lava furnace: the 1.9 3x3x3 steel shell and the three stone/lava entries
        // of EvaporationLavaRecipes. The HU/t and temperature are declared by the recipes, so the
        // generic native modifier owns the whole thermal policy. Its only product is lava, hence
        // there is no item output ability and no energy hatch.
        HEAT_LAVA_FURNACE = GTSteamModern.REGISTRATE
                .multiblock("heat_lava_furnace", HeatLavaFurnaceMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(EvaporationLavaRecipes.HEAT_LAVA_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(NativeHeatProcessing.recipeModifier(HeatLavaFurnaceMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatLavaFurnaceMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/electric_furnace"))
                .register();

        // Native HU heat evaporation pond: the 1.9 square pond of tier 1..5. The controller
        // detects the square tier from the typed geometry and overrides getPattern; the
        // definition pattern is the tier-1 default and the five real tier previews come from the
        // machine's shapeInfos. EvaporationProcessing owns the tier parallel limit and the source
        // chance boost; the map itself declares no EU.
        HEAT_EVAPORATION_POND = GTSteamModern.REGISTRATE
                .multiblock("heat_evaporation_pond", HeatEvaporationPondMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(EvaporationLavaRecipes.HEAT_EVAPORATION_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(EvaporationProcessing.recipeModifier(), true)
                .pattern(HeatEvaporationPondMachine::pattern)
                .shapeInfos(HeatEvaporationPondMachine::shapeInfos)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/electric_furnace"))
                .register();

        // 1.9 heat steam boiler: a dynamic tank-wall box with no real recipe map.
        // HeatSteamBoilerMachine supplies the custom tick that preheats the tank and vents steam,
        // while this definition carries the shared HeatSteamBoilerStructure geometry, the
        // DUMMY_RECIPES placeholder needed to register a multiblock, and the existing
        // tank-wall/tank-overlay appearance.
        HEAT_STEAM_BOILER = GTSteamModern.REGISTRATE
                .multiblock("heat_steam_boiler", HeatSteamBoilerMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(UtilityBlocks.TANK_WALL)
                .recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .pattern(HeatSteamBoilerStructure::pattern)
                .shapeInfos(HeatSteamBoilerStructure::shapeInfos)
                .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                        "block/tank_wall"), GTCEu.id("block/multiblock/multiblock_tank"))
                .register();

        // 1.9 heat radiator: a dynamic steel/serpentine plane with no recipe map. The source has
        // no dedicated modern overlay, so the shipped thermal-centrifuge front is retained.
        HEAT_RADIATOR = GTSteamModern.REGISTRATE
                .multiblock("heat_radiator", HeatRadiatorMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .pattern(HeatRadiatorMachine::pattern)
                .shapeInfos(HeatRadiatorMachine::shapeInfos)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/thermal_centrifuge"))
                .register();

        // 1.9 heat fluid drill: the source giant steel drill with no recipe map. GTM 7.5.3 does
        // ship the fluid-drilling-rig front overlay, so that existing visual is reused.
        HEAT_FLUID_DRILL = GTSteamModern.REGISTRATE
                .multiblock("heat_fluid_drill", HeatFluidDrillMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(GTRecipeTypes.DUMMY_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .pattern(HeatFluidDrillMachine::pattern)
                .shapeInfos(HeatFluidDrillMachine::shapeInfos)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/multiblock/fluid_drilling_rig"))
                .register();

        // Native-HU heat electronic processor: eight processor entries plus the coated-board
        // entry, all owned by ElectronicHeatRecipes. It is a workable machine like the other
        // native-HU controllers, and the generic native modifier owns its HU/t and temperature.
        HEAT_ELECTRONIC_PROCESSOR = GTSteamModern.REGISTRATE
                .multiblock("heat_electronic_processor", HeatElectronicProcessorMachine::new)
                .rotationState(RotationState.NON_Y_AXIS)
                .allowExtendedFacing(false)
                .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
                .recipeType(ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES)
                .tooltips(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"))
                .recipeModifier(
                        NativeHeatProcessing.recipeModifier(HeatElectronicProcessorMachine.PARALLEL_LIMIT),
                        true)
                .pattern(HeatElectronicProcessorMachine::pattern)
                .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                        GTCEu.id("block/machines/chemical_reactor"))
                .register();

        List<MachineDefinition> singles = new ArrayList<>(SOURCE_TIERS * 6 + HATCH_TIERS * 3);
        Collections.addAll(singles, COAL_COMBUSTOR);
        Collections.addAll(singles, DENSE_COAL_COMBUSTOR);
        Collections.addAll(singles, LAVA_COMBUSTOR);
        Collections.addAll(singles, DENSE_LAVA_COMBUSTOR);
        Collections.addAll(singles, SOLAR_COMBUSTOR);
        Collections.addAll(singles, DENSE_SOLAR_COMBUSTOR);
        Collections.addAll(singles, HEAT_INPUT_HATCH);
        Collections.addAll(singles, HEAT_OUTPUT_HATCH);
        Collections.addAll(singles, ELECTRIC_HEATER);
        SINGLE_MACHINES = List.copyOf(singles);

        CONTROLLERS = List.of(HEAT_FURNACE, HEAT_ALLOY_FURNACE, HEAT_CHEMICAL_REACTOR,
                HEAT_DISTILLATION_TOWER, HEAT_CRACKING_UNIT, HEAT_BREWING_VAT, HEAT_FERMENTER,
                HEAT_COKE_OVEN, HEAT_THERMAL_CENTRIFUGE, HEAT_LAVA_FURNACE, HEAT_EVAPORATION_POND,
                HEAT_STEAM_BOILER, HEAT_RADIATOR, HEAT_FLUID_DRILL, HEAT_ELECTRONIC_PROCESSOR);
    }

    private ThermalMachines() {}

    //////////////////////////////////////
    // ***** Registration helpers ******//
    //////////////////////////////////////

    private static MachineDefinition registerSource(String id, HeatSourceProfile profile,
                                                    Function<IMachineBlockEntity, MetaMachine> factory) {
        return GTSteamModern.REGISTRATE
                .machine(id, factory)
                .tier(profile.tier())
                .rotationState(RotationState.NON_Y_AXIS)
                .tooltips(sourceTooltips(profile))
                .modelProperty(GTMachineModelProperties.IS_FORMED, false)
                .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/" + id))
                .register();
    }

    private static MachineDefinition registerElectricHeater(int tier) {
        String id = GTValues.VN[tier].toLowerCase(Locale.ROOT) + "_electric_heater";
        return GTSteamModern.REGISTRATE
                .machine(id, holder -> new ElectricHeaterMachine(holder, tier))
                .tier(tier)
                .rotationState(RotationState.NON_Y_AXIS)
                .workableTieredHullModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                        "block/machines/electric_heater"))
                .tooltips(Component.translatable("stellar_quantum_steam.machine.electric_heater.conversion", GTValues.V[tier]),
                        Component.translatable("stellar_quantum_steam.machine.heat_hatch.stats",
                                HeatHatchMachine.capacityForTier(tier), HeatHatchMachine.maxTemperatureForTier(tier),
                                HeatHatchMachine.flowLimitForTier(tier)),
                        Component.translatable("stellar_quantum_steam.machine.heat_output_hatch.tooltip"),
                        tier == GTValues.ULV
                                ? Component.translatable("stellar_quantum_steam.machine.electric_heater.ulv_temperature")
                                : Component.translatable("stellar_quantum_steam.machine.electric_heater.heating", 10 * tier))
                .conditionalTooltip(Component.translatable("stellar_quantum_steam.machine.electric_heater.port_recipe"),
                        tier == GTValues.ULV || tier > GTValues.IV)
                .register();
    }

    private static MachineDefinition registerHeatHatch(int tier, boolean isExport) {
        String id = GTValues.VN[tier].toLowerCase(Locale.ROOT) +
                (isExport ? "_heat_output_hatch" : "_heat_input_hatch");
        var builder = GTSteamModern.REGISTRATE
                .machine(id, holder -> new HeatHatchMachine(holder, tier, isExport))
                .tier(tier)
                .rotationState(RotationState.ALL)
                .abilities(isExport ? OUTPUT_HEAT : INPUT_HEAT)
                .modelProperty(GTMachineModelProperties.IS_FORMED, false)
                // Every hatch tier reuses the existing heat hatch model.
                .simpleModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/heat_hatch"));
        // One shared stats key with the real tier values, so every tier's tooltip is accurate.
        builder.tooltips(Component.translatable("stellar_quantum_steam.machine.heat_hatch.stats",
                HeatHatchMachine.capacityForTier(tier), HeatHatchMachine.maxTemperatureForTier(tier),
                HeatHatchMachine.flowLimitForTier(tier)));
        if (isExport) {
            builder.tooltips(Component.translatable("stellar_quantum_steam.machine.heat_output_hatch.tooltip"));
        } else {
            builder.tooltips(Component.translatable("stellar_quantum_steam.machine.heat_input_hatch.tooltip"),
                    Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"));
        }
        return builder.register();
    }

    private static List<Component> sourceTooltips(HeatSourceProfile profile) {
        List<Component> tooltips = new ArrayList<>();
        tooltips.add(Component.translatable("stellar_quantum_steam.machine.heat_source.kind." +
                profile.kind().name().toLowerCase(Locale.ROOT)));
        if (profile.dense()) {
            tooltips.add(Component.translatable("stellar_quantum_steam.machine.heat_source.dense"));
        }
        tooltips.add(Component.translatable("stellar_quantum_steam.machine.heat_source.stats",
                profile.capacity(), profile.maxTemperature(), profile.outputLimit(),
                profile.baseHeatOutput(), profile.heatPerFuelStep(), profile.temperaturePerFuelStep()));
        tooltips.add(Component.translatable(profile.outputsUpwards()
                ? "stellar_quantum_steam.machine.heat_source.output_up"
                : "stellar_quantum_steam.machine.heat_source.output_rear"));
        tooltips.add(Component.translatable("stellar_quantum_steam.machine.heat.startup_hint"));
        return tooltips;
    }

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }
}
