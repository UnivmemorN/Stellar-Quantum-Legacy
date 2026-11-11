package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * The real machines of the phenolic lab: the shipped heat chemical reactor built by the existing
 * thermal rig and a real GTM LV assembler with a finite fixture EU bank.
 *
 * <p>Nothing here writes recipe outputs or injects stock. The reactor's heat fixture is the same
 * real input hatch used by the existing heat chemical tests; the assembler is a real placed
 * machine whose real {@link RecipeLogic} consumes the supplied EU.</p>
 */
final class PhenolicTestRig {

    static final String TEMPLATE = "phenolic_workshop";
    static final BlockPos REACTOR = new BlockPos(7, 2, 2);
    static final BlockPos ASSEMBLER = new BlockPos(20, 2, 2);

    /** Real HV heat-hatch capacity is 32768 HU; this is a comfortable single-batch bank. */
    static final long REACTOR_BANK = 12_000L;
    /** Finite focused-test EU bank; every route used here costs less than this. */
    static final long EU_BANK = 20_000L;

    private PhenolicTestRig() {}

    static void assertAir(GameTestHelper h, BlockPos pos, String label) {
        h.assertTrue(h.getBlockState(pos).isAir(), "The " + label + " position " + pos +
                " must start as air, found " + h.getBlockState(pos));
    }

    // ---------------------------------------------------------------------------------------------
    // Heat chemical reactor
    // ---------------------------------------------------------------------------------------------

    static final class Reactor {

        private final GameTestHelper h;
        private final PrimitiveThermalRig.ChemRig rig;

        Reactor(GameTestHelper h, BlockPos controller) {
            this.h = h;
            this.rig = PrimitiveThermalRig.buildChem(h, controller, true);
        }

        HeatChemicalReactorMachine machine() {
            return rig.machine();
        }

        RecipeLogic logic() {
            return rig.logic();
        }

        void assertZeroHeat(String phase) {
            h.assertTrue(machine().isFormed(), "The reactor must be formed at " + phase + "; " + describe());
            h.assertTrue(machine().getHeatStored() == 0L,
                    "The reactor must start " + phase + " with exactly zero HU, found " +
                            machine().getHeatStored() + "; " + describe());
            h.assertTrue(machine().getTemperature() == 293,
                    "The empty reactor must start " + phase + " at room temperature 293 K, found " +
                            machine().getTemperature() + " K; " + describe());
        }

        void heat(long hu, int kelvin) {
            rig.fixtureHeat(hu, kelvin);
        }

        long heatStored() {
            return machine().getHeatStored();
        }

        int temperature() {
            return machine().getTemperature();
        }

        void loadItem(ItemStack stack) {
            rig.loadItem(stack);
        }

        int countIn(Item item) {
            return HeatTestRig.count(rig.itemIn().getInventory(), item);
        }

        int countOut(Item item) {
            return HeatTestRig.count(rig.itemOut().getInventory(), item);
        }

        void fillFluid(FluidStack stack) {
            rig.fillFluid(stack);
        }

        int fluidIn(Fluid fluid) {
            return rig.fluidAmount(new FluidStack(fluid, 1));
        }

        int fluidOut(Fluid fluid) {
            return rig.outputAmount(new FluidStack(fluid, 1));
        }

        /** Drains exactly {@code amount} mB of one fluid from the real output hatches. */
        FluidStack collectFluid(Fluid fluid, int amount) {
            int taken = 0;
            for (FluidHatchPartMachine hatch : rig.fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks() && taken < amount; tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (stored.isEmpty() || stored.getFluid() != fluid) continue;
                    int request = Math.min(stored.getAmount(), amount - taken);
                    FluidStack drained = hatch.tank.drainInternal(
                            new FluidStack(fluid, request), FluidAction.EXECUTE);
                    taken += drained.getAmount();
                }
            }
            h.assertTrue(taken == amount, "The reactor must drain exactly " + amount + " mB of " +
                    fluid + ", found " + taken + " mB; " + describe());
            return new FluidStack(fluid, taken);
        }

        /** Extracts exactly one real output item from the real item output bus. */
        ItemStack collectItem(Item item, int amount) {
            int taken = 0;
            var inventory = rig.itemOut().getInventory();
            for (int slot = 0; slot < inventory.getSlots() && taken < amount; slot++) {
                ItemStack stored = inventory.getStackInSlot(slot);
                if (!stored.is(item)) continue;
                ItemStack extracted = inventory.extractItem(slot,
                        Math.min(stored.getCount(), amount - taken), false);
                taken += extracted.getCount();
            }
            h.assertTrue(taken == amount, "The reactor must yield exactly " + amount + " " + item +
                    ", found " + taken + "; " + describe());
            return new ItemStack(item, taken);
        }

        void assertCatalystStillThere(Item catalyst, int amount) {
            h.assertTrue(countIn(catalyst) == amount,
                    "The non-consumed catalyst must stay exactly " + amount + " " + catalyst +
                            ", found " + countIn(catalyst) + "; " + describe());
        }

        String describe() {
            return rig.describe();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Real LV assembler
    // ---------------------------------------------------------------------------------------------

    static final class Assembler {

        private final GameTestHelper h;
        private final SimpleTieredMachine machine;
        private final BlockPos pos;
        private long supplied;

        private Assembler(GameTestHelper h, SimpleTieredMachine machine, BlockPos pos) {
            this.h = h;
            this.machine = machine;
            this.pos = pos;
        }

        static Assembler place(GameTestHelper h, BlockPos pos) {
            assertAir(h, pos, "assembler");
            h.setBlock(pos, GTMachines.ASSEMBLER[GTValues.LV].getBlock());
            MetaMachine placed = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
            h.assertTrue(placed instanceof SimpleTieredMachine,
                    "Expected a real GTM LV assembler at " + pos + ", found " + placed);
            SimpleTieredMachine machine = (SimpleTieredMachine) placed;
            h.assertTrue(machine.energyContainer.getInputVoltage() == 32,
                    "The focused phenolic routes require a real 32 V LV assembler, found " +
                            machine.energyContainer.getInputVoltage() + " V");
            return new Assembler(h, machine, pos);
        }

        /** Singleblock machines have no formed state; the real placed block is the stable probe. */
        boolean isPlaced() {
            return h.getBlockState(pos).is(GTMachines.ASSEMBLER[GTValues.LV].getBlock());
        }

        SimpleTieredMachine machine() {
            return machine;
        }

        RecipeLogic logic() {
            return machine.getRecipeLogic();
        }

        void assertIdle(String phase) {
            h.assertTrue(!logic().isActive() && logic().getProgress() == 0,
                    "The assembler must be idle at " + phase + "; " + describe());
            h.assertTrue(machine.energyContainer.getEnergyStored() == 0,
                    "The assembler must start " + phase + " with no EU, found " +
                            machine.energyContainer.getEnergyStored() + " EU; " + describe());
        }

        /**
         * Loads the declared inputs of a real recipe. Zero-chance inputs are catalysts and are
         * inserted too, except the optional MV token which the negative test must omit.
         */
        void load(GTRecipe recipe, boolean includeMvToken) {
            clear();
            int slot = 0;
            for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
                Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
                if (ingredient == null || ingredient.getItems().length == 0) continue;
                ItemStack representative = ingredient.getItems()[0];
                boolean programmed = false;
                boolean mvToken = false;
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.is(GTItems.PROGRAMMED_CIRCUIT.get())) programmed = true;
                    if (stack.is(CustomTags.MV_CIRCUITS)) mvToken = true;
                }
                if (programmed) {
                    int configuration = IntCircuitBehaviour.getCircuitConfiguration(representative);
                    if (configuration > 0) {
                        machine.getCircuitInventory().setStackInSlot(0,
                                IntCircuitBehaviour.stack(configuration));
                    }
                    continue;
                }
                if (mvToken && !includeMvToken) continue;
                int amount = ingredient instanceof SizedIngredient sized ? sized.getAmount()
                        : Math.max(1, representative.getCount());
                ItemStack stack = representative.copy();
                stack.setCount(amount);
                insert(slot++, stack);
            }
            for (Content content : recipe.getInputContents(FluidRecipeCapability.CAP)) {
                if (!(content.getContent() instanceof FluidIngredient ingredient)) continue;
                FluidStack[] stacks = ingredient.getStacks();
                if (stacks.length == 0) continue;
                FluidStack stack = stacks[0].copy();
                stack.setAmount(ingredient.getAmount());
                h.assertTrue(machine.importFluids.fill(stack, FluidAction.EXECUTE) == stack.getAmount(),
                        "The real assembler fluid input rejected " + stack + "; " + describe());
            }
        }

        void loadWoodAndGlue() {
            insertFirstFree(PhenolicContract.woodDust().copy());
            int filled = machine.importFluids.fill(new FluidStack(PhenolicContract.glue(), 50), FluidAction.EXECUTE);
            h.assertTrue(filled == 50, "LV assembler rejected the control batch of glue");
        }

        void insertMvToken() {
            ItemStack token = com.gregtechceu.gtceu.common.data.GTItems.ELECTRONIC_CIRCUIT_MV.asStack();
            h.assertTrue(token.is(CustomTags.MV_CIRCUITS),
                    "The manually supplied token must be an MV circuit tag member: " + token);
            insertFirstFree(token);
            h.assertTrue(countIn(token.getItem()) == 1,
                    "The real assembler input bus must hold exactly one MV token; " + describe());
        }

        void topUp() {
            long room = machine.energyContainer.getEnergyCapacity()
                    - machine.energyContainer.getEnergyStored();
            if (room <= 0) return;
            long supply = Math.min(room, EU_BANK - supplied);
            h.assertTrue(supply > 0, "The focused assembler's finite " + EU_BANK +
                    " EU bank is exhausted; " + describe());
            supplied += machine.energyContainer.addEnergy(supply);
        }

        long euUsed() {
            return supplied - machine.energyContainer.getEnergyStored();
        }

        void assertEuUsed(long expected, String route) {
            h.assertTrue(euUsed() == expected, route + " must consume exactly " + expected +
                    " EU, measured " + euUsed() + "; " + describe());
        }

        int countIn(Item item) {
            return HeatTestRig.count(machine.importItems, item);
        }

        int fluidIn(Fluid fluid) {
            int total = 0;
            for (int tank = 0; tank < machine.importFluids.getTanks(); tank++) {
                FluidStack stored = machine.importFluids.getFluidInTank(tank);
                if (!stored.isEmpty() && stored.getFluid() == fluid) total += stored.getAmount();
            }
            return total;
        }

        int count(Item item) {
            return HeatTestRig.count(machine.exportItems, item);
        }

        ItemStack collect(Item item, int amount) {
            int taken = 0;
            for (int slot = 0; slot < machine.exportItems.getSlots() && taken < amount; slot++) {
                ItemStack stored = machine.exportItems.getStackInSlot(slot);
                if (!stored.is(item)) continue;
                ItemStack extracted = machine.exportItems.extractItem(slot,
                        Math.min(stored.getCount(), amount - taken), false);
                taken += extracted.getCount();
            }
            h.assertTrue(taken == amount, "The real assembler must yield exactly " + amount + " " +
                    item + ", found " + taken + "; " + describe());
            return new ItemStack(item, taken);
        }

        String describe() {
            return "assembler status=" + logic().getStatus() + " active=" + logic().isActive() +
                    " progress=" + logic().getProgress() + "/" + logic().getDuration() +
                    " eu=" + machine.energyContainer.getEnergyStored() + "/" +
                    machine.energyContainer.getEnergyCapacity() +
                    " circuit=" + machine.getCircuitInventory().getStackInSlot(0) +
                    " in=" + inventoryText(machine.importItems) +
                    " out=" + inventoryText(machine.exportItems);
        }

        private void clear() {
            for (int slot = 0; slot < machine.importItems.getSlots(); slot++) {
                machine.importItems.setStackInSlot(slot, ItemStack.EMPTY);
            }
            machine.getCircuitInventory().setStackInSlot(0, ItemStack.EMPTY);
            for (int tank = 0; tank < machine.importFluids.getTanks(); tank++) {
                FluidStack stored = machine.importFluids.getFluidInTank(tank);
                if (!stored.isEmpty()) {
                    machine.importFluids.drainInternal(stored, FluidAction.EXECUTE);
                }
            }
        }

        private void insert(int slot, ItemStack stack) {
            h.assertTrue(slot < machine.importItems.getSlots(),
                    "The real assembler declares more item inputs than its input bus holds; " + describe());
            ItemStack remainder = machine.importItems.insertItem(slot, stack, false);
            h.assertTrue(remainder.isEmpty(), "The real assembler item input rejected " + stack +
                    ", remainder " + remainder + "; " + describe());
        }

        private void insertFirstFree(ItemStack stack) {
            for (int slot = 0; slot < machine.importItems.getSlots(); slot++) {
                if (machine.importItems.getStackInSlot(slot).isEmpty()) {
                    insert(slot, stack);
                    return;
                }
            }
            h.assertTrue(false, "The real assembler input bus has no free slot; " + describe());
        }

        private static String inventoryText(com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler handler) {
            StringBuilder text = new StringBuilder("[");
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                if (text.length() > 1) text.append(", ");
                text.append(stack);
            }
            return text.append(']').toString();
        }
    }

}
