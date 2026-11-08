package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoagulationTankMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamRubberMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Whole survival rubber chain on real machine ports: seven sticky resin are extracted into
 * 4200 mB latex, the latex is drained into the production coagulation tank and coagulated into
 * four latex dust, and five magnesite are reacted into the two magnesia that catalyze the
 * bronze vulcanizing press into four rubber ingots.
 *
 * <p>Every intermediate is produced by the machine before it and moved through the real item and
 * fluid ports ({@code insertItem}, {@code fill}, {@code drain}, {@code extractItem}); nothing is
 * fabricated with {@code setStack}. The only injected supply is the recipe energy (the ULV
 * machines are topped up each tick as a test power supply) and the press working steam, exactly
 * as the other steam machine tests already do.</p>
 *
 * <p>The ULV extractor and the vulcanizing press are looked up through
 * {@link GTRegistries#MACHINES} so this test compiles before the parallel work orders land and
 * runs unchanged once the main branch merges them. The template is the production
 * {@code coagulation_tank.nbt} with only its size grown to 32x8x12, so the original tank block
 * coordinates stay untouched and the three extra machines sit in an isolated empty area.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RubberSurvivalFlowTest {
    private static final BlockPos CONTROLLER = new BlockPos(1, 2, 0);
    private static final BlockPos ITEM_IN = new BlockPos(0, 2, 0);
    private static final BlockPos ITEM_OUT = new BlockPos(2, 2, 0);
    private static final BlockPos LATEX_IN = new BlockPos(0, 3, 0);
    private static final BlockPos ACID_IN = new BlockPos(0, 3, 1);
    private static final BlockPos EXTRACTOR = new BlockPos(8, 1, 3);
    private static final BlockPos CHEMICAL_REACTOR = new BlockPos(12, 1, 3);
    private static final BlockPos VULCANIZING_PRESS = new BlockPos(16, 1, 3);

    private static final ResourceLocation EXTRACTOR_ID = mod("ulv_extractor");
    private static final ResourceLocation CHEMICAL_REACTOR_ID =
            ResourceLocation.fromNamespaceAndPath("gtceu", "lv_chemical_reactor");
    private static final ResourceLocation VULCANIZING_PRESS_ID = mod("bronze_vulcanizing_press");

    private static final ResourceLocation LATEX_RECIPE = mod("extractor/rubber/sticky_resin_to_latex");
    private static final ResourceLocation MAGNESIA_RECIPE =
            ResourceLocation.fromNamespaceAndPath("gtceu", "chemical_reactor/magnesia_from_magnesite");
    private static final ResourceLocation VULCANIZING_RECIPE =
            mod("vulcanizing_press/latex_ingot_magnesia");

    @GameTest(template = "rubber_survival_workshop", timeoutTicks = 4000)
    public static void runsTheWholeSurvivalRubberChain(GameTestHelper helper) {
        var tank = machine(helper, CONTROLLER, CoagulationTankMachine.class);
        var itemIn = machine(helper, ITEM_IN, ItemBusPartMachine.class);
        var itemOut = machine(helper, ITEM_OUT, ItemBusPartMachine.class);
        var latex = machine(helper, LATEX_IN, FluidHatchPartMachine.class);
        var acid = machine(helper, ACID_IN, FluidHatchPartMachine.class);
        var extractor = place(helper, EXTRACTOR, EXTRACTOR_ID, SimpleTieredMachine.class);
        var reactor = place(helper, CHEMICAL_REACTOR, CHEMICAL_REACTOR_ID, SimpleTieredMachine.class);
        var press = place(helper, VULCANIZING_PRESS, VULCANIZING_PRESS_ID, SimpleSteamMachine.class);

        Item latexDust = ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem();
        Item rubberIngot = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Rubber).getItem();
        Item magnesiaDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Magnesia).getItem();
        Item magnesiteDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Magnesite).getItem();
        Item sulfurDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Sulfur).getItem();
        Item ironRod = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem();
        Item stickyResin = GTItems.STICKY_RESIN.get();
        Item rawRubberDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RawRubber).getItem();
        Item ingotMold = GTItems.SHAPE_EXTRUDER_INGOT.get();

        long[] latexDelivered = new long[1];
        long[] pressStarted = new long[1];
        ItemStack[] catalystMagnesia = new ItemStack[1];
        ItemStack[] spareMagnesia = new ItemStack[1];
        boolean[] reactorStarted = new boolean[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(tank.isFormed(),
                        "Waiting for the production coagulation tank to form"))
                .thenExecute(() -> {
                    helper.assertTrue(latexDust != null && rubberIngot != null && magnesiaDust != null &&
                                    magnesiteDust != null && sulfurDust != null && ironRod != null &&
                                    ingotMold != null,
                            "The rubber chain items must all exist");
                    // The coagulation catalysts stay in the tank ports for the whole test.
                    insert(helper, itemIn.getInventory(), 0, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    fill(helper, acid.tank, GTMaterials.AceticAcid.getFluid(200));
                    // Seven sticky resin and five magnesite dust are the only chain feeds.
                    insert(helper, extractor.importItems, 0, GTItems.STICKY_RESIN.asStack(7));
                    insert(helper, reactor.importItems, 0,
                            ChemicalHelper.get(TagPrefix.dust, GTMaterials.Magnesite, 5));
                })
                .thenWaitUntil(() -> {
                    recharge(extractor);
                    recharge(reactor);
                    transferLatex(helper, extractor, latex.tank, latexDelivered);
                    helper.assertTrue(extractor.getRecipeLogic().isWorking(),
                            "Waiting for the ULV extractor to start: status=" +
                                    extractor.getRecipeLogic().getStatus() + " energy=" +
                                    extractor.energyContainer.getEnergyStored() + " resin=" +
                                    count(extractor.importItems, stickyResin));
                })
                .thenExecute(() -> {
                    var logic = extractor.getRecipeLogic();
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && LATEX_RECIPE.equals(recipe.id),
                            "Expected the ported extractor recipe " + LATEX_RECIPE + ", got " +
                                    (recipe == null ? "null" : recipe.id));
                    var loaded = loadedRecipe(helper, LATEX_RECIPE);
                    helper.assertTrue(loaded.duration == 150,
                            "The 1.9 resin extraction must keep its 150 ticks, got " + loaded.duration);
                    helper.assertTrue(loaded.getInputEUt().getTotalEU() == 2,
                            "The 1.9 resin extraction must keep its 2 EU/t, got " +
                                    loaded.getInputEUt().getTotalEU());
                    helper.assertTrue(loaded.getOutputContents(ItemRecipeCapability.CAP).isEmpty(),
                            "The ported resin extraction must not emit native raw rubber items, got " +
                                    loaded.getOutputContents(ItemRecipeCapability.CAP));
                    var fluids = loaded.getOutputContents(FluidRecipeCapability.CAP);
                    helper.assertTrue(fluids.size() == 1 &&
                                    FluidRecipeCapability.CAP.of(fluids.get(0).content).getAmount() == 600 &&
                                    FluidRecipeCapability.CAP.of(fluids.get(0).content)
                                            .test(SteamRubberMaterials.LATEX.getFluid(600)),
                            "Each resin must extract into 600 mB latex, got " + fluids);
                    helper.assertTrue(logic.getDuration() == 150,
                            "The ULV extractor must run the source 150 ticks without overclocking, got " +
                                    logic.getDuration());
                })
                .thenWaitUntil(() -> {
                    recharge(extractor);
                    recharge(reactor);
                    transferLatex(helper, extractor, latex.tank, latexDelivered);
                    var extractorLogic = extractor.getRecipeLogic();
                    var reactorLogic = reactor.getRecipeLogic();
                    if (!reactorStarted[0] && reactorLogic.isWorking()) {
                        var actual = reactorLogic.getLastRecipe();
                        helper.assertTrue(actual != null && MAGNESIA_RECIPE.equals(actual.id),
                                "The catalyst must come from the native magnesite reactor recipe");
                        helper.assertTrue(reactorLogic.getDuration() == 240,
                                "The LV reactor must run 240 ticks, got " + reactorLogic.getDuration());
                        reactorStarted[0] = true;
                    }
                    boolean extractorDone = count(extractor.importItems, stickyResin) == 0 &&
                            latexDelivered[0] == 4200 && !extractorLogic.isWorking();
                    boolean reactorDone = reactorStarted[0] && !reactorLogic.isWorking() &&
                            count(reactor.exportItems, magnesiaDust) == 2;
                    helper.assertTrue(extractorDone && reactorDone,
                            "Waiting for the real feed: extractor working=" + extractorLogic.isWorking() +
                                    " resin=" + count(extractor.importItems, stickyResin) +
                                    " latex delivered=" + latexDelivered[0] +
                                    "; reactor working=" + reactorLogic.isWorking() +
                                    " magnesia=" + count(reactor.exportItems, magnesiaDust) +
                                    " reactor status=" + reactorLogic.getStatus() +
                                    " waiting=" + reactorLogic.getWaitingReason());
                })
                .thenExecute(() -> {
                    helper.assertTrue(reactorStarted[0], "The real catalyst recipe must have run");
                    var loaded = loadedRecipe(helper, MAGNESIA_RECIPE);
                    helper.assertTrue(loaded.duration == 240,
                            "The native magnesia recipe must keep its 240 ticks, got " + loaded.duration);
                    helper.assertTrue(loaded.getInputEUt().getTotalEU() == 30,
                            "The native magnesia recipe must keep its 30 EU/t, got " +
                                    loaded.getInputEUt().getTotalEU());
                    FluidStack carbonDioxide = reactor.exportFluids.getFluidInTank(0);
                    helper.assertTrue(carbonDioxide.getAmount() == 1000 &&
                                    carbonDioxide.isFluidEqual(GTMaterials.CarbonDioxide.getFluid(1)),
                            "Five real magnesite must leave 1000 mB CO2 in the reactor output, got " +
                                    carbonDioxide);
                    ItemStack magnesia = reactor.exportItems.extractItem(0, 2, false);
                    helper.assertTrue(magnesia.is(magnesiaDust) && magnesia.getCount() == 2,
                            "Five real magnesite must yield two real magnesia dust, got " + magnesia);
                    spareMagnesia[0] = magnesia.split(1);
                    catalystMagnesia[0] = magnesia;
                    helper.assertTrue(spareMagnesia[0].getCount() == 1 && magnesia.getCount() == 1,
                            "The native reactor must yield exactly two magnesia catalyst items");
                    helper.assertTrue(count(extractor.importItems, stickyResin) == 0 &&
                                    latexDelivered[0] == 4200 &&
                                    extractor.exportFluids.getFluidInTank(0).isEmpty(),
                            "The extractor must consume all seven resin and deliver all 4200 mB latex, " +
                                    "delivered=" + latexDelivered[0]);
                    helper.assertTrue(count(extractor.exportItems, rawRubberDust) == 0 &&
                                    isEmpty(extractor.exportItems),
                            "The ported extractor recipe must not leave native raw rubber behind");
                })
                .thenWaitUntil(() -> helper.assertTrue(count(itemOut.getInventory(), latexDust) == 4,
                        "Waiting for four real latex dust from the drained latex: latex=" +
                                latex.tank.getFluidInTank(0) + " acid=" + acid.tank.getFluidInTank(0) +
                                " output=" + count(itemOut.getInventory(), latexDust) +
                                " tank status=" + tank.getRecipeLogic().getStatus()))
                .thenExecute(() -> {
                    FluidStack latexLeft = latex.tank.getFluidInTank(0);
                    helper.assertTrue(latexLeft.isFluidEqual(SteamRubberMaterials.LATEX.getFluid(1)) &&
                                    latexLeft.getAmount() == 200,
                            "4200 mB real latex must leave exactly 200 mB after four 1000 mB batches, got " +
                                    latexLeft);
                    helper.assertTrue(acid.tank.getFluidInTank(0).getAmount() == 200,
                            "The 200 mB acetic acid catalyst must remain, got " + acid.tank.getFluidInTank(0));
                    helper.assertTrue(count(itemIn.getInventory(), ironRod) == 1,
                            "The iron rod catalyst must remain in the input bus");
                    helper.assertTrue(count(itemOut.getInventory(), latexDust) == 4,
                            "Only the four latex dusts may leave the coagulation tank");
                    ItemStack dust = take(helper, itemOut.getInventory(), latexDust, 4);
                    // The extracted dusts, real sulfur, the real magnesia catalyst and the mold go
                    // into the press' four source input slots.
                    insert(helper, press.importItems, 0, dust);
                    insert(helper, press.importItems, 1, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Sulfur));
                    insert(helper, press.importItems, 2, catalystMagnesia[0]);
                    insert(helper, press.importItems, 3, GTItems.SHAPE_EXTRUDER_INGOT.asStack());
                    helper.assertTrue(press.steamTank.fill(GTMaterials.Steam.getFluid(10000),
                            FluidAction.EXECUTE) == 10000,
                            "The bronze press steam tank must accept the test steam supply");
                    helper.assertTrue(count(press.importItems, magnesiaDust) == 1 &&
                                    count(press.importItems, ingotMold) == 1,
                            "The magnesia catalyst and the ingot mold must sit in the press input slots, " +
                                    "inputs=" + summary(press.importItems));
                })
                .thenWaitUntil(() -> helper.assertTrue(press.getRecipeLogic().isWorking(),
                        "Waiting for the bronze vulcanizing press: status=" +
                                press.getRecipeLogic().getStatus() + " progress=" +
                                press.getRecipeLogic().getProgress() + "/" +
                                press.getRecipeLogic().getDuration() + " steam=" +
                                press.steamTank.getFluidInTank(0)))
                .thenExecute(() -> {
                    var logic = press.getRecipeLogic();
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && VULCANIZING_RECIPE.equals(recipe.id),
                            "Expected the latex ingot vulcanizing recipe " + VULCANIZING_RECIPE + ", got " +
                                    (recipe == null ? "null" : recipe.id));
                    var loaded = loadedRecipe(helper, VULCANIZING_RECIPE);
                    helper.assertTrue(loaded.duration == 200,
                            "The source vulcanizing recipe must keep its 200 tick base duration, got " +
                                    loaded.duration);
                    helper.assertTrue(loaded.getInputEUt().getTotalEU() == 7,
                            "The source vulcanizing recipe must keep its 7 EU/t, got " +
                                    loaded.getInputEUt().getTotalEU());
                    helper.assertTrue(logic.getDuration() == 400,
                            "The bronze low-pressure press must double the 200 base ticks to 400, got " +
                                    logic.getDuration());
                    helper.assertTrue(logic.getProgress() == 0,
                            "Expected to measure the press batch from progress 0, got " + logic.getProgress());
                    pressStarted[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(press.exportItems, rubberIngot) == 4,
                        "Waiting for four real vulcanized rubber ingots: status=" +
                                press.getRecipeLogic().getStatus() + " progress=" +
                                press.getRecipeLogic().getProgress() + "/" +
                                press.getRecipeLogic().getDuration() + " steam=" +
                                press.steamTank.getFluidInTank(0) + " inputs=" +
                                summary(press.importItems)))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - pressStarted[0] == 400,
                            "The bronze press must spend exactly 400 working ticks, spent " +
                                    (helper.getLevel().getGameTime() - pressStarted[0]));
                    helper.assertTrue(count(press.exportItems, rubberIngot) == 4,
                            "Expected exactly four rubber ingots, got " + summary(press.exportItems));
                    for (int slot = 0; slot < press.exportItems.getSlots(); slot++) {
                        ItemStack stack = press.exportItems.getStackInSlot(slot);
                        helper.assertTrue(stack.isEmpty() || stack.is(rubberIngot),
                                "Unexpected press output " + stack);
                    }
                    helper.assertTrue(count(press.importItems, latexDust) == 0 &&
                                    count(press.importItems, sulfurDust) == 0,
                            "The press must consume the four latex dust and the sulfur, inputs=" +
                                    summary(press.importItems));
                    helper.assertTrue(count(press.importItems, magnesiaDust) == 1,
                            "The magnesia catalyst must not be consumed, inputs=" +
                                    summary(press.importItems));
                    helper.assertTrue(count(press.importItems, ingotMold) == 1,
                            "The ingot mold must not be consumed, inputs=" + summary(press.importItems));
                    helper.assertTrue(spareMagnesia[0] != null &&
                                    spareMagnesia[0].is(magnesiaDust) &&
                                    spareMagnesia[0].getCount() == 1,
                            "The second real magnesia must remain available to the player");
                    helper.assertTrue(reactor.exportFluids.getFluidInTank(0).getAmount() == 1000 &&
                                    reactor.exportFluids.getFluidInTank(0)
                                            .isFluidEqual(GTMaterials.CarbonDioxide.getFluid(1)),
                            "The 1000 mB real CO2 must stay in the chemical reactor output, got " +
                                    reactor.exportFluids.getFluidInTank(0));
                    helper.assertTrue(count(extractor.exportItems, rawRubberDust) == 0 &&
                                    count(press.importItems, rawRubberDust) == 0 &&
                                    count(press.exportItems, rawRubberDust) == 0,
                            "No native raw rubber may appear anywhere in the survival chain");
                    int steamLeft = press.steamTank.getFluidInTank(0).getAmount();
                    helper.assertTrue(10000 - steamLeft == 2800,
                            "The standard low-pressure steam cost must be 2800 mB, actual " +
                                    (10000 - steamLeft) + " mB (steam left " + steamLeft + ")");
                })
                .thenSucceed();
    }

    private static void transferLatex(GameTestHelper helper, SimpleTieredMachine extractor,
                                      NotifiableFluidTank target, long[] delivered) {
        FluidStack output = extractor.exportFluids.getFluidInTank(0);
        if (output.isEmpty()) return;
        // The tank returns a live reference, so remember the amount before draining changes it.
        int expectedAmount = output.getAmount();
        FluidStack drained = extractor.exportFluids.drain(expectedAmount, FluidAction.EXECUTE);
        helper.assertTrue(drained.getAmount() == expectedAmount &&
                        drained.isFluidEqual(SteamRubberMaterials.LATEX.getFluid(1)),
                "The ULV extractor must output real latex, got " + drained);
        int accepted = target.fill(drained, FluidAction.EXECUTE);
        helper.assertTrue(accepted == drained.getAmount(),
                "The coagulation tank input hatch must accept the drained latex, accepted " + accepted +
                        " of " + drained);
        delivered[0] += accepted;
    }

    private static void recharge(SimpleTieredMachine machine) {
        machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
    }

    private static GTRecipe loadedRecipe(GameTestHelper helper, ResourceLocation id) {
        Recipe<?> loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe, "Missing loaded recipe " + id);
        return (GTRecipe) loaded;
    }

    private static <T> T place(GameTestHelper helper, BlockPos pos, ResourceLocation id, Class<T> type) {
        MachineDefinition definition = GTRegistries.MACHINES.get(id);
        helper.assertTrue(definition != null, "Missing machine definition " + id);
        helper.assertTrue(definition.getBlock() != null, "Machine definition " + id + " has no block");
        helper.setBlock(pos, definition.getBlock());
        return machine(helper, pos, type);
    }

    private static <T> T machine(GameTestHelper helper, BlockPos pos, Class<T> type) {
        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(type.isInstance(machine),
                "Expected " + type.getSimpleName() + " at " + pos + " but got " +
                        (machine == null ? "null" : machine.getClass().getName()));
        return type.cast(machine);
    }

    private static void insert(GameTestHelper helper, IItemHandlerModifiable inventory, int slot,
                               ItemStack stack) {
        helper.assertTrue(inventory.insertItem(slot, stack, false).isEmpty(),
                "Could not insert " + stack + " into slot " + slot);
    }

    private static void fill(GameTestHelper helper, NotifiableFluidTank tank, FluidStack stack) {
        helper.assertTrue(tank.fill(stack, FluidAction.EXECUTE) == stack.getAmount(),
                "Could not fill " + stack);
    }

    private static ItemStack take(GameTestHelper helper, IItemHandler inventory, Item expected, int amount) {
        ItemStack result = ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.getSlots() && result.getCount() < amount; slot++) {
            ItemStack stack = inventory.extractItem(slot, amount - result.getCount(), false);
            if (stack.isEmpty()) continue;
            helper.assertTrue(stack.is(expected), "Unexpected coagulation product " + stack);
            if (result.isEmpty()) result = stack;
            else result.grow(stack.getCount());
        }
        helper.assertTrue(result.getCount() == amount, "Expected " + amount + " x " + expected +
                ", extracted " + result);
        return result;
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static boolean isEmpty(IItemHandler inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (!inventory.getStackInSlot(slot).isEmpty()) return false;
        }
        return true;
    }

    private static String summary(IItemHandler inventory) {
        var summary = new StringBuilder("[");
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) summary.append(slot).append('=').append(stack).append(' ');
        }
        return summary.append(']').toString();
    }

    private static ResourceLocation mod(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private RubberSurvivalFlowTest() {}
}
