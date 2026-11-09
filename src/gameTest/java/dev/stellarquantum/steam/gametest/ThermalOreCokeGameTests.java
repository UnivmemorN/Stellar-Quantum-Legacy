package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable.VoidingMode;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.HeatCokeOvenMachine;
import dev.stellarquantum.steam.HeatThermalCentrifugeMachine;
import dev.stellarquantum.steam.PrimitiveFuels;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Gameplay-level tests of the heat coke oven and heat thermal centrifuge additions.
 *
 * <p>Every structure comes from the shipped production NBT. The recipe-law fixtures drive the real
 * adapters through the controller definition's modifier, while the end-to-end cases load real
 * inputs into the real buses and let the real recipe logic run. The high-HU thermal-centrifuge
 * fixtures use a fresh EV heat-input hatch (131072 HU) so a P8 batch (96000 HU) can never starve;
 * the shipped LV hatch is still what the pure-formation case checks first.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalOreCokeGameTests {

    @GameTest(template = CoalTestRig.EMPTY)
    public static void newControllersShowEachDescriptionAndTheSharedHintExactlyOnce(
            GameTestHelper helper) {
        String startupKey = "stellar_quantum_steam.machine.heat.startup_hint";
        String startup = net.minecraft.network.chat.Component.translatable(startupKey).getString();
        helper.assertFalse(startup.equals(startupKey), "Missing translation " + startupKey);
        for (var definition : List.of(ThermalMachines.HEAT_COKE_OVEN,
                ThermalMachines.HEAT_THERMAL_CENTRIFUGE)) {
            String path = definition.getId().getPath();
            String key = "stellar_quantum_steam.machine." + path + ".tooltip";
            String description = net.minecraft.network.chat.Component.translatable(key).getString();
            helper.assertFalse(description.equals(key), "Missing translation " + key);
            for (var flag : new net.minecraft.world.item.TooltipFlag[] {
                    net.minecraft.world.item.TooltipFlag.NORMAL,
                    net.minecraft.world.item.TooltipFlag.ADVANCED }) {
                var lines = definition.asStack().getTooltipLines(null, flag).stream()
                        .map(net.minecraft.network.chat.Component::getString).toList();
                helper.assertTrue(lines.stream().filter(description::equals).count() == 1,
                        "Expected one " + path + " description with " + flag + ", found " +
                                lines.stream().filter(description::equals).count());
                helper.assertTrue(lines.stream().filter(startup::equals).count() == 1,
                        "Expected one shared startup hint on " + path + " with " + flag +
                                ", found " + lines.stream().filter(startup::equals).count());
            }
        }
        helper.succeed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void bothBlueprintsFormWithPureLvPartsThenAcceptHvEvFixtures(GameTestHelper helper) {
        var coke = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.LV);
        var centrifuge = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN,
                GTValues.LV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        coke.machine().isFormed() && centrifuge.machine().isFormed(),
                        "Waiting for both shipped LV blueprints; " + coke.describe() + "; " +
                                centrifuge.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(coke.heat().getHeatCapacity() == 2048,
                            "The shipped LV coke hatch must hold 2048 HU, found " +
                                    coke.heat().getHeatCapacity());
                    helper.assertTrue(centrifuge.heat().getHeatCapacity() == 2048,
                            "The shipped LV centrifuge hatch must hold 2048 HU, found " +
                                    centrifuge.heat().getHeatCapacity());
                    helper.assertTrue(coke.machine().getHeatBank().getContainers().size() == 1 &&
                                    centrifuge.machine().getHeatBank().getContainers().size() == 1,
                            "Each real controller must pool exactly its one heat hatch");
                    assertNoEnergyPorts(helper, coke.machine(), "heat coke oven");
                    assertNoEnergyPorts(helper, centrifuge.machine(), "heat thermal centrifuge");
                    helper.assertTrue(CoalTestRig.partCount(coke.machine(),
                                    HeatCokeOvenMachine.class) >= 0,
                            "unreachable");
                })
                .thenExecute(() -> {
                    helper.setBlock(OreCokeTestRig.COKE_ORIGIN.offset(OreCokeTestRig.COKE_HEAT),
                            CoalTestRig.facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.HV]
                                    .getBlock(), net.minecraft.core.Direction.WEST));
                    helper.setBlock(OreCokeTestRig.CENTRIFUGE_ORIGIN.offset(
                                    OreCokeTestRig.CENTRIFUGE_HEAT),
                            CoalTestRig.facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.EV]
                                    .getBlock(), net.minecraft.core.Direction.WEST));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        coke.heat().getHeatCapacity() == 32768 &&
                                centrifuge.heat().getHeatCapacity() == 131072,
                        "Waiting for the upgraded heat hatches; " + coke.describe() + "; " +
                                centrifuge.describe()))
                .thenExecute(() -> {
                    coke.fixtureHeat(32768, 1073);
                    centrifuge.fixtureHeat(131072, 1073);
                    helper.assertTrue(coke.bank().getTemperature() == 1073 &&
                                    centrifuge.bank().getTemperature() == 1073,
                            "Both real banks must follow the upgraded real hatches");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void invalidPipeFireboxShellEnergyAndExtraHeatPartsAreRejected(GameTestHelper helper) {
        var coke = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.LV);
        var centrifuge = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN,
                GTValues.LV);
        BlockPos cokeFirebox = OreCokeTestRig.COKE_ORIGIN.offset(OreCokeTestRig.COKE_FIREBOX);
        BlockPos cokePipe = OreCokeTestRig.COKE_ORIGIN.offset(OreCokeTestRig.COKE_PIPE);
        BlockPos cokeShell = OreCokeTestRig.COKE_ORIGIN.offset(OreCokeTestRig.COKE_SHELL);
        BlockPos centFirebox = OreCokeTestRig.CENTRIFUGE_ORIGIN.offset(
                OreCokeTestRig.CENTRIFUGE_FIREBOX);
        BlockPos centShell = OreCokeTestRig.CENTRIFUGE_ORIGIN.offset(OreCokeTestRig.CENTRIFUGE_SHELL);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        coke.machine().isFormed() && centrifuge.machine().isFormed(),
                        "Waiting for both valid blueprints before breaking parts"))
                .thenExecute(() -> {
                    // Pipe where the source requires a firebox.
                    helper.setBlock(cokeFirebox, GTBlocks.CASING_STEEL_PIPE.get().defaultBlockState());
                    helper.assertFalse(coke.machine().checkPatternWithLock(),
                            "A steel pipe in the coke firebox cells must be rejected");
                    helper.setBlock(cokeFirebox, GTBlocks.FIREBOX_STEEL.get().defaultBlockState());
                    // Firebox where a pipe belongs.
                    helper.setBlock(cokePipe, GTBlocks.FIREBOX_STEEL.get().defaultBlockState());
                    helper.assertFalse(coke.machine().checkPatternWithLock(),
                            "A steel firebox in the coke pipe cells must be rejected");
                    helper.setBlock(cokePipe, GTBlocks.CASING_STEEL_PIPE.get().defaultBlockState());
                    // A hole in the steel shell.
                    helper.setBlock(cokeShell, Blocks.AIR.defaultBlockState());
                    helper.assertFalse(coke.machine().checkPatternWithLock(),
                            "A missing coke shell block must be rejected");
                    helper.setBlock(cokeShell, GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
                    // An energy hatch is never an accepted casing ability.
                    helper.setBlock(cokeShell, CoalTestRig.facing(
                            com.gregtechceu.gtceu.common.data.GTMachines.ENERGY_INPUT_HATCH[GTValues.LV]
                                    .getBlock(), net.minecraft.core.Direction.NORTH));
                    helper.assertFalse(coke.machine().checkPatternWithLock(),
                            "An energy input hatch in the coke shell must be rejected");
                    helper.setBlock(cokeShell, GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
                    // Exactly one heat input: a second one is invalid.
                    helper.setBlock(cokeShell, CoalTestRig.facing(
                            ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock(),
                            net.minecraft.core.Direction.WEST));
                    helper.assertFalse(coke.machine().checkPatternWithLock(),
                            "A second coke heat input hatch must be rejected");
                    helper.setBlock(cokeShell, GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
                    helper.assertTrue(coke.machine().checkPatternWithLock(),
                            "Restoring the production shell must make the coke pattern valid again");
                    // The same rejection law on the centrifuge: firebox is mandatory.
                    helper.setBlock(centFirebox, Blocks.AIR.defaultBlockState());
                    helper.assertFalse(centrifuge.machine().checkPatternWithLock(),
                            "A missing centrifuge firebox must be rejected");
                    helper.setBlock(centFirebox, GTBlocks.FIREBOX_STEEL.get().defaultBlockState());
                    helper.setBlock(centShell, Blocks.AIR.defaultBlockState());
                    helper.assertFalse(centrifuge.machine().checkPatternWithLock(),
                            "A missing centrifuge shell block must be rejected");
                    helper.setBlock(centShell, GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
                    helper.assertTrue(centrifuge.machine().checkPatternWithLock(),
                            "Restoring the production shell must make the centrifuge pattern valid");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 400)
    public static void cokeRawZeroRecipesKeepTheirNativeLedgerAndModifierAnchors(GameTestHelper helper) {
        GTRecipe cactus = OreCokeTestRig.addonRecipe(helper, "coke_oven/cactus_charcoal");
        GTRecipe cactusCoal = OreCokeTestRig.addonRecipe(helper, "coke_oven/cactus_coal");
        GTRecipe sugarCoal = OreCokeTestRig.addonRecipe(helper, "coke_oven/sugar_coal");
        GTRecipe calcite = OreCokeTestRig.addonRecipe(helper, "coke_oven/calcite_to_quicklime");
        assertRawZeroRecipe(helper, cactus, 500, Items.CACTUS, 1,
                PrimitiveFuels.CACTUS_CHARCOAL.get(), 1, GTMaterials.Creosote, 30);
        assertRawZeroRecipe(helper, cactusCoal, 500, PrimitiveFuels.CACTUS_CHARCOAL.get(), 1,
                PrimitiveFuels.CACTUS_COAL.get(), 1, GTMaterials.Creosote, 30);
        assertRawZeroRecipe(helper, sugarCoal, 600, PrimitiveFuels.SUGAR_CHARCOAL.get(), 1,
                PrimitiveFuels.SUGAR_COAL.get(), 1, GTMaterials.Creosote, 30);
        helper.assertTrue(calcite.duration == 200,
                "calcite_to_quicklime must stay 200 ticks, found " + calcite.duration);
        helper.assertTrue(calcite.getInputEUt().isEmpty() && calcite.getOutputEUt().isEmpty(),
                "The native coke recipes must have no EU capability");
        helper.assertTrue(CoalTestRig.inputItem(calcite,
                        ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite).getItem()) == 5,
                "calcite_to_quicklime must consume five calcite dust");
        helper.assertTrue(CoalTestRig.outputItem(calcite,
                        ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem()) == 2,
                "calcite_to_quicklime must output two quicklime dust");
        helper.assertTrue(CoalTestRig.outputFluid(calcite,
                        GTMaterials.CarbonDioxide.getFluid(1).getFluid()) == 1000,
                "calcite_to_quicklime must output 1000 mB CO2");

        var rig = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.EV);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the coke oven heat-law fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.loadItem(new ItemStack(Items.CACTUS, 8));
                    assertCokeModifier(helper, rig, cactus, 373, 500, 7L, 373, 4);
                    assertCokeModifier(helper, rig, cactus, 573, 450, 7L, 373, 4);
                    assertCokeModifier(helper, rig, cactus, 873, 202, 7L, 473, 4);
                    assertCokeModifier(helper, rig, cactus, 1073, 101, 16L, 673, 4);
                    assertCokeModifier(helper, rig, cactus, 1273, 50, 64L, 873, 4);
                    helper.assertTrue(cactus.duration == 500 && cactus.getInputEUt().isEmpty(),
                            "The modifier must never mutate the manager's raw-zero recipe");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1200)
    public static void cokeRunsRealP4AndTailThenRefusesStalledOutputsAndVoiding(GameTestHelper helper) {
        var rig = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.EV);
        int[] batch = { 0 };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the coke oven batch fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(32768, 873);
                    rig.loadItem(new ItemStack(Items.CACTUS, 4));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the P4 coke batch; " + rig.describe()))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.parallels == 4,
                            "Four cactus must run four actual parallels, got " +
                                    (recipe == null ? "null" : recipe.parallels));
                    helper.assertTrue(heatInputOf(recipe) == 7L,
                            "A zero-EU P4 batch must cost the per-batch 7 HU/t, got " +
                                    heatInputOf(recipe));
                    var condition = temperatureCondition(recipe);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "The P4 batch must require 473 K, condition " + condition);
                    helper.assertTrue(rig.logic().getDuration() == 202,
                            "The P4 batch must take 202 ticks, got " + rig.logic().getDuration());
                    batch[0] = rig.logic().getDuration();
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(PrimitiveFuels.CACTUS_CHARCOAL.get()) == 4 &&
                                rig.outputFluidAmount(GTMaterials.Creosote) == 120,
                        "Waiting for four cactus charcoal and 120 mB creosote; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 0,
                            "The P4 batch must consume all four cactus");
                    // Collect the real P4 charcoal instead of leaving it in the item output bus:
                    // the tail cannot start if the bus has no room for its coal output.
                    ItemStack charcoal = extractAll(helper, rig,
                            PrimitiveFuels.CACTUS_CHARCOAL.get(), 4);
                    helper.assertTrue(charcoal.getCount() == 4,
                            "The P4 batch must really produce four cactus charcoal, got " + charcoal);
                    rig.drainOutput();
                    rig.clearItems();
                    rig.loadItem(new ItemStack(PrimitiveFuels.CACTUS_CHARCOAL.get(), 1));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the one-item coke tail; " + rig.describe()))
                .thenExecute(() -> {
                    var recipe = rig.logic().getLastRecipe();
                    helper.assertTrue(recipe.parallels == 1 && rig.logic().getDuration() == 202,
                            "The 873 K one-item tail must be P1/202t, got " + recipe.parallels + "/" +
                                    rig.logic().getDuration());
                    helper.assertTrue(heatInputOf(recipe) == 7L,
                            "The one-item tail must still cost the per-batch 7 HU/t");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(PrimitiveFuels.CACTUS_COAL.get()) == 1 &&
                                rig.outputFluidAmount(GTMaterials.Creosote) == 30,
                        "Waiting for the one cactus coal and 30 mB creosote; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(PrimitiveFuels.CACTUS_CHARCOAL.get()) == 0,
                            "The tail must consume its charcoal input");
                    rig.drainOutput();
                    rig.clearItems();
                    rig.fixtureHeat(0, 293);
                    rig.loadItem(new ItemStack(Items.CACTUS, 1));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "Zero HU must not start a coke batch; " + rig.describe());
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 1,
                            "Zero HU must not consume the cactus");
                    rig.fixtureHeat(32768, 372);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "372 K is below the 373 K floor and must not start; " + rig.describe());
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 1,
                            "A sub-floor temperature must not consume the cactus");
                    rig.fixtureHeat(32768, 873);
                    rig.fillOutputToCapacity();
                    rig.machine().setVoidingMode(VoidingMode.VOID_FLUIDS);
                    helper.assertFalse(rig.machine().canVoidRecipeOutputs(FluidRecipeCapability.CAP),
                            "The coke oven must refuse to void recipe fluid outputs even in VOID_FLUIDS");
                    helper.assertFalse(rig.machine().canVoidRecipeOutputs(ItemRecipeCapability.CAP),
                            "The coke oven must refuse to void recipe item outputs");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "A full fluid output must hold the batch; " + rig.describe());
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 1,
                            "A full fluid output must not consume the cactus");
                    rig.machine().setVoidingMode(VoidingMode.VOID_NONE);
                    rig.drainOutput();
                    rig.clearItems();
                    // Saturate all item output slots; charcoal has no room.
                    var output = rig.itemOut().getInventory();
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.STONE, 64));
                    }
                    rig.loadItem(new ItemStack(Items.CACTUS, 1));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertFalse(rig.logic().isWorking(),
                            "A full item output must hold the batch; " + rig.describe());
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 1,
                            "A full item output must not consume the cactus");
                    var output = rig.itemOut().getInventory();
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, ItemStack.EMPTY);
                    }
                    // No fluid exit: the blueprint cell becomes plain casing, so the oven may form
                    // but the creosote-bearing recipe must never be consumed.
                    helper.setBlock(OreCokeTestRig.COKE_ORIGIN.offset(OreCokeTestRig.COKE_FLUID_OUT),
                            GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState());
                    rig.clearItems();
                    rig.loadItem(new ItemStack(Items.CACTUS, 1));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().isFormed(),
                            "The no-exit blueprint must still form; " + rig.describe());
                    helper.assertFalse(rig.logic().isWorking(),
                            "Without a fluid output exit the coke recipe must not start; " +
                                    rig.describe());
                    helper.assertTrue(rig.inputItemCount(Items.CACTUS) == 1,
                            "Without a fluid exit the cactus must not be consumed");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 800)
    public static void centrifugeRunsNativeIronOreWithGuaranteedOutputsAndUnboostedChance(
            GameTestHelper helper) {
        GTRecipe nativeRecipe = OreCokeTestRig.gtRecipe(helper,
                "thermal_centrifuge/centrifuge_iron_crushed_ore_to_refined_ore");
        helper.assertTrue(nativeRecipe.duration == 400 &&
                        nativeRecipe.getInputEUt().getTotalEU() == 30L,
                "The native iron crushed-ore recipe must stay 400 ticks / 30 EU/t, found " +
                        nativeRecipe.duration + "t/" + nativeRecipe.getInputEUt().getTotalEU() + " EU");
        var rig = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN,
                GTValues.EV);
        Item crushed = OreCokeTestRig.crushedIronOre();
        Item refined = OreCokeTestRig.refinedIronOre();
        Item stone = OreCokeTestRig.stoneDust();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the centrifuge fixture; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.heat().getHeatCapacity() == OreCokeTestRig.FIXTURE_CAPACITY,
                            "The EV fixture must hold 131072 HU, found " + rig.heat().getHeatCapacity());
                    rig.loadItem(new ItemStack(crushed, 8));
                    // P4 at 873 K: 4*30 EU/t, no overclock, 120 HU/t, 873 K.
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 873);
                    var p4 = applyModifier(helper, rig, nativeRecipe);
                    helper.assertTrue(p4.parallels == 4 && p4.duration == 400,
                            "P4 at 873 K must be four parallels / 400 ticks, got " + p4.parallels +
                                    "/" + p4.duration);
                    helper.assertTrue(heatInputOf(p4) == 120L,
                            "P4 at 873 K must cost 120 HU/t, got " + heatInputOf(p4));
                    var p4Condition = temperatureCondition(p4);
                    helper.assertTrue(p4Condition != null && p4Condition.getMinKelvin() == 873,
                            "P4 at 873 K must require 873 K, condition " + p4Condition);
                    assertGuaranteedOreOutputs(helper, p4, refined, stone, 4);
                    assertChanceUntouched(helper, p4, "P4");
                    // P8 at 1073 K: 8*30 EU/t, high-HU EV fixture, 240 HU/t, 1073 K.
                    rig.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 1073);
                    var p8 = applyModifier(helper, rig, nativeRecipe);
                    helper.assertTrue(p8.parallels == 8 && p8.duration == 400,
                            "P8 at 1073 K must be eight parallels / 400 ticks, got " + p8.parallels +
                                    "/" + p8.duration);
                    helper.assertTrue(heatInputOf(p8) == 240L,
                            "P8 at 1073 K must cost 240 HU/t, got " + heatInputOf(p8));
                    var p8Condition = temperatureCondition(p8);
                    helper.assertTrue(p8Condition != null && p8Condition.getMinKelvin() == 1073,
                            "P8 at 1073 K must require 1073 K, condition " + p8Condition);
                    assertGuaranteedOreOutputs(helper, p8, refined, stone, 8);
                    assertChanceUntouched(helper, p8, "P8");
                    helper.assertTrue(nativeRecipe.duration == 400 &&
                                    nativeRecipe.getInputEUt().getTotalEU() == 30L,
                            "The adapter must not mutate the manager's native centrifuge recipe");
                    // Actual P1 at 873 K: 162 ticks / 7 HU/t / 473 K, guaranteed refined ore and stone.
                    rig.clearItems();
                    rig.drainOutput();
                    rig.loadItem(new ItemStack(crushed, 1));
                    rig.fixtureHeat(100000L, 873);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the natural P1 centrifuge batch; " + rig.describe()))
                .thenExecute(() -> {
                    var applied = rig.logic().getLastRecipe();
                    helper.assertTrue(applied.parallels == 1 && rig.logic().getDuration() == 162,
                            "P1 at 873 K must be one parallel / 162 ticks, got " + applied.parallels +
                                    "/" + rig.logic().getDuration());
                    helper.assertTrue(heatInputOf(applied) == 7L,
                            "P1 at 873 K must cost 7 HU/t, got " + heatInputOf(applied));
                    var condition = temperatureCondition(applied);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "P1 at 873 K must require 473 K, condition " + condition);
                    assertChanceUntouched(helper, applied, "actual P1");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(refined) >= 1 && rig.itemCount(stone) >= 1,
                        "Waiting for the guaranteed refined ore and stone dust; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.inputItemCount(crushed) == 0,
                            "The actual P1 batch must consume its crushed ore");
                    helper.assertTrue(nativeRecipe.duration == 400 &&
                                    nativeRecipe.getInputEUt().getTotalEU() == 30L,
                            "The native recipe fingerprint must be unchanged after actual use");
                })
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 1400)
    public static void naturalProducerPreheatsCokeAndCentrifugeBanksBeforeStaging(
            GameTestHelper helper) {
        var cokeProducer = WoodTestRig.buildSideProducer(helper,
                OreCokeTestRig.cokeProducerOrigin(OreCokeTestRig.COKE_ORIGIN));
        cokeProducer.loadCoal(32);
        WoodTestRig.SideProducerRig[] centProducer = { null };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        cokeProducer.heatHatchMachine().getHeatContainer().getTemperature() >= 873,
                        "Waiting for the coke side producer to preheat to 873 K; " +
                                cokeProducer.describe()))
                .thenExecute(() -> OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN,
                        GTValues.HV))
                .thenWaitUntil(() -> helper.assertTrue(
                        cokeBank(helper).getTemperature() >= 873,
                        "Waiting for the fresh coke bank to collect the preheated 873 K side supply"))
                .thenExecute(() -> {
                    var coke = new OreCokeTestRig.CokeRig(helper, OreCokeTestRig.COKE_ORIGIN);
                    // Only stage the material after the bank reached 873 K, not at first 473 K.
                    coke.loadItem(new ItemStack(Items.CACTUS, 1));
                })
                .thenWaitUntil(() -> helper.assertTrue(cokeLogic(helper).isWorking(),
                        "Waiting for the natural-supply coke batch; " + cokeDescribe(helper)))
                .thenExecute(() -> {
                    var applied = cokeLogic(helper).getLastRecipe();
                    helper.assertTrue(applied.parallels == 1 && cokeLogic(helper).getDuration() == 202,
                            "The natural 873 K coke batch must be P1/202t, got " + applied.parallels +
                                    "/" + cokeLogic(helper).getDuration());
                    helper.assertTrue(heatInputOf(applied) == 7L &&
                                    temperatureCondition(applied).getMinKelvin() == 473,
                            "The natural coke batch must keep 7 HU/t at 473 K");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        new OreCokeTestRig.CokeRig(helper, OreCokeTestRig.COKE_ORIGIN)
                                .itemCount(PrimitiveFuels.CACTUS_CHARCOAL.get()) == 1,
                        "Waiting for the natural coke output; " + cokeDescribe(helper)))
                .thenExecute(() -> {
                    // Second pair: centrifuge natural P1 at 873 K => 162 ticks / 7 HU/t / 473 K.
                    centProducer[0] = WoodTestRig.buildSideProducer(helper,
                            OreCokeTestRig.centrifugeProducerOrigin(OreCokeTestRig.CENTRIFUGE_ORIGIN));
                    centProducer[0].loadCoal(32);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        centProducer[0] != null && centProducer[0].heatHatchMachine()
                                .getHeatContainer().getTemperature() >= 873,
                        "Waiting for the centrifuge side producer to preheat to 873 K"))
                .thenExecute(() -> OreCokeTestRig.placeCentrifuge(helper,
                        OreCokeTestRig.CENTRIFUGE_ORIGIN, GTValues.HV))
                .thenWaitUntil(() -> helper.assertTrue(
                        centrifugeBank(helper).getTemperature() >= 873,
                        "Waiting for the fresh centrifuge bank to collect the 873 K side supply"))
                .thenExecute(() -> new OreCokeTestRig.CentrifugeRig(helper,
                        OreCokeTestRig.CENTRIFUGE_ORIGIN)
                        .loadItem(new ItemStack(OreCokeTestRig.crushedIronOre(), 1)))
                .thenWaitUntil(() -> helper.assertTrue(centrifugeLogic(helper).isWorking(),
                        "Waiting for the natural P1 centrifuge batch; " + centrifugeDescribe(helper)))
                .thenExecute(() -> {
                    var applied = centrifugeLogic(helper).getLastRecipe();
                    helper.assertTrue(applied.parallels == 1 &&
                                    centrifugeLogic(helper).getDuration() == 162,
                            "Natural P1 at 873 K must be one parallel / 162 ticks, got " +
                                    applied.parallels + "/" + centrifugeLogic(helper).getDuration());
                    helper.assertTrue(heatInputOf(applied) == 7L,
                            "Natural P1 at 873 K must cost 7 HU/t, got " + heatInputOf(applied));
                    var condition = temperatureCondition(applied);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "Natural P1 at 873 K must require 473 K, condition " + condition);
                    helper.assertTrue(assertChanceContent(applied),
                            "The natural P1 byproduct chance must stay the native 1/3 with no boost");
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        new OreCokeTestRig.CentrifugeRig(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN)
                                .itemCount(OreCokeTestRig.refinedIronOre()) >= 1,
                        "Waiting for the natural refined ore; " + centrifugeDescribe(helper)))
                .thenSucceed();
    }

    @GameTest(template = CoalTestRig.EMPTY)
    public static void survivalCraftsBothControllersWithTheirRealIngredients(GameTestHelper helper) {
        var circuit = net.minecraft.world.item.crafting.Ingredient.of(
                com.gregtechceu.gtceu.data.recipe.CustomTags.LV_CIRCUITS).getItems();
        helper.assertTrue(circuit.length > 0, "The LV circuit tag must resolve");
        var casing = new ItemStack(GTBlocks.CASING_STEEL_SOLID.get());
        assertSurvivalCraft(helper, "heat_coke_oven",
                new ItemStack(GTBlocks.FIREBOX_STEEL.get()),
                com.gregtechceu.gtceu.common.data.machines.GTMultiMachines.COKE_OVEN.asStack(),
                casing, circuit[0].copyWithCount(1));
        assertSurvivalCraft(helper, "heat_thermal_centrifuge",
                ChemicalHelper.get(TagPrefix.screw, GTMaterials.Steel),
                WoodTestRig.ulvMachine("ulv_thermal_centrifuge"),
                casing, circuit[0].copyWithCount(1));
        helper.succeed();
    }

    private static void assertSurvivalCraft(GameTestHelper helper, String path, ItemStack side,
            ItemStack middle, ItemStack casing, ItemStack circuit) {
        var grid = SteamCraftingTest.grid();
        SteamCraftingTest.fill(grid,
                casing, circuit, casing,
                side, middle, side,
                casing, circuit, casing);
        var found = helper.getLevel().getRecipeManager().getRecipeFor(
                net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "Missing real survival craft for " + path);
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().equals(net.minecraft.resources.ResourceLocation
                        .fromNamespaceAndPath(dev.stellarquantum.steam.GTSteamModern.MOD_ID,
                                "shaped/" + path)),
                "Expected the shaped recipe for " + path + ", found " + recipe.getId());
        Item expected = path.equals("heat_coke_oven")
                ? ThermalMachines.HEAT_COKE_OVEN.asStack().getItem()
                : ThermalMachines.HEAT_THERMAL_CENTRIFUGE.asStack().getItem();
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected) && result.getCount() == 1,
                "The survival craft of " + path + " must output its own controller, got " + result);
        helper.assertTrue(!result.is(middle.getItem()),
                "The survival craft of " + path + " must not output the donor machine");
        var remaining = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < remaining.size(); slot++) {
            helper.assertTrue(remaining.get(slot).isEmpty(),
                    "The " + path + " survival craft must consume slot " + slot + ", leftover " +
                            remaining.get(slot));
        }
    }

    /**
     * Only the coke oven's own zero-EU recipe map gets the native thermal exception. A zero-EU
     * recipe from another map, or a thermal-centrifuge recipe on the coke oven, must be rejected.
     * The synthetic thermal-centrifuge recipe also exercises the legacy chance boost with a
     * non-zero tier boost: at 873 K a 30 EU/t P1 recipe has recipeTier LV and machineTier MV, so a
     * 1000 chance with a 5000 tier boost must be baked exactly once as 6000 with boost 0.
     */
    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 500)
    public static void adaptersRejectWrongMapsAndBakeTheCentrifugeChanceBoostOnce(
            GameTestHelper helper) {
        var coke = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.HV);
        var centrifuge = OreCokeTestRig.placeCentrifuge(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN,
                GTValues.EV);
        GTRecipe zeroEu = com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder.of(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                "stellar_quantum_steam", "gametest_zero_eu_other_map"),
                        GTRecipeTypes.FURNACE_RECIPES)
                .duration(20)
                .inputItems(new ItemStack(Items.COBBLESTONE))
                .outputItems(new ItemStack(Items.STONE))
                .buildRawRecipe();
        GTRecipe synthetic = com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder.of(
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                                "stellar_quantum_steam", "gametest_thermal_centrifuge_chance"),
                        GTRecipeTypes.THERMAL_CENTRIFUGE_RECIPES)
                .duration(400).EUt(30)
                .inputItems(new ItemStack(OreCokeTestRig.crushedIronOre()))
                .outputItems(new ItemStack(OreCokeTestRig.refinedIronOre()))
                .chancedOutput(new ItemStack(Items.FLINT), 1000, 5000)
                .buildRawRecipe();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        coke.machine().isFormed() && centrifuge.machine().isFormed(),
                        "Waiting for the wrong-map regression fixtures"))
                .thenExecute(() -> {
                    coke.fixtureHeat(32768, 873);
                    centrifuge.fixtureHeat(OreCokeTestRig.FIXTURE_CAPACITY, 873);
                    coke.loadItem(new ItemStack(Items.CACTUS));
                    centrifuge.loadItem(new ItemStack(OreCokeTestRig.crushedIronOre()));
                    helper.assertTrue(coke.machine().getDefinition().getRecipeModifier()
                                    .applyModifier(coke.machine(), zeroEu) == null,
                            "The coke oven must not treat another map's zero-EU recipe as thermal");
                    helper.assertTrue(centrifuge.machine().getDefinition().getRecipeModifier()
                                    .applyModifier(centrifuge.machine(), zeroEu) == null,
                            "The centrifuge must not accept a zero-EU recipe");
                    helper.assertTrue(coke.machine().getDefinition().getRecipeModifier()
                                    .applyModifier(coke.machine(), synthetic) == null,
                            "The coke oven must reject a thermal-centrifuge recipe");
                    var modified = centrifuge.machine().getDefinition().getRecipeModifier()
                            .applyModifier(centrifuge.machine(), synthetic);
                    helper.assertTrue(modified != null,
                            "The centrifuge adapter must accept its own synthetic recipe; " +
                                    centrifuge.describe());
                    helper.assertTrue(modified.parallels == 1,
                            "The synthetic P1 recipe must run one parallel, got " + modified.parallels);
                    int chanced = 0;
                    for (Content content : modified.getOutputContents(ItemRecipeCapability.CAP)) {
                        if (!content.isChanced()) continue;
                        chanced++;
                        helper.assertTrue(content.chance == 6000 &&
                                        content.maxChance == 10000 &&
                                        content.tierChanceBoost == 0,
                                "The LV->MV chance boost must be baked once as 6000/10000 with " +
                                        "boost 0, got " + content.chance + "/" + content.maxChance +
                                        " boost " + content.tierChanceBoost);
                    }
                    helper.assertTrue(chanced == 1,
                            "The synthetic recipe must keep exactly one chanced output, got " + chanced);
                    helper.assertTrue(itemOutputCount(modified,
                                    OreCokeTestRig.refinedIronOre()) == 1,
                            "The guaranteed refined ore output must survive the chance boost");
                    helper.assertTrue(synthetic.getOutputContents(ItemRecipeCapability.CAP).stream()
                                    .filter(Content::isChanced)
                                    .allMatch(content -> content.chance == 1000 &&
                                            content.tierChanceBoost == 5000),
                            "The adapter must not mutate the synthetic manager-level recipe");
                })
                .thenSucceed();
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private static void assertNoEnergyPorts(GameTestHelper helper, Object machine, String label) {
        var workable = (com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine) machine;
        for (var part : workable.getParts()) {
            var block = part.self().getDefinition().getBlock();
            helper.assertFalse(PartAbility.INPUT_ENERGY.isApplicable(block) ||
                            PartAbility.OUTPUT_ENERGY.isApplicable(block),
                    "The " + label + " must accept no energy hatch, found " + block);
        }
    }

    private static void assertRawZeroRecipe(GameTestHelper helper, GTRecipe recipe, int duration,
            Item input, int inputCount, Item output, int outputCount,
            com.gregtechceu.gtceu.api.data.chemical.material.Material fluid, int fluidAmount) {
        helper.assertTrue(recipe.duration == duration,
                recipe.getId() + " must run " + duration + " ticks, found " + recipe.duration);
        helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty(),
                recipe.getId() + " must be a raw zero-EU coke recipe");
        helper.assertTrue(CoalTestRig.inputItem(recipe, input) == inputCount,
                recipe.getId() + " input ledger mismatch");
        helper.assertTrue(CoalTestRig.outputItem(recipe, output) == outputCount,
                recipe.getId() + " output ledger mismatch");
        helper.assertTrue(CoalTestRig.outputFluid(recipe, fluid.getFluid(1).getFluid()) == fluidAmount,
                recipe.getId() + " fluid output mismatch");
    }

    private static GTRecipe applyModifier(GameTestHelper helper,
            OreCokeTestRig.CentrifugeRig rig, GTRecipe recipe) {
        var modified = rig.machine().getDefinition().getRecipeModifier()
                .applyModifier(rig.machine(), recipe);
        helper.assertTrue(modified != null,
                "The centrifuge adapter must accept the native ore recipe; " + rig.describe());
        return modified;
    }

    private static void assertCokeModifier(GameTestHelper helper, OreCokeTestRig.CokeRig rig,
            GTRecipe recipe, int kelvin, int duration, long heat, int requiredKelvin, int parallels) {
        rig.fixtureHeat(rig.heat().getHeatCapacity(), kelvin);
        var modified = rig.machine().getDefinition().getRecipeModifier()
                .applyModifier(rig.machine(), recipe);
        helper.assertTrue(modified != null,
                "The coke adapter must accept the raw-zero recipe at " + kelvin + " K; " +
                        rig.describe());
        helper.assertTrue(modified.parallels == parallels,
                "The " + kelvin + " K coke batch must run " + parallels + " parallels, got " +
                        modified.parallels);
        helper.assertTrue(modified.duration == duration,
                "The " + kelvin + " K coke batch must run " + duration + " ticks, got " +
                        modified.duration);
        helper.assertTrue(heatInputOf(modified) == heat,
                "The " + kelvin + " K coke batch must cost " + heat + " HU/t, got " +
                        heatInputOf(modified));
        var condition = temperatureCondition(modified);
        helper.assertTrue(condition != null && condition.getMinKelvin() == requiredKelvin,
                "The " + kelvin + " K coke batch must require " + requiredKelvin + " K, condition " +
                        condition);
        helper.assertFalse(modified.tickInputs.containsKey(
                        com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability.CAP),
                "The modified coke batch must have no EU tick input");
        helper.assertFalse(modified.inputs.containsKey(
                        com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability.CAP),
                "The modified coke batch must have no EU input");
    }

    private static void assertGuaranteedOreOutputs(GameTestHelper helper, GTRecipe recipe,
            Item refined, Item stone, int parallels) {
        long refinedCount = itemOutputCount(recipe, refined);
        long stoneCount = itemOutputCount(recipe, stone);
        helper.assertTrue(refinedCount == parallels,
                "The guaranteed refined ore must scale with the parallelism: expected " + parallels +
                        ", got " + refinedCount);
        helper.assertTrue(stoneCount == parallels,
                "The guaranteed stone dust must scale with the parallelism: expected " + parallels +
                        ", got " + stoneCount);
    }

    private static void assertChanceUntouched(GameTestHelper helper, GTRecipe recipe, String label) {
        helper.assertTrue(assertChanceContent(recipe),
                "The " + label + " centrifuge byproduct must stay a native 1/3 with tier boost 0");
    }

    private static boolean assertChanceContent(GTRecipe recipe) {
        int chanced = 0;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            if (!content.isChanced()) continue;
            chanced++;
            if (content.chance != 3333 || content.maxChance != 9999 ||
                    content.tierChanceBoost != 0) {
                return false;
            }
            // The builder represents "1/3" as 3333/9999; never accept a widened denominator.
            if (3L * content.chance != content.maxChance) return false;
        }
        return chanced == 1;
    }

    private static long heatInputOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(
                dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP)) {
            total += dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
    }

    private static TemperatureCondition temperatureCondition(GTRecipe recipe) {
        for (var condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition heat) return heat;
        }
        return null;
    }

    private static long itemOutputCount(GTRecipe recipe, Item item) {
        long total = 0L;
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            var ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length != 1 || !stacks[0].is(item)) continue;
            total += ingredient instanceof SizedIngredient sized ? sized.getAmount() : stacks[0].getCount();
        }
        return total;
    }

    private static dev.stellarquantum.steam.heat.HeatBank cokeBank(GameTestHelper helper) {
        return new OreCokeTestRig.CokeRig(helper, OreCokeTestRig.COKE_ORIGIN).bank();
    }

    private static com.gregtechceu.gtceu.api.machine.trait.RecipeLogic cokeLogic(GameTestHelper helper) {
        return new OreCokeTestRig.CokeRig(helper, OreCokeTestRig.COKE_ORIGIN).logic();
    }

    private static String cokeDescribe(GameTestHelper helper) {
        return new OreCokeTestRig.CokeRig(helper, OreCokeTestRig.COKE_ORIGIN).describe();
    }

    private static dev.stellarquantum.steam.heat.HeatBank centrifugeBank(GameTestHelper helper) {
        return new OreCokeTestRig.CentrifugeRig(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN).bank();
    }

    private static com.gregtechceu.gtceu.api.machine.trait.RecipeLogic centrifugeLogic(
            GameTestHelper helper) {
        return new OreCokeTestRig.CentrifugeRig(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN).logic();
    }

    private static String centrifugeDescribe(GameTestHelper helper) {
        return new OreCokeTestRig.CentrifugeRig(helper, OreCokeTestRig.CENTRIFUGE_ORIGIN).describe();
    }

    // ---------------------------------------------------------------------------------------------
    // Whole cactus/sugar plant chain and calcite recovery
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = CoalTestRig.WORKSHOP, timeoutTicks = 2600)
    public static void cactusAndSugarTwoStageChainsAndCalciteRecoveryHaveNoUnexpectedLeftovers(
            GameTestHelper helper) {
        var rig = OreCokeTestRig.placeCoke(helper, OreCokeTestRig.COKE_ORIGIN, GTValues.HV);
        Item calcite = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite).getItem();
        Item quicklime = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem();
        ItemStack[] cactusCharcoal = { ItemStack.EMPTY };
        ItemStack[] cactusCoal = { ItemStack.EMPTY };
        ItemStack[] sugarCharcoal = { ItemStack.EMPTY };
        ItemStack[] sugarCoal = { ItemStack.EMPTY };
        ItemStack[] collectedQuicklime = { ItemStack.EMPTY };
        long[] creosoteTotal = { 0L };
        long[] carbonDioxideTotal = { 0L };
        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the coke chain fixture; " + rig.describe()))
                .thenExecute(() -> {
                    rig.fixtureHeat(32768, 873);
                    helper.assertTrue(rig.machine().getHeatStored() == 32768 &&
                                    rig.bank().getTemperature() == 873,
                            "The chain must start from an exact fresh 32768 HU / 873 K bank; " +
                                    rig.describe());
                });
        // Cactus: four real cactus -> four real cactus charcoal -> four real cactus coal.
        sequence = plantStage(helper, sequence, rig, () -> new ItemStack(Items.CACTUS, 4),
                PrimitiveFuels.CACTUS_CHARCOAL.get(), produced -> cactusCharcoal[0] = produced,
                4, 202, 120, creosoteTotal);
        sequence = plantStage(helper, sequence, rig, () -> cactusCharcoal[0],
                PrimitiveFuels.CACTUS_COAL.get(), produced -> cactusCoal[0] = produced,
                4, 202, 120, creosoteTotal);
        // Sugar: the same real two-stage conservation at the sugar durations.
        sequence = plantStage(helper, sequence, rig, () -> new ItemStack(Items.SUGAR_CANE, 4),
                PrimitiveFuels.SUGAR_CHARCOAL.get(), produced -> sugarCharcoal[0] = produced,
                4, 243, 120, creosoteTotal);
        sequence = plantStage(helper, sequence, rig, () -> sugarCharcoal[0],
                PrimitiveFuels.SUGAR_COAL.get(), produced -> sugarCoal[0] = produced,
                4, 243, 120, creosoteTotal);
        // Calcite: 20 dust run a real P4 batch (8 quicklime / 4000 mB CO2), then 5 dust a P1 tail.
        sequence = calciteStage(helper, sequence, rig, calcite, quicklime, 20, 4,
                collectedQuicklime, carbonDioxideTotal);
        sequence = calciteStage(helper, sequence, rig, calcite, quicklime, 5, 1,
                collectedQuicklime, carbonDioxideTotal);
        sequence.thenExecute(() -> {
            assertBusesEmpty(helper, rig, "at the end of the whole chain");
            helper.assertTrue(cactusCoal[0].getCount() == 4 &&
                            cactusCoal[0].is(PrimitiveFuels.CACTUS_COAL.get()),
                    "The cactus chain must retain its four real produced coals, got " + cactusCoal[0]);
            helper.assertTrue(sugarCoal[0].getCount() == 4 &&
                            sugarCoal[0].is(PrimitiveFuels.SUGAR_COAL.get()),
                    "The sugar chain must retain its four real produced coals, got " + sugarCoal[0]);
            helper.assertTrue(collectedQuicklime[0].getCount() == 10 &&
                            collectedQuicklime[0].is(quicklime),
                    "Calcite recovery must retain its ten real produced quicklime, got " +
                            collectedQuicklime[0]);
            helper.assertTrue(creosoteTotal[0] == 480L,
                    "Four plant stages must yield 480 mB creosote in total, got " + creosoteTotal[0]);
            helper.assertTrue(carbonDioxideTotal[0] == 5000L,
                    "Twenty-five calcite dust must yield 5000 mB CO2 in total, got " +
                            carbonDioxideTotal[0]);
            helper.assertTrue(rig.machine().getHeatStored() == 25404L &&
                            rig.bank().getTemperature() == 873,
                    "The exact HU ledger must end at 25404/32768 HU and 873 K; " + rig.describe());
            helper.assertTrue(32768L - rig.machine().getHeatStored() == 6230L + 1134L,
                    "The whole chain must consume exactly 7364 HU, got " +
                            (32768L - rig.machine().getHeatStored()));
            GTRecipe managerCalcite = OreCokeTestRig.addonRecipe(helper,
                    "coke_oven/calcite_to_quicklime");
            helper.assertTrue(managerCalcite.duration == 200 &&
                            managerCalcite.getInputEUt().isEmpty() &&
                            managerCalcite.getOutputEUt().isEmpty() &&
                            CoalTestRig.inputItem(managerCalcite, calcite) == 5 &&
                            CoalTestRig.outputItem(managerCalcite, quicklime) == 2 &&
                            CoalTestRig.outputFluid(managerCalcite,
                                    GTMaterials.CarbonDioxide.getFluid(1).getFluid()) == 1000,
                    "The modifier must leave the manager's raw calcite recipe untouched");
        }).thenSucceed();
    }

    private static GameTestSequence plantStage(GameTestHelper helper, GameTestSequence sequence,
            OreCokeTestRig.CokeRig rig, Supplier<ItemStack> feed, Item product,
            Consumer<ItemStack> retain, int count, int duration, int creosote,
            long[] creosoteTotal) {
        Item[] loadedInput = new Item[1];
        return sequence
                .thenExecute(() -> {
                    assertBusesEmpty(helper, rig, "before the " + product + " plant stage");
                    ItemStack inputStack = feed.get();
                    helper.assertTrue(!inputStack.isEmpty() && inputStack.getCount() == count,
                            "The " + product + " plant stage must be fed " + count +
                                    " real items, got " + inputStack);
                    loadedInput[0] = inputStack.getItem();
                    rig.loadItem(inputStack.copy());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the plant-coke batch of " + loadedInput[0] + "; " +
                                rig.describe()))
                .thenExecute(() -> {
                    var applied = rig.logic().getLastRecipe();
                    helper.assertTrue(applied.parallels == count &&
                                    rig.logic().getDuration() == duration,
                            "The " + loadedInput[0] + " batch must be P" + count + "/" + duration +
                                    "t, got " + applied.parallels + "/" + rig.logic().getDuration());
                    helper.assertTrue(heatInputOf(applied) == 7L,
                            "The " + loadedInput[0] + " batch must cost 7 HU/t, got " +
                                    heatInputOf(applied));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(product) == count &&
                                rig.outputFluidAmount(GTMaterials.Creosote) == creosote,
                        "Waiting for " + count + "x " + product + " and " + creosote +
                                " mB creosote; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(HeatTestRig.totalCount(rig.itemIn().getInventory()) == 0,
                            "The " + product + " batch must consume its whole input; " +
                                    rig.describe());
                    ItemStack produced = extractAll(helper, rig, product, count);
                    retain.accept(produced);
                    FluidStack drained = CoalTestRig.drain(rig.fluidOut(),
                            GTMaterials.Creosote.getFluid(1).getFluid(), creosote);
                    helper.assertTrue(drained.getAmount() == creosote &&
                                    drained.getFluid() == GTMaterials.Creosote.getFluid(1)
                                            .getFluid(),
                            "The " + product + " stage must really drain " + creosote +
                                    " mB creosote, got " + drained);
                    creosoteTotal[0] += drained.getAmount();
                    assertBusesEmpty(helper, rig, "after collecting the " + product + " stage");
                });
    }

    private static GameTestSequence calciteStage(GameTestHelper helper, GameTestSequence sequence,
            OreCokeTestRig.CokeRig rig, Item calcite, Item quicklime, int dustCount, int parallels,
            ItemStack[] collectedQuicklime, long[] carbonDioxideTotal) {
        return sequence
                .thenExecute(() -> {
                    assertBusesEmpty(helper, rig, "before the calcite recovery stage");
                    rig.loadItem(new ItemStack(calcite, dustCount));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.logic().isWorking(),
                        "Waiting for the calcite recovery batch; " + rig.describe()))
                .thenExecute(() -> {
                    var applied = rig.logic().getLastRecipe();
                    helper.assertTrue(applied.parallels == parallels &&
                                    rig.logic().getDuration() == 81,
                            "The " + dustCount + "-calcite batch must run " + parallels +
                                    " parallels in 81 ticks, got " + applied.parallels + "/" +
                                    rig.logic().getDuration());
                    helper.assertTrue(heatInputOf(applied) == 7L,
                            "The calcite batch must cost 7 HU/t, got " + heatInputOf(applied));
                    var condition = temperatureCondition(applied);
                    helper.assertTrue(condition != null && condition.getMinKelvin() == 473,
                            "The calcite batch must require 473 K, condition " + condition);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        rig.itemCount(quicklime) == parallels * 2 &&
                                rig.outputFluidAmount(GTMaterials.CarbonDioxide) == parallels * 1000,
                        "Waiting for " + (parallels * 2) + " quicklime and " +
                                (parallels * 1000) + " mB CO2; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(HeatTestRig.totalCount(rig.itemIn().getInventory()) == 0,
                            "The calcite batch must consume all calcite dust; " + rig.describe());
                    ItemStack produced = extractAll(helper, rig, quicklime, parallels * 2);
                    if (collectedQuicklime[0].isEmpty()) {
                        collectedQuicklime[0] = produced;
                    } else {
                        collectedQuicklime[0].grow(produced.getCount());
                    }
                    FluidStack drained = CoalTestRig.drain(rig.fluidOut(),
                            GTMaterials.CarbonDioxide.getFluid(1).getFluid(), parallels * 1000);
                    helper.assertTrue(drained.getAmount() == parallels * 1000 &&
                                    drained.getFluid() == GTMaterials.CarbonDioxide.getFluid(1)
                                            .getFluid(),
                            "The calcite stage must really drain " + (parallels * 1000) +
                                    " mB CO2, got " + drained);
                    carbonDioxideTotal[0] += drained.getAmount();
                    assertBusesEmpty(helper, rig, "after collecting the calcite stage");
                });
    }

    /**
     * Extracts exactly the expected real produced items from the output bus and proves the bus is
     * left empty. The production count comes from the real {@code extractItem} return value;
     * nothing is discarded or recreated.
     */
    private static ItemStack extractAll(GameTestHelper helper, OreCokeTestRig.CokeRig rig, Item item,
            int expected) {
        var inventory = rig.itemOut().getInventory();
        int present = HeatTestRig.totalCount(inventory);
        helper.assertTrue(present == expected,
                "The output bus must hold exactly " + expected + " " + item + " before collection, " +
                        "found " + present + " items");
        ItemStack collected = ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stored = inventory.getStackInSlot(slot);
            if (stored.isEmpty()) continue;
            helper.assertTrue(stored.is(item), "Unexpected " + stored + " in the output bus");
            int amount = stored.getCount();
            ItemStack extracted = inventory.extractItem(slot, amount, false);
            helper.assertTrue(extracted.getCount() == amount && extracted.is(item),
                    "The real output bus must extract " + amount + " " + item + ", got " +
                            extracted);
            if (collected.isEmpty()) {
                collected = extracted.copy();
            } else {
                collected.grow(extracted.getCount());
            }
        }
        helper.assertTrue(HeatTestRig.totalCount(inventory) == 0,
                "Collecting the real " + item + " output must leave the bus empty, found " +
                        HeatTestRig.totalCount(inventory));
        helper.assertTrue(collected.getCount() == expected,
                "The collected output must be exactly " + expected + " " + item + ", got " +
                        collected);
        return collected;
    }

    private static void assertBusesEmpty(GameTestHelper helper, OreCokeTestRig.CokeRig rig,
            String when) {
        int input = HeatTestRig.totalCount(rig.itemIn().getInventory());
        int output = HeatTestRig.totalCount(rig.itemOut().getInventory());
        FluidStack fluid = rig.fluidOut().tank.getFluidInTank(0);
        helper.assertTrue(input == 0,
                "The input bus must be empty " + when + ", found " + input + " items");
        helper.assertTrue(output == 0,
                "The output bus must be empty " + when + ", found " + output + " items");
        helper.assertTrue(fluid.isEmpty(),
                "The fluid output hatch must be empty " + when + ", found " + fluid);
    }
}
