package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.UlvGenerators;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class UlvGeneratorTest {
    private static final int ULV_EUT = 8;
    private static final int ULV_CAPACITY = 8 * 64;

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void burnsSteamInUlvSteamTurbine(GameTestHelper helper) {
        runFuel(helper, "ulv_steam_turbine", id("ulv_steam_turbine_fuels/steam"),
                GTMaterials.Steam.getFluid(160), 10, GTMaterials.DistilledWater.getFluid(1));
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void burnsNaturalGasInUlvGasTurbine(GameTestHelper helper) {
        runFuel(helper, "ulv_gas_turbine", id("ulv_gas_turbine_fuels/natural_gas"),
                GTMaterials.NaturalGas.getFluid(8), 20, null);
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void burnsRawOilInUlvCombustionGenerator(GameTestHelper helper) {
        runFuel(helper, "ulv_combustion_generator", id("ulv_combustion_generator_fuels/raw_oil"),
                GTMaterials.RawOil.getFluid(16), 15, null);
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void burnsBiomassInUlvSemiFluidGenerator(GameTestHelper helper) {
        runFuel(helper, "ulv_semi_fluid_generator", id("ulv_semi_fluid_generator_fuels/biomass"),
                GTMaterials.Biomass.getFluid(4), 4, null);
    }

    @GameTest(template = "empty")
    public static void registersAllGenerateRecipesGasTurbineFuels(GameTestHelper helper) {
        // The three GTSteam fuel gases keep both their ULV and their LV gas turbine entries.
        for (String gas : new String[]{"methane_rich_gas", "ethylene_rich_gas", "synthesis_gas"}) {
            GTRecipe ulv = (GTRecipe) helper.getLevel().getRecipeManager()
                    .byKey(id("ulv_gas_turbine_fuels/" + gas)).orElseThrow();
            helper.assertTrue(ulv.getInputEUt().isEmpty() && ulv.getOutputEUt().getTotalEU() == ULV_EUT,
                    gas + " must generate 8 EU/t in the ULV gas turbine");
            GTRecipe lv = (GTRecipe) helper.getLevel().getRecipeManager()
                    .byKey(ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "gas_turbine/" + gas))
                    .orElseThrow();
            helper.assertTrue(lv.getInputEUt().isEmpty() && lv.getOutputEUt().getTotalEU() == 32,
                    gas + " must generate 32 EU/t in the LV gas turbine");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void doesNotEatFuelWhenOutputIsSaturated(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        MachineDefinition definition = find("ulv_steam_turbine");
        helper.setBlock(pos, definition.getBlock());
        SimpleGeneratorMachine machine = (SimpleGeneratorMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        helper.assertTrue(machine.energyContainer.getEnergyCapacity() == ULV_CAPACITY,
                "Unexpected generator buffer " + machine.energyContainer.getEnergyCapacity());
        machine.energyContainer.setEnergyStored(ULV_CAPACITY);
        helper.assertTrue(machine.importFluids.fill(GTMaterials.Steam.getFluid(160), FluidAction.EXECUTE) == 160,
                "The generator must accept the full fuel batch");
        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(machine.getRecipeLogic().isWorking(),
                            "A generator with a full energy buffer must not start burning fuel");
                    helper.assertTrue(machine.importFluids.getFluidInTank(0).getAmount() == 160,
                            "A full output buffer must not consume fuel, left "
                                    + machine.importFluids.getFluidInTank(0).getAmount());
                    helper.assertTrue(machine.energyContainer.getEnergyStored() == ULV_CAPACITY,
                            "The saturated buffer must stay full");
                })
                .thenSucceed();
    }

    @GameTest(template = "lignite_stone_sample", timeoutTicks = 300)
    public static void keepsFuelAndProgressAcrossSave(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        MachineDefinition definition = find("ulv_steam_turbine");
        helper.setBlock(pos, definition.getBlock());
        SimpleGeneratorMachine machine = (SimpleGeneratorMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        machine.energyContainer.setEnergyStored(ULV_CAPACITY - 64);
        helper.assertTrue(machine.importFluids.fill(GTMaterials.Steam.getFluid(320), FluidAction.EXECUTE) == 320,
                "The generator must accept two steam batches");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for the steam turbine to start"))
                .thenIdle(3)
                .thenExecute(() -> {
                    int remainingFuel = machine.importFluids.getFluidInTank(0).getAmount();
                    int progress = machine.getRecipeLogic().getProgress();
                    helper.assertTrue(remainingFuel == 160, "One batch must be held by the running recipe");
                    helper.assertTrue(progress > 0, "The recipe must have progressed");
                    CompoundTag saved = helper.getLevel().getBlockEntity(helper.absolutePos(pos))
                            .saveWithoutMetadata();

                    helper.setBlock(pos, Blocks.AIR);
                    helper.setBlock(pos, definition.getBlock());
                    SimpleGeneratorMachine restored = (SimpleGeneratorMachine) MetaMachine.getMachine(
                            helper.getLevel(), helper.absolutePos(pos));
                    helper.getLevel().getBlockEntity(helper.absolutePos(pos)).load(saved);
                    helper.assertTrue(restored.importFluids.getFluidInTank(0).getAmount() == remainingFuel,
                            "Loading a saved generator must keep the unburned fuel, found "
                                    + restored.importFluids.getFluidInTank(0).getAmount());
                    helper.assertTrue(restored.getRecipeLogic().getProgress() >= progress,
                            "Loading a saved generator must keep the running recipe progress");
                })
                .thenSucceed();
    }

    private static void runFuel(GameTestHelper helper, String machine, ResourceLocation recipeId,
                                FluidStack fuel, int duration, FluidStack product) {
        BlockPos pos = new BlockPos(0, 1, 0);
        MachineDefinition definition = find(machine);
        helper.setBlock(pos, definition.getBlock());
        SimpleGeneratorMachine generator = (SimpleGeneratorMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        helper.assertTrue(generator.energyContainer.getOutputVoltage() == ULV_EUT,
                machine + " must output 8 V");
        helper.assertTrue(generator.importFluids.fill(fuel.copy(), FluidAction.EXECUTE) == fuel.getAmount(),
                machine + " must accept its fuel");
        // fullModifyRecipe trims outputs to the machine's (zero) material output limits, so the
        // complete byproduct can only be checked on the original recipe from the recipe manager.
        GTRecipe original = (GTRecipe) helper.getLevel().getRecipeManager().byKey(recipeId).orElseThrow();
        List<FluidStack> recipeProducts = RecipeHelper.getOutputFluids(original);
        if (product == null) {
            helper.assertTrue(recipeProducts.isEmpty(), machine + " must have no fluid byproduct");
        } else {
            helper.assertTrue(recipeProducts.size() == 1 && recipeProducts.get(0).isFluidEqual(product) &&
                            recipeProducts.get(0).getAmount() == product.getAmount(),
                    "The fuel recipe must keep " + product + " as a complete byproduct, found " + recipeProducts);
        }
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(generator.energyContainer.getEnergyStored() == 0,
                        "The generator must start empty"))
                .thenWaitUntil(() -> helper.assertTrue(generator.getRecipeLogic().isWorking(),
                        "Waiting for " + machine + " to burn its fuel"))
                .thenExecute(() -> {
                    GTRecipe recipe = generator.getRecipeLogic().getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.id.equals(recipeId),
                            "Unexpected fuel recipe in " + machine + ": "
                                    + (recipe == null ? "none" : recipe.id));
                    helper.assertTrue(recipe.getInputEUt().isEmpty(),
                            "Generator fuel recipes must not consume EU");
                    helper.assertTrue(recipe.getOutputEUt().getTotalEU() == ULV_EUT,
                            "Fuel must generate exactly 8 EU/t, found " + recipe.getOutputEUt().getTotalEU());
                    helper.assertTrue(recipe.duration == duration, "Unexpected fuel duration " + recipe.duration);
                    helper.assertTrue(RecipeHelper.getOutputFluids(recipe).isEmpty(),
                            machine + " must run the recipe with material outputs trimmed (voided)");
                })
                .thenWaitUntil(() -> helper.assertTrue(!generator.getRecipeLogic().isWorking() &&
                                generator.energyContainer.getEnergyStored() >= (long) ULV_EUT * duration,
                        "Waiting for " + machine + " to finish its fuel"))
                .thenExecute(() -> {
                    helper.assertTrue(generator.energyContainer.getEnergyStored() == (long) ULV_EUT * duration,
                            machine + " must generate " + ULV_EUT * duration + " EU, found "
                                    + generator.energyContainer.getEnergyStored());
                    helper.assertTrue(generator.importFluids.getFluidInTank(0).getAmount() == 0,
                            machine + " must consume exactly one fuel batch, left "
                                    + generator.importFluids.getFluidInTank(0).getAmount());
                    // GTM's generator rule: zero material output limits trim the outputs away.
                    helper.assertTrue(generator.getDefinition().getRecipeOutputLimits()
                                    .getOrDefault(ItemRecipeCapability.CAP, -1) == 0 &&
                                    generator.getDefinition().getRecipeOutputLimits()
                                            .getOrDefault(FluidRecipeCapability.CAP, -1) == 0,
                            machine + " must keep GTM's zero item/fluid output limits");
                    assertNoStoredProducts(helper, generator, machine);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void generatesEightEUtPerTickForTwoSteamBatchesAndVoidsWater(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        MachineDefinition definition = find("ulv_steam_turbine");
        helper.setBlock(pos, definition.getBlock());
        SimpleGeneratorMachine generator = (SimpleGeneratorMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        helper.assertTrue(generator.importFluids.fill(GTMaterials.Steam.getFluid(320), FluidAction.EXECUTE) == 320,
                "The steam turbine must accept two steam batches");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(generator.getRecipeLogic().isWorking(),
                        "Waiting for the first steam batch"))
                .thenWaitUntil(() -> helper.assertTrue(generator.energyContainer.getEnergyStored() >= 80,
                        "Waiting for the first 80 EU"))
                .thenWaitUntil(() -> helper.assertTrue(generator.energyContainer.getEnergyStored() >= 160,
                        "Waiting for the second batch, the turbine must not clog on distilled water"))
                .thenExecute(() -> {
                    helper.assertTrue(generator.energyContainer.getEnergyStored() == 160,
                            "Two batches must generate exactly 160 EU, found "
                                    + generator.energyContainer.getEnergyStored());
                    helper.assertTrue(generator.importFluids.getFluidInTank(0).getAmount() == 0,
                            "Both 160 mB steam batches must be consumed");
                    assertNoStoredProducts(helper, generator, "ulv_steam_turbine");
                    helper.assertTrue(generator.getRecipeLogic().isIdle(),
                            "The turbine must settle idle instead of waiting for a fluid output");
                })
                .thenSucceed();
    }

    private static void assertNoStoredProducts(GameTestHelper helper, SimpleGeneratorMachine generator,
                                               String machine) {
        for (int tank = 0; tank < generator.exportFluids.getTanks(); tank++) {
            helper.assertTrue(generator.exportFluids.getFluidInTank(tank).isEmpty(),
                    machine + " must not accumulate fluid byproducts, tank " + tank + " holds "
                            + generator.exportFluids.getFluidInTank(tank));
        }
        for (int slot = 0; slot < generator.exportItems.getSlots(); slot++) {
            helper.assertTrue(generator.exportItems.getStackInSlot(slot).isEmpty(),
                    machine + " must not accumulate item byproducts");
        }
    }

    private static MachineDefinition find(String path) {
        return UlvGenerators.DEFINITIONS.stream().filter(definition -> definition.getId().getPath().equals(path))
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing generator " + path));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
    }
}

