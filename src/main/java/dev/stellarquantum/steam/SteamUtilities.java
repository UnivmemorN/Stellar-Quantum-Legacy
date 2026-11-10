package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockShapeInfo;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

import static com.gregtechceu.gtceu.api.pattern.Predicates.abilities;
import static com.gregtechceu.gtceu.api.pattern.Predicates.blocks;

/**
 * Machine definitions for the four 1.9 non-thermal utility multiblocks.
 *
 * <p>The solar boiler and large fluid tank use a runtime pattern because their extents are read
 * from the world; the shape infos below are the smallest valid north-facing structures and are
 * what EMI shows. The steam water pump and scalable storage use fixed patterns.</p>
 */
public final class SteamUtilities {
    public static final MultiblockMachineDefinition STEAM_SOLAR_BOILER = PartCasing.STEAM.register(GTSteamModern.REGISTRATE
            .multiblock("steam_solar_boiler", SteamSolarBoilerMachine::new)
            .rotationState(RotationState.NON_Y_AXIS)
            .allowExtendedFacing(false)
            .appearanceBlock(GTBlocks.MACHINE_CASING_ULV)
            .recipeType(GTRecipeTypes.DUMMY_RECIPES)
            .pattern(definition -> SteamSolarBoilerMachine.createPattern(definition, 3, 3))
            .shapeInfo(SteamUtilities::solarBoilerShape)
            .workableCasingModel(GTCEu.id("block/casings/voltage/ulv/side"),
                    GTCEu.id("block/multiblock/generator/large_steel_boiler")));

    public static final MultiblockMachineDefinition STEAM_WATER_PUMP = GTSteamModern.REGISTRATE
            .multiblock("steam_water_pump", SteamWaterPumpMachine::new)
            .rotationState(RotationState.NON_Y_AXIS)
            .allowExtendedFacing(false)
            .appearanceBlock(GTBlocks.CASING_BRONZE_BRICKS)
            .recipeType(GTRecipeTypes.DUMMY_RECIPES)
            .pattern(SteamUtilities::waterPumpPattern)
            .shapeInfo(SteamUtilities::waterPumpShape)
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_bronze_plated_bricks"),
                    GTCEu.id("block/multiblock/primitive_pump"))
            .register();

    public static final MultiblockMachineDefinition LARGE_FLUID_TANK = GTSteamModern.REGISTRATE
            .multiblock("large_fluid_tank", LargeFluidTankMachine::new)
            .rotationState(RotationState.NON_Y_AXIS)
            .allowExtendedFacing(false)
            .appearanceBlock(UtilityBlocks.TANK_WALL)
            .recipeType(GTRecipeTypes.DUMMY_RECIPES)
            .pattern(definition -> LargeFluidTankMachine.createPattern(definition, 3, 3, 3))
            .shapeInfo(SteamUtilities::largeFluidTankShape)
            .workableCasingModel(ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "block/tank_wall"),
                    GTCEu.id("block/multiblock/multiblock_tank"))
            .register();

    public static final MultiblockMachineDefinition SCALABLE_STORAGE = GTSteamModern.REGISTRATE
            .multiblock("scalable_storage", ScalableStorageMachine::new)
            .rotationState(RotationState.NON_Y_AXIS)
            .allowExtendedFacing(false)
            .appearanceBlock(GTBlocks.CASING_STEEL_SOLID)
            .recipeType(GTRecipeTypes.DUMMY_RECIPES)
            .pattern(SteamUtilities::scalableStoragePattern)
            .shapeInfo(SteamUtilities::scalableStorageShape)
            .workableCasingModel(GTCEu.id("block/casings/solid/machine_casing_solid_steel"),
                    GTCEu.id("block/machines/bender"))
            .register();

    private SteamUtilities() {}

    public static void init() {
        // Loading this class registers the definitions during GTM's machine registry event.
    }

    private static com.gregtechceu.gtceu.api.pattern.BlockPattern waterPumpPattern(
            MultiblockMachineDefinition definition) {
        TraceabilityPredicate chamber = blocks(GTBlocks.CASING_BRONZE_BRICKS.get())
                .or(Predicates.machines(GTMachines.FLUID_EXPORT_HATCH[0],
                        GTMachines.FLUID_EXPORT_HATCH[1]).setExactLimit(1))
                .or(Predicates.machines(GTMachines.STEAM_HATCH).setExactLimit(1));
        return FactoryBlockPattern.start()
                .aisle("A   A", "A   A", "BBBBB", "A   A", "A   A", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " CCC ", " CCC ", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " CCC ", " CCC ", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " CSC ", " CCC ", "BBBBB")
                .aisle("A   A", "A   A", "BBBBB", "A   A", "A   A", "BBBBB")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('A', Predicates.frames(GTMaterials.TreatedWood))
                .where('B', blocks(GTBlocks.TREATED_WOOD_PLANK.get()))
                .where('C', chamber)
                .where(' ', Predicates.any())
                .build();
    }

    private static com.gregtechceu.gtceu.api.pattern.BlockPattern scalableStoragePattern(
            MultiblockMachineDefinition definition) {
        TraceabilityPredicate casing = blocks(GTBlocks.CASING_STEEL_SOLID.get())
                .or(abilities(PartAbility.IMPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(4)
                        .setPreviewCount(1))
                .or(abilities(PartAbility.EXPORT_ITEMS).setMinGlobalLimited(1).setMaxGlobalLimited(4)
                        .setPreviewCount(1));
        return FactoryBlockPattern.start()
                .aisle("CCC", "CCC", "CCC")
                .aisle("CCC", "CCC", "CCC")
                .aisle("CCC", "CSC", "CCC")
                .where('S', Predicates.controller(blocks(definition.getBlock())))
                .where('C', casing)
                .build();
    }

    private static MultiblockShapeInfo solarBoilerShape(MultiblockMachineDefinition definition) {
        return MultiblockShapeInfo.builder()
                .aisle("ISE")
                .aisle("CXC")
                .aisle("CCC")
                .where('S', definition.get(), Direction.NORTH)
                .where('I', GTMachines.FLUID_IMPORT_HATCH[0].get(), Direction.NORTH)
                .where('E', GTMachines.FLUID_EXPORT_HATCH[0].get(), Direction.NORTH)
                .where('C', GTBlocks.MACHINE_CASING_ULV.get())
                .where('X', UtilityBlocks.SOLAR_COLLECTOR.get())
                .build();
    }

    private static MultiblockShapeInfo waterPumpShape(MultiblockMachineDefinition definition) {
        var frame = ChemicalHelper.getBlock(TagPrefix.frameGt, GTMaterials.TreatedWood);
        return MultiblockShapeInfo.builder()
                .aisle("A   A", "A   A", "BBBBB", "A   A", "A   A", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " CSC ", " CCC ", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " HFC ", " CCC ", "BBBBB")
                .aisle("     ", "     ", "BBBBB", " CCC ", " CCC ", "BBBBB")
                .aisle("A   A", "A   A", "BBBBB", "A   A", "A   A", "BBBBB")
                .where('S', definition.get(), Direction.NORTH)
                .where('H', GTMachines.STEAM_HATCH.get(), Direction.NORTH)
                .where('F', GTMachines.FLUID_EXPORT_HATCH[0].get(), Direction.NORTH)
                .where('A', frame)
                .where('B', GTBlocks.TREATED_WOOD_PLANK.get())
                .where('C', GTBlocks.CASING_BRONZE_BRICKS.get())
                .where(' ', Blocks.AIR)
                .build();
    }

    private static MultiblockShapeInfo largeFluidTankShape(MultiblockMachineDefinition definition) {
        return MultiblockShapeInfo.builder()
                .aisle("CSC", "CFC", "CCC")
                .aisle("CCC", "C#C", "CEC")
                .aisle("CCC", "CCC", "CCC")
                .where('S', definition.get(), Direction.NORTH)
                .where('F', GTMachines.FLUID_IMPORT_HATCH[0].get(), Direction.NORTH)
                .where('E', GTMachines.FLUID_EXPORT_HATCH[0].get(), Direction.NORTH)
                .where('C', UtilityBlocks.TANK_WALL.get())
                .where('#', Blocks.AIR)
                .build();
    }

    private static MultiblockShapeInfo scalableStorageShape(MultiblockMachineDefinition definition) {
        return MultiblockShapeInfo.builder()
                .aisle("CIC", "CSC", "COC")
                .aisle("CCC", "CCC", "CCC")
                .aisle("CCC", "CCC", "CCC")
                .where('S', definition.get(), Direction.NORTH)
                .where('I', GTMachines.ITEM_IMPORT_BUS[0].get(), Direction.NORTH)
                .where('O', GTMachines.ITEM_EXPORT_BUS[0].get(), Direction.NORTH)
                .where('C', GTBlocks.CASING_STEEL_SOLID.get())
                .build();
    }
}
