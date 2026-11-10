package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Acceptance for the player-facing copper heat conductors: the ten survival recipes and the
 * shared per-world-tick transport budget of one ordinary single conductor.
 *
 * <p>Both tests are written against the shipped registry and data only. Blocks and items are
 * resolved from their registry ids and the shipped recipe JSON, never from the registration
 * classes, so the fixtures cannot inherit an implementation constant by accident.</p>
 *
 * <p>The flow test deliberately <b>observes</b> the ordinary production tick instead of calling
 * {@code HeatTransfer.tick} itself: the real {@link HeatHatchMachine}s already push once per
 * server tick, so a forced call would double-run the same game tick. Every measurement step is
 * one world tick apart, which is asserted from the level game time, and no per-tick or
 * accumulated figure counts a day: the whole case runs for a bounded number of single ticks.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatConductorCraftingAndFlowTest {

    /** Test-only 17x18x17 air box already shared by the utility and conductor fixtures. */
    private static final String TEMPLATE = "utility_void_17";

    /** The hammer tag used by the shaped first recipe, verified against the shipped JSON. */
    private static final TagKey<Item> CRAFTING_HAMMERS = TagKey.create(Registries.ITEM,
            resourceLocation("gtceu", "tools/crafting_hammers"));

    /** Slot of the hammer in the shipped {@code [" h ", "PFP"]} pattern. */
    private static final int HAMMER_SLOT = 1;

    /** Cross-shaped rig: both exports front the shared conductor, the sink sits under it. */
    private static final BlockPos COMMON_PIPE = new BlockPos(8, 4, 8);
    private static final BlockPos SOURCE_A_POS = new BlockPos(7, 4, 8);
    private static final BlockPos SOURCE_B_POS = new BlockPos(8, 4, 7);
    private static final BlockPos SINK_POS = new BlockPos(8, 3, 8);

    /** Each source offers far less than the shared budget, so neither can starve the other. */
    private static final long SOURCE_OFFER_HU = 80L;
    private static final int SOURCE_TEMPERATURE = 500;

    /** Documented ordinary single-conductor ratings: 100 gross HU/t and 0.10% loss per cell. */
    private static final long SINGLE_CELL_BUDGET_HU = 100L;
    private static final int SINGLE_CELL_LOSS_BASIS_POINTS = 10;
    private static final long LOSS_BASIS_POINTS = 10_000L;

    /** Enough single ticks to settle several deferred sub-HU loss fractions, not days. */
    private static final int MEASURED_TICKS = 40;

    private HeatConductorCraftingAndFlowTest() {}

    //////////////////////////////////////////////////////////////////////
    // 1. The ten survival recipes
    //////////////////////////////////////////////////////////////////////

    /**
     * Crafts every shipped copper heat conductor recipe through the real {@link
     * net.minecraft.world.item.crafting.RecipeManager} on a real 3x3 crafting grid.
     *
     * <p>The grid is assembled from an independent bill of materials (copper plate, copper normal
     * fluid pipe, rubber plate and the {@code #gtceu:tools/crafting_hammers} tag) plus the stacks
     * that the earlier recipes actually assembled. Nothing is read back out of the recipe that is
     * being matched. The shaped first step also checks the tool remainder: the hammer comes back
     * from {@code getRemainingItems} and that returned stack feeds the next real craft, so it is
     * never consumed as a disposable ingredient.</p>
     *
     * <p>Chain arithmetic (the shipped recipes): the shaped step yields two singles and consumes
     * two copper plates plus one fluid pipe; every higher ordinary size consumes two of the
     * previous size; every insulated size consumes one ordinary of its own size plus one rubber
     * plate. Producing one hex therefore needs 16 single crafts in total, and the five insulated
     * crafts consume one ordinary conductor of each size.</p>
     */
    @GameTest(template = "empty")
    public static void craftsAllTenCopperHeatConductorsThroughRealCrafting(GameTestHelper helper) {
        // Registry names checked against the shipped data recipes (e.g. crafting/solar_collector.json).
        Item hammerItem = gtItem(helper, "steel_hammer");
        Item copperPlateItem = gtItem(helper, "copper_plate");
        Item copperPipeItem = gtItem(helper, "copper_normal_fluid_pipe");
        Item rubberPlateItem = gtItem(helper, "rubber_plate");
        ItemStack hammer = new ItemStack(hammerItem);
        helper.assertTrue(hammer.is(CRAFTING_HAMMERS),
                "The real hammer " + hammer + " must be accepted by the recipe key #gtceu:tools/crafting_hammers");

        int copperPlates = 16 * 2;
        int copperPipes = 16;
        int rubberPlates = 5;

        List<ItemStack> singles = new ArrayList<>();
        for (int craft = 0; craft < 16; craft++) {
            helper.assertTrue(copperPlates >= 2 && copperPipes >= 1,
                    "The survival chain must never craft a single conductor without two copper plates and one pipe");
            TransientCraftingContainer grid = SteamCraftingTest.grid();
            grid.setItem(HAMMER_SLOT, hammer);
            grid.setItem(3, new ItemStack(copperPlateItem));
            grid.setItem(4, new ItemStack(copperPipeItem));
            grid.setItem(5, new ItemStack(copperPlateItem));
            copperPlates -= 2;
            copperPipes -= 1;

            Crafted crafted = craftThroughRecipeManager(helper, grid, "copper_heat_conductor_single", 2);
            for (int slot = 0; slot < crafted.remainders().size(); slot++) {
                ItemStack remainder = crafted.remainders().get(slot);
                if (slot == HAMMER_SLOT) {
                    helper.assertTrue(remainder.is(hammerItem) && remainder.getCount() == 1,
                            "crafting/copper_heat_conductor_single must return the usable hammer in slot "
                                    + HAMMER_SLOT + ", found " + remainder);
                } else {
                    helper.assertTrue(remainder.isEmpty(),
                            "crafting/copper_heat_conductor_single must consume slot " + slot + ", found remainder "
                                    + remainder);
                }
            }
            // The real remainder is the tool for the following craft; it is not recreated by the test.
            hammer = crafted.remainders().get(HAMMER_SLOT);
            singles.add(crafted.result());
        }
        helper.assertTrue(hammer.is(hammerItem) && hammer.getCount() == 1,
                "The hammer must survive sixteen real crafts as a reusable tool, found " + hammer);

        List<ItemStack> doubles = new ArrayList<>();
        for (int craft = 0; craft < 15; craft++) {
            doubles.add(craftTwoOfPrevious(helper, singles, "copper_heat_conductor_single",
                    "copper_heat_conductor_double"));
        }
        List<ItemStack> quadruples = new ArrayList<>();
        for (int craft = 0; craft < 7; craft++) {
            quadruples.add(craftTwoOfPrevious(helper, doubles, "copper_heat_conductor_double",
                    "copper_heat_conductor_quadruple"));
        }
        List<ItemStack> octals = new ArrayList<>();
        for (int craft = 0; craft < 3; craft++) {
            octals.add(craftTwoOfPrevious(helper, quadruples, "copper_heat_conductor_quadruple",
                    "copper_heat_conductor_octal"));
        }
        List<ItemStack> hexes = new ArrayList<>();
        for (int craft = 0; craft < 1; craft++) {
            hexes.add(craftTwoOfPrevious(helper, octals, "copper_heat_conductor_octal",
                    "copper_heat_conductor_hex"));
        }

        List<ItemStack> insulated = new ArrayList<>();
        String[] insulatedSizes = {"single", "double", "quadruple", "octal", "hex"};
        List<List<ItemStack>> ordinaryPools = List.of(singles, doubles, quadruples, octals, hexes);
        for (int size = 0; size < insulatedSizes.length; size++) {
            helper.assertTrue(rubberPlates >= 1,
                    "The survival chain must never insulate a conductor without a rubber plate");
            rubberPlates -= 1;
            insulated.add(craftInsulated(helper, ordinaryPools.get(size), insulatedSizes[size], rubberPlateItem));
        }

        // The whole plan is consumed: one single is left over because sixteen crafts give 32.
        helper.assertTrue(actualCount(singles) == 1,
                "The plan must leave exactly one spare single conductor, found " + actualCount(singles));
        helper.assertTrue(actualCount(doubles) == 0 && actualCount(quadruples) == 0
                        && actualCount(octals) == 0 && actualCount(hexes) == 0,
                "All ordinary conductors except the spare single must feed the next real craft, left "
                        + actualCount(doubles) + "/" + actualCount(quadruples) + "/" + actualCount(octals)
                        + "/" + actualCount(hexes));
        helper.assertTrue(actualCount(insulated) == 5,
                "All five insulated conductors must be assembled from real ordinary conductors, found "
                        + actualCount(insulated));
        helper.assertTrue(copperPlates == 0 && copperPipes == 0 && rubberPlates == 0,
                "The survival chain must consume exactly its bill of materials, left plates/pipes/rubber "
                        + copperPlates + "/" + copperPipes + "/" + rubberPlates);
        helper.succeed();
    }

    /**
     * Places two stacks that really came out of the previous recipe in two distinct grid slots and
     * matches the shipped shapeless upgrade. Vanilla shapeless matching counts non-empty slots, so
     * two single-item stacks are required; a single stack of two would not be a real craft.
     */
    private static ItemStack craftTwoOfPrevious(GameTestHelper helper, List<ItemStack> previous,
                                                String inputPath, String outputPath) {
        TransientCraftingContainer grid = SteamCraftingTest.grid();
        grid.setItem(0, takeActual(helper, previous, inputPath));
        grid.setItem(1, takeActual(helper, previous, inputPath));
        Crafted crafted = craftThroughRecipeManager(helper, grid, outputPath, 1);
        assertConsumesEverything(helper, crafted, outputPath);
        return crafted.result();
    }

    /** Places one real ordinary conductor plus one rubber plate and matches the insulated recipe. */
    private static ItemStack craftInsulated(GameTestHelper helper, List<ItemStack> ordinary, String size,
                                            Item rubberPlateItem) {
        String ordinaryPath = "copper_heat_conductor_" + size;
        String insulatedPath = "insulated_copper_heat_conductor_" + size;
        TransientCraftingContainer grid = SteamCraftingTest.grid();
        grid.setItem(0, takeActual(helper, ordinary, ordinaryPath));
        grid.setItem(1, new ItemStack(rubberPlateItem));
        Crafted crafted = craftThroughRecipeManager(helper, grid, insulatedPath, 1);
        assertConsumesEverything(helper, crafted, insulatedPath);
        return crafted.result();
    }

    private record Crafted(ItemStack result, List<ItemStack> remainders) {}

    /**
     * Runs one real crafting operation: normal recipe lookup on the filled grid, the declared
     * recipe id, the real assembled result and the real tool/container remainders.
     */
    private static Crafted craftThroughRecipeManager(GameTestHelper helper, TransientCraftingContainer grid,
                                                     String outputPath, int expectedCount) {
        var recipe = helper.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        String recipePath = "crafting/" + outputPath;
        helper.assertTrue(recipe.isPresent(),
                "The real 3x3 grid must find " + recipePath + " for the survival craft of " + outputPath);
        var found = recipe.orElseThrow();
        helper.assertTrue(found.getId().equals(sqId(recipePath)),
                "Expected " + sqId(recipePath) + ", found " + found.getId());

        Item expectedItem = sqItem(helper, outputPath);
        helper.assertTrue(expectedItem instanceof BlockItem
                        && ((BlockItem) expectedItem).getBlock() == registeredBlock(helper, outputPath),
                "The recipe result " + outputPath + " must be the registered conductor block item");
        ItemStack result = found.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expectedItem) && result.getCount() == expectedCount,
                "Expected exactly " + expectedCount + "x " + outputPath + " from " + recipePath + ", found " + result);

        var remainders = List.copyOf(found.getRemainingItems(grid));
        helper.assertTrue(remainders.size() >= grid.getContainerSize(),
                "The recipe must report a remainder slot for every grid slot of " + recipePath);
        return new Crafted(result.copy(), remainders);
    }

    /** The shapeless and insulated recipes use no tool: every ingredient must be consumed. */
    private static void assertConsumesEverything(GameTestHelper helper, Crafted crafted, String recipePath) {
        for (int slot = 0; slot < crafted.remainders().size(); slot++) {
            helper.assertTrue(crafted.remainders().get(slot).isEmpty(),
                    "crafting/" + recipePath + " must consume slot " + slot + " without a remainder, found "
                            + crafted.remainders().get(slot));
        }
    }

    /** Splits one item out of the stacks that the earlier real crafts actually assembled. */
    private static ItemStack takeActual(GameTestHelper helper, List<ItemStack> pool, String what) {
        for (int index = 0; index < pool.size(); index++) {
            ItemStack stack = pool.get(index);
            if (stack.isEmpty()) {
                pool.remove(index);
                index--;
                continue;
            }
            ItemStack one = stack.split(1);
            if (stack.isEmpty()) pool.remove(index);
            helper.assertTrue(one.getCount() == 1, "One real " + what + " stack must have exactly one item, found " + one);
            return one;
        }
        helper.assertTrue(false, "The survival chain has no real " + what + " left to craft with");
        return ItemStack.EMPTY;
    }

    private static int actualCount(List<ItemStack> pool) {
        int total = 0;
        for (ItemStack stack : pool) total += stack.getCount();
        return total;
    }

    //////////////////////////////////////////////////////////////////////
    // 2. One shared single conductor, two exports, one world tick at a time
    //////////////////////////////////////////////////////////////////////

    /**
     * Two real exporting heat hatches feed one sink through one common ordinary single copper
     * conductor. Each source offers 80 HU, so the sum of the offers (160 HU) exceeds the
     * conductor's 100 gross HU/t, while neither source can fill the budget alone.
     *
     * <p>For every one of {@link #MEASURED_TICKS} consecutive world ticks the case proves:</p>
     * <ul>
     *   <li>the aggregate honest transfer of both source ticks is {@code > 0} and
     *       {@code <= 100} gross HU, i.e. the two exporters share one per-tick budget instead of
     *       each getting their own;</li>
     *   <li>both sources send in the very next tick as well (the budget is per world tick, not a
     *       permanent lock-out); equal amounts are not required, fairness is not asserted;</li>
     *   <li>the sink gain equals the gross sent minus the loss settled for that tick, using the
     *       documented per-cell 10/10000 rate and the per-source deferred fraction, so
     *       {@code received + settled loss == deducted} exactly.</li>
     * </ul>
     *
     * <p>After the run the accumulated ledger is checked once more: the settled loss is the sum of
     * the per-source {@code floor(sent * 10 / 10000)}, the sink holds gross minus that loss, and
     * the deferred sub-HU fractions have really settled at least one whole HU. The measurement
     * only samples the world; it never calls {@code HeatTransfer.tick}, so the ordinary tick is
     * not double-run.</p>
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void twoExportsShareOneConductorBudgetPerWorldTick(GameTestHelper helper) {
        Block pipe = registeredBlock(helper, "copper_heat_conductor_single");
        HeatHatchMachine sourceA = placeHatch(helper, SOURCE_A_POS, GTValues.LV, true, Direction.EAST);
        HeatHatchMachine sourceB = placeHatch(helper, SOURCE_B_POS, GTValues.LV, true, Direction.SOUTH);
        HeatHatchMachine sink = placeHatch(helper, SINK_POS, GTValues.MV, false, Direction.NORTH);
        // Placed after the machines so the conductor's own connection update sees their heat hosts.
        helper.setBlock(COMMON_PIPE, pipe.defaultBlockState());

        HeatContainer a = sourceA.getHeatContainer();
        HeatContainer b = sourceB.getHeatContainer();
        HeatContainer receiver = sink.getHeatContainer();
        helper.assertTrue(a.getHeatStored() == 0L && b.getHeatStored() == 0L && receiver.getHeatStored() == 0L,
                "The fixture must start with no heat in the sources or the sink");

        long[] clock = {0L};
        long[] previousSink = {0L};
        long[] sentTotalA = {0L};
        long[] sentTotalB = {0L};
        long[] totalGross = {0L};
        long[] totalReceived = {0L};
        long[] totalLoss = {0L};
        int[] carryA = {0};
        int[] carryB = {0};
        boolean[] armsChecked = {false};

        var sequence = helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    // Nobody has offered anything yet, so this first tick cannot have moved heat.
                    helper.assertTrue(a.getHeatStored() == 0L && b.getHeatStored() == 0L
                                    && receiver.getHeatStored() == 0L,
                            "An empty source may never send heat before the fixture offers it");
                    seed(helper, a, SOURCE_OFFER_HU);
                    seed(helper, b, SOURCE_OFFER_HU);
                    a.setTemperature(SOURCE_TEMPERATURE);
                    b.setTemperature(SOURCE_TEMPERATURE);
                    helper.assertTrue(a.getTemperature() == SOURCE_TEMPERATURE
                                    && b.getTemperature() == SOURCE_TEMPERATURE,
                            "Both exporting hatches must offer heat at " + SOURCE_TEMPERATURE + " K");
                    clock[0] = helper.getLevel().getGameTime();
                });

        for (int tick = 1; tick <= MEASURED_TICKS; tick++) {
            final int worldTick = tick;
            sequence = sequence.thenIdle(1).thenExecute(() -> {
                long now = helper.getLevel().getGameTime();
                helper.assertTrue(now == clock[0] + 1L,
                        "Measurement " + worldTick + " must observe exactly one world tick, saw game time " + now
                                + " after " + clock[0]);
                clock[0] = now;
                if (!armsChecked[0]) {
                    assertPipeArms(helper, pipe);
                    armsChecked[0] = true;
                }

                long sentA = SOURCE_OFFER_HU - a.getHeatStored();
                long sentB = SOURCE_OFFER_HU - b.getHeatStored();
                helper.assertTrue(sentA >= 0L && sentA <= SOURCE_OFFER_HU
                                && sentB >= 0L && sentB <= SOURCE_OFFER_HU,
                        "A source may only send its " + SOURCE_OFFER_HU + " HU offer, got " + sentA + " + " + sentB
                                + " in world tick " + worldTick);
                long gross = sentA + sentB;
                helper.assertTrue(gross > 0L,
                        "Both sources offered heat but nothing moved in world tick " + worldTick);
                helper.assertTrue(gross <= SINGLE_CELL_BUDGET_HU,
                        "One world tick must move at most " + SINGLE_CELL_BUDGET_HU
                                + " gross HU through the shared single conductor, moved " + gross + " (" + sentA
                                + " + " + sentB + ") in world tick " + worldTick);
                helper.assertTrue(sentA > 0L && sentB > 0L,
                        "Both sources must be able to send again on the next tick; world tick " + worldTick
                                + " moved " + sentA + " + " + sentB + " HU");

                long sinkNow = receiver.getHeatStored();
                long received = sinkNow - previousSink[0];
                previousSink[0] = sinkNow;

                long feeA = lossFee(sentA, carryA[0]);
                carryA[0] = lossCarry(sentA, carryA[0]);
                long feeB = lossFee(sentB, carryB[0]);
                carryB[0] = lossCarry(sentB, carryB[0]);
                long expectedReceived = gross - feeA - feeB;
                helper.assertTrue(received == expectedReceived,
                        "World tick " + worldTick + " must deliver gross minus the deferred single-cell loss: received "
                                + received + ", expected " + expectedReceived + " = " + sentA + " + " + sentB
                                + " - " + feeA + " - " + feeB);
                helper.assertTrue(received > 0L, "The sink must actually receive heat in world tick " + worldTick);

                sentTotalA[0] += sentA;
                sentTotalB[0] += sentB;
                totalGross[0] += gross;
                totalReceived[0] += received;
                totalLoss[0] += feeA + feeB;

                seed(helper, a, SOURCE_OFFER_HU);
                seed(helper, b, SOURCE_OFFER_HU);
            });
        }

        sequence = sequence.thenExecute(() -> {
            helper.assertTrue(armsChecked[0], "The conductor connections were never verified");
            long totalSent = sentTotalA[0] + sentTotalB[0];
            helper.assertTrue(totalGross[0] == totalSent,
                    "The gross total must be the sum of both source sends, " + totalGross[0] + " vs " + totalSent);
            helper.assertTrue(totalReceived[0] == totalGross[0] - totalLoss[0],
                    "The sink must hold exactly gross minus settled loss, gross " + totalGross[0] + " received "
                            + totalReceived[0] + " loss " + totalLoss[0]);
            long deferredLoss = Math.floorDiv(sentTotalA[0] * SINGLE_CELL_LOSS_BASIS_POINTS, LOSS_BASIS_POINTS)
                    + Math.floorDiv(sentTotalB[0] * SINGLE_CELL_LOSS_BASIS_POINTS, LOSS_BASIS_POINTS);
            helper.assertTrue(totalLoss[0] == deferredLoss,
                    "The settled loss must be the per-source floor(sent * 10 / 10000) fractions: settled "
                            + totalLoss[0] + ", expected " + deferredLoss + " from " + sentTotalA[0] + " + "
                            + sentTotalB[0] + " gross HU");
            helper.assertTrue(totalGross[0] >= 2_000L,
                    "One shared single conductor must carry a meaningful share of its budget over "
                            + MEASURED_TICKS + " ticks, carried " + totalGross[0] + " gross HU");
            helper.assertTrue(totalLoss[0] >= 1L,
                    "The deferred sub-HU fractions must settle at least one whole HU, settled " + totalLoss[0]);
            helper.assertTrue(a.getHeatStored() == SOURCE_OFFER_HU && b.getHeatStored() == SOURCE_OFFER_HU,
                    "Both sources must still hold the freshly offered " + SOURCE_OFFER_HU + " HU after the run");
            helper.assertTrue(receiver.getTemperature() == SOURCE_TEMPERATURE,
                    "Received heat keeps the source temperature, sink is " + receiver.getTemperature() + " K");
            helper.assertTrue(helper.getBlockState(COMMON_PIPE).is(pipe),
                    "The 500 K run must not damage or remove the ordinary single conductor");
        });
        sequence.thenSucceed();
    }

    /** The conductor must be the real registered block and expose the three real pipe arms. */
    private static void assertPipeArms(GameTestHelper helper, Block pipe) {
        BlockState state = helper.getBlockState(COMMON_PIPE);
        helper.assertTrue(state.is(pipe), "The common conductor must still be the registered single block");
        for (Direction direction : Direction.values()) {
            BooleanProperty property = PipeBlock.PROPERTY_BY_DIRECTION.get(direction);
            boolean expected = direction == Direction.WEST || direction == Direction.NORTH
                    || direction == Direction.DOWN;
            helper.assertTrue(state.getValue(property) == expected,
                    "The single conductor must " + (expected ? "connect" : "not connect") + " its " + direction
                            + " side, state " + state);
        }
    }

    /** Places a real tiered heat hatch with its front facing the shared conductor. */
    private static HeatHatchMachine placeHatch(GameTestHelper helper, BlockPos pos, int tier, boolean export,
                                               Direction facing) {
        var definition = export ? ThermalMachines.HEAT_OUTPUT_HATCH[tier] : ThermalMachines.HEAT_INPUT_HATCH[tier];
        BlockState state = definition.getBlock().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, facing);
        } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
        }
        helper.setBlock(pos, state);

        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected a real heat hatch at " + pos + " but found " + machine);
        HeatHatchMachine hatch = (HeatHatchMachine) machine;
        helper.assertTrue(hatch.isExport == export,
                "Heat hatch at " + pos + " must be " + (export ? "an export" : "an import"));
        helper.assertTrue(hatch.getTier() == tier,
                "Heat hatch at " + pos + " must be tier " + tier + " but reports " + hatch.getTier());
        helper.assertTrue(hatch.getFrontFacing() == facing,
                "Heat hatch at " + pos + " must front " + facing + " to meet the common conductor, fronts "
                        + hatch.getFrontFacing());
        return hatch;
    }

    /** Fixture heat only: internal generation, which never consumes an external transfer quota. */
    private static void seed(GameTestHelper helper, HeatContainer container, long heat) {
        container.changeHeat(heat - container.getHeatStored());
        helper.assertTrue(container.getHeatStored() == heat,
                "Fixture heat " + heat + " HU must fit the container, stored " + container.getHeatStored());
    }

    /** Documented deferred-fraction arithmetic: fee = floor((gross * rate + carried) / 10_000). */
    private static long lossFee(long gross, int carry) {
        return (gross * SINGLE_CELL_LOSS_BASIS_POINTS + carry) / LOSS_BASIS_POINTS;
    }

    private static int lossCarry(long gross, int carry) {
        return (int) ((gross * SINGLE_CELL_LOSS_BASIS_POINTS + carry) % LOSS_BASIS_POINTS);
    }

    //////////////////////////////////////////////////////////////////////
    // Registry helpers
    //////////////////////////////////////////////////////////////////////

    private static ResourceLocation sqId(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private static ResourceLocation resourceLocation(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    private static Item sqItem(GameTestHelper helper, String path) {
        ResourceLocation id = sqId(path);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        helper.assertTrue(item != null, "Missing registered item " + id);
        return item;
    }

    private static Item gtItem(GameTestHelper helper, String path) {
        ResourceLocation id = resourceLocation("gtceu", path);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        helper.assertTrue(item != null, "Missing registered GT item " + id);
        return item;
    }

    private static Block registeredBlock(GameTestHelper helper, String path) {
        ResourceLocation id = sqId(path);
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        helper.assertTrue(block != null, "Missing registered block " + id);
        return block;
    }
}
