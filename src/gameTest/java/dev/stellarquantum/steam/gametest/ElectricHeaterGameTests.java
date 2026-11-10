package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ElectricHeaterGameTests {
    private static final long[] VOLTAGE = {8, 32, 128, 512, 2048, 8192, 32768, 131072, 524288};
    private static final String[] TIER = {"ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv"};

    private static ElectricHeaterMachine place(GameTestHelper h, BlockPos pos, int tier) {
        var block = ThermalMachines.ELECTRIC_HEATER[tier].getBlock();
        h.setBlock(pos, HeatSourceTestSupport.facingState(block, Direction.EAST));
        return (ElectricHeaterMachine) MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
    }

    private static BlockPos gridPos(int tier) {
        return new BlockPos(2 + 3 * (tier % 3), 2, 2 + 3 * (tier / 3));
    }

    private static void expect(GameTestHelper h, String label, long actual, long expected) {
        h.assertTrue(actual == expected, label + " expected=" + expected + " actual=" + actual);
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 20)
    public static void heaterCraftsUseActualCablesCoilsAndMachineHulls(GameTestHelper h) {
        var materials = new Material[]{GTMaterials.RedAlloy, GTMaterials.Tin, GTMaterials.Copper,
                GTMaterials.Gold, GTMaterials.Aluminium, GTMaterials.Platinum, GTMaterials.NiobiumTitanium,
                GTMaterials.VanadiumGallium, GTMaterials.YttriumBariumCuprate};
        var manager = h.getLevel().getRecipeManager();
        for (int tier = 0; tier < TIER.length; tier++) {
            String name = TIER[tier];
            var cable = ChemicalHelper.get(TagPrefix.cableGtHex, materials[tier]);
            var coil = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(
                    "gtceu", name + "_voltage_coil")));
            var hull = GTMachines.HULL[tier].asStack();
            h.assertTrue(!coil.isEmpty() && !cable.isEmpty() && !hull.isEmpty(), name + ": missing real component");
            var coilRecipe = manager.byKey(ResourceLocation.fromNamespaceAndPath("gtceu",
                    "assembler/voltage_coil_" + name)).orElse(null);
            h.assertTrue(coilRecipe instanceof GTRecipe && coilRecipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                    name + ": missing assembler recipe for the matching voltage coil");
            var outputs = ((GTRecipe) coilRecipe).getOutputContents(ItemRecipeCapability.CAP);
            expect(h, name + " coil assembler outputs", outputs.size(), 1);
            var products = ItemRecipeCapability.CAP.of(outputs.get(0).content).getItems();
            h.assertTrue(products.length == 1 && products[0].is(coil.getItem())
                    && products[0].getCount() == 1, name + ": assembler must produce the correct coil");
            var grid = SteamCraftingTest.grid();
            for (int slot : new int[]{0, 2, 6, 8}) grid.setItem(slot, cable.copy());
            for (int slot : new int[]{1, 3, 5, 7}) grid.setItem(slot, coil.copy());
            grid.setItem(4, hull);
            var matches = manager.getRecipesFor(RecipeType.CRAFTING, grid, h.getLevel());
            expect(h, name + " recipes for 4 cables, 4 coils and 1 hull", matches.size(), 1);
            var recipe = matches.get(0);
            var expected = ThermalMachines.ELECTRIC_HEATER[tier].asStack();
            var result = recipe.assemble(grid, h.getLevel().registryAccess());
            h.assertTrue(recipe.getId().toString().equals("stellar_quantum_steam:shaped/" + name + "_electric_heater")
                    && ItemStack.matches(result, expected), name + ": got " + recipe.getId() + " -> " + result);
            h.assertTrue(recipe.getRemainingItems(grid).stream().allMatch(ItemStack::isEmpty), name + ": unspent ingredient");
            grid.setItem(4, ItemStack.EMPTY);
            h.assertFalse(recipe.matches(grid, h.getLevel()), name + ": heater must consume a machine hull");
            grid.setItem(4, GTMachines.HULL[tier == 0 ? 1 : tier - 1].asStack());
            h.assertFalse(recipe.matches(grid, h.getLevel()), name + ": wrong-tier hull must not match");
        }
        h.succeed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 40)
    public static void ratedPacketsAndFrontHeatOfAllTiers(GameTestHelper h) {
        var heaters = new ElectricHeaterMachine[TIER.length];
        for (int tier = 0; tier < TIER.length; tier++) {
            String name = TIER[tier];
            long v = VOLTAGE[tier];
            var pos = gridPos(tier);
            var heater = heaters[tier] = place(h, pos, tier);
            h.assertTrue(heater.getDefinition().getId().toString().equals(
                    "stellar_quantum_steam:" + name + "_electric_heater"), "Wrong heater for " + name);
            var energy = heater.energyContainer;
            expect(h, name + " EU capacity", energy.getEnergyCapacity(), 64 * v);
            expect(h, name + " HU capacity", heater.getHeatContainer().getHeatCapacity(), 64 * v);
            expect(h, name + " max K", heater.getHeatContainer().getMaxTemperature(), 473 + 200L * tier);
            expect(h, name + " input V", energy.getInputVoltage(), v);
            expect(h, name + " input A", energy.getInputAmperage(), 1);
            for (Direction side : Direction.values()) {
                var absolute = h.absolutePos(pos);
                var euSide = GTCapabilityHelper.getEnergyContainer(h.getLevel(), absolute, side);
                h.assertTrue(euSide != null && euSide.inputsEnergy(side) && !euSide.outputsEnergy(side),
                        name + " must accept EU on " + side);
                var heatSide = HeatCapability.getHeatNode(h.getLevel().getBlockEntity(absolute), side)
                        .orElseThrow(() -> new AssertionError(name + " missing heat capability on " + side));
                expect(h, name + " heat input on " + side, heatSide.getMaxInputHeatFlow(), 0);
                expect(h, name + " heat export on " + side, heatSide.getMaxOutputHeatFlow(),
                        side == Direction.EAST ? 20 * v : 0);
            }
        }
        var seq = h.startSequence().thenIdle(3);
        seq.thenExecute(() -> {
            for (int i = 0; i < heaters.length; i++) {
                var cable = GTCapabilityHelper.getEnergyContainer(h.getLevel(), h.absolutePos(gridPos(i)), Direction.WEST);
                expect(h, TIER[i] + " of two offered amps", cable.acceptEnergyFromNetwork(Direction.WEST, VOLTAGE[i], 2), 1);
            }
        }).thenIdle(3).thenExecute(() -> {
            for (int i = 0; i < heaters.length; i++) {
                expect(h, TIER[i] + " threshold EU", heaters[i].energyContainer.getEnergyStored(), VOLTAGE[i]);
                expect(h, TIER[i] + " threshold HU", heaters[i].getHeatContainer().getHeatStored(), 0);
                var cable = GTCapabilityHelper.getEnergyContainer(h.getLevel(), h.absolutePos(gridPos(i)), Direction.WEST);
                expect(h, TIER[i] + " extra 1 EU", cable.acceptEnergyFromNetwork(Direction.WEST, 1, 1), 1);
            }
        }).thenIdle(3).thenExecute(() -> {
            for (int i = 0; i < heaters.length; i++) {
                expect(h, TIER[i] + " remaining EU", heaters[i].energyContainer.getEnergyStored(), 1);
                expect(h, TIER[i] + " converted HU", heaters[i].getHeatContainer().getHeatStored(), VOLTAGE[i]);
                h.assertTrue(heaters[i].isActive() && heaters[i].isWorkingEnabled(), "Missing powered/active flags for " + TIER[i]);
            }
        }).thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 40)
    public static void fullStoreAndPartialLastPacket(GameTestHelper h) {
        var heater = place(h, gridPos(1), 1);
        var heat = heater.getHeatContainer();
        var eu = heater.energyContainer;
        heat.changeHeat(2047);
        eu.changeEnergy(65);
        h.startSequence().thenIdle(4).thenExecute(() -> {
            expect(h, "Partial final conversion HU", heat.getHeatStored(), 2048);
            expect(h, "Partial final conversion EU", eu.getEnergyStored(), 33);
        }).thenIdle(4).thenExecute(() -> {
            expect(h, "Full bank holds EU", eu.getEnergyStored(), 33);
            heat.changeHeat(-32);
        }).thenIdle(3).thenExecute(() -> {
            expect(h, "Refilled HU", heat.getHeatStored(), 2048);
            expect(h, "Refilled EU", eu.getEnergyStored(), 1);
            eu.changeEnergy(-1);
        }).thenIdle(2).thenExecute(() -> h.assertTrue(!heater.isWorkingEnabled() && heater.isActive(),
                "No voltage and banked HU must render as unpowered but active")).thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 110)
    public static void storedHeatWarmsAndEmptyStoreCoolsOnTwentyTickClock(GameTestHelper h) {
        var heat = place(h, gridPos(2), 2).getHeatContainer();
        heat.changeHeat(1);
        long[] first = new long[1];
        h.startSequence().thenWaitUntil(() -> expect(h, "First MV pulse", heat.getTemperature(), 313))
                .thenExecute(() -> first[0] = h.getLevel().getGameTime())
                .thenWaitUntil(() -> expect(h, "Second MV pulse", heat.getTemperature(), 333))
                .thenExecute(() -> {
                    expect(h, "Warming interval", h.getLevel().getGameTime() - first[0], 20);
                    heat.changeHeat(-1);
                }).thenWaitUntil(() -> expect(h, "First cooling pulse", heat.getTemperature(), 328))
                .thenExecute(() -> expect(h, "First cooling time", h.getLevel().getGameTime() - first[0], 40))
                .thenWaitUntil(() -> expect(h, "Second cooling pulse", heat.getTemperature(), 323))
                .thenExecute(() -> expect(h, "Second cooling time", h.getLevel().getGameTime() - first[0], 60))
                .thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 900)
    public static void nineHeatersReachLegacyColdStartPlateau(GameTestHelper h) {
        int[] expected = {293, 673, 873, 1073, 1253, 1443, 1673, 1833, 2053};
        var heaters = new ElectricHeaterMachine[expected.length];
        for (int tier = 0; tier < heaters.length; tier++) {
            heaters[tier] = place(h, gridPos(tier), tier);
            heaters[tier].getHeatContainer().changeHeat(1);
        }
        Runnable check = () -> {
            for (int tier = 0; tier < heaters.length; tier++) {
                expect(h, TIER[tier] + " natural K", heaters[tier].getHeatContainer().getTemperature(), expected[tier]);
                expect(h, TIER[tier] + " stored HU", heaters[tier].getHeatContainer().getHeatStored(), 1);
                expect(h, TIER[tier] + " unplugged EU", heaters[tier].energyContainer.getEnergyStored(), 0);
            }
        };
        h.startSequence().thenIdle(800).thenExecute(check).thenIdle(40).thenExecute(check).thenSucceed();
    }

    @GameTest(template = HeatConductorTestRig.TEMPLATE, timeoutTicks = 100)
    public static void newlyConvertedHeatWaitsOneTickThenTakesOnlyFrontRoute(GameTestHelper h) {
        var directPos = new BlockPos(2, 4, 2);
        var pipePos = new BlockPos(2, 4, 8);
        var direct = place(h, directPos, 1);
        var piped = place(h, pipePos, 1);
        var directSink = HeatTestRig.placeHeatHatch(h, directPos.east(), false, Direction.WEST).getHeatContainer();
        h.setBlock(pipePos.east(), HeatConductorTestRig.block(h, HeatConductorTestRig.Pipe.NORMAL));
        var pipeSink = HeatTestRig.placeHeatHatch(h, pipePos.east(2), false, Direction.WEST).getHeatContainer();
        var wrongDirect = HeatTestRig.placeHeatHatch(h, directPos.south(), false, Direction.NORTH).getHeatContainer();
        var wrongPipe = HeatTestRig.placeHeatHatch(h, pipePos.south(), false, Direction.NORTH).getHeatContainer();
        long[] producedAt = new long[1];
        h.startSequence().thenIdle(3).thenExecute(() -> {
            direct.energyContainer.changeEnergy(33);
            piped.energyContainer.changeEnergy(33);
        }).thenWaitUntil(() -> {
            expect(h, "Pending direct HU", direct.getHeatContainer().getHeatStored(), 32);
            expect(h, "Pending piped HU", piped.getHeatContainer().getHeatStored(), 32);
        }).thenExecute(() -> {
            producedAt[0] = h.getLevel().getGameTime();
            expect(h, "Premature direct receipt", directSink.getHeatStored(), 0);
            expect(h, "Premature pipe receipt", pipeSink.getHeatStored(), 0);
        }).thenWaitUntil(() -> {
            expect(h, "Direct receipt", directSink.getHeatStored(), 32);
            expect(h, "Piped receipt", pipeSink.getHeatStored(), 32);
        }).thenExecute(() -> {
            expect(h, "Receipt delay", h.getLevel().getGameTime() - producedAt[0], 1);
            direct.energyContainer.changeEnergy(992);
            piped.energyContainer.changeEnergy(992);
        }).thenWaitUntil(() -> {
            expect(h, "Direct total", directSink.getHeatStored(), 1024);
            expect(h, "Pipe total", pipeSink.getHeatStored(), 1023);
        }).thenExecute(() -> {
            expect(h, "Direct carry", direct.getHeatContainer().getLossRemainder(), 0);
            expect(h, "Pipe carry", piped.getHeatContainer().getLossRemainder(), 240);
            expect(h, "Direct offside", wrongDirect.getHeatStored(), 0);
            expect(h, "Piped offside", wrongPipe.getHeatStored(), 0);
            expect(h, "Remainder EU direct", direct.energyContainer.getEnergyStored(), 1);
            expect(h, "Remainder EU piped", piped.energyContainer.getEnergyStored(), 1);
        }).thenSucceed();
    }
}
