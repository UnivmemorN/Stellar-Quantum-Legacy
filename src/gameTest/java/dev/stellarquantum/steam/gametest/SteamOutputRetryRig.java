package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Fixtures shared by the Steam output-retry GameTests.
 *
 * <p><b>Measured by the tests:</b> only real machine state - the actual butane/steam debit, the
 * actual LPG or item deposits in the real part inventories, and the actual controller/structure
 * lifecycle. <b>Test-only:</b> the two {@code centrifuge/output_retry_probe_*} data-pack recipes,
 * the water/cobblestone outlet blockers, the two-controller shared-wall arrangement, and the NBT
 * save/reload helper. No production class from the in-progress retry patch is referenced.</p>
 *
 * <p>The two-controller fixture places two shipped {@code steam_centrifuge} blueprints at a
 * four-block x offset, so the first machine's x=4 casing wall is also the second machine's x=0
 * casing wall. The shipped blueprint is identical on those two layers, so both patterns still
 * match. GTM parts may be shared ({@code IMultiPart.canShared()}), so one real LV fluid output
 * hatch and one real steam item output bus on that wall become output parts of both controllers.
 * This exercises a genuinely shared outlet instead of a test-only recipe handler.</p>
 */
final class SteamOutputRetryRig {
    // Test-body coordinates of the shipped steam_centrifuge blueprint.
    static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    static final BlockPos STEAM = new BlockPos(2, 1, 0);
    static final BlockPos FLUID_INPUT = new BlockPos(1, 1, 0);
    static final BlockPos FLUID_OUTPUT = new BlockPos(3, 1, 0);
    static final BlockPos ITEM_INPUT = new BlockPos(1, 2, 0);
    static final BlockPos ITEM_OUTPUT = new BlockPos(3, 2, 0);
    static final BlockPos GEARBOX = new BlockPos(2, 2, 2);

    // The shared-wall pair lives inside the test-only 17x18x17 utility_void_17 template.
    private static final BlockPos PAIR_ORIGIN_A = new BlockPos(1, 2, 1);
    private static final BlockPos PAIR_ORIGIN_B = PAIR_ORIGIN_A.offset(4, 0, 0);

    private SteamOutputRetryRig() {}

    static CentrifugeRig single(GameTestHelper helper) {
        return new CentrifugeRig(
                machine(helper, CONTROLLER, SteamParallelMultiblockMachine.class, "steam centrifuge controller"),
                fluidTank(helper, STEAM, "steam hatch"),
                fluidTank(helper, FLUID_INPUT, "fluid input hatch"),
                fluidTank(helper, FLUID_OUTPUT, "fluid output hatch"),
                itemInventory(helper, ITEM_INPUT, "item input bus"),
                itemInventory(helper, ITEM_OUTPUT, "item output bus"));
    }

    static SharedPair sharedPair(GameTestHelper helper) {
        place(helper, "steam_centrifuge", PAIR_ORIGIN_A);
        place(helper, "steam_centrifuge", PAIR_ORIGIN_B);

        BlockPos frontFluidA = PAIR_ORIGIN_A.offset(3, 0, 0);
        BlockPos frontFluidB = PAIR_ORIGIN_B.offset(3, 0, 0);
        BlockPos frontItemA = PAIR_ORIGIN_A.offset(3, 1, 0);
        BlockPos frontItemB = PAIR_ORIGIN_B.offset(3, 1, 0);
        BlockPos sharedFluidPos = PAIR_ORIGIN_A.offset(4, 1, 2);
        BlockPos sharedItemPos = PAIR_ORIGIN_A.offset(4, 2, 2);

        BlockState frontFluidState = helper.getBlockState(frontFluidA);
        BlockState frontItemState = helper.getBlockState(frontItemA);
        helper.assertTrue(frontFluidState.is(GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock()),
                "The first centrifuge must have a real LV fluid output hatch at " + frontFluidA);
        helper.assertTrue(frontItemState.is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                "The first centrifuge must have a real steam item output bus at " + frontItemA);
        BlockState casing = GTBlocks.CASING_BRONZE_BRICKS.get().defaultBlockState();
        helper.assertTrue(helper.getBlockState(sharedFluidPos).is(casing.getBlock()),
                "The shared wall fluid position " + sharedFluidPos
                        + " must be a casing in both blueprints, found " + helper.getBlockState(sharedFluidPos));
        helper.assertTrue(helper.getBlockState(sharedItemPos).is(casing.getBlock()),
                "The shared wall item position " + sharedItemPos
                        + " must be a casing in both blueprints, found " + helper.getBlockState(sharedItemPos));

        // Reuse the real output part states (facing north) on the shared wall. Both identical
        // blueprints then recognise the same part block, and GTM attaches it to both controllers.
        helper.setBlock(sharedFluidPos, frontFluidState);
        helper.setBlock(sharedItemPos, frontItemState);
        helper.setBlock(frontFluidA, casing);
        helper.setBlock(frontFluidB, casing);
        helper.setBlock(frontItemA, casing);
        helper.setBlock(frontItemB, casing);

        var machineA = machine(helper, PAIR_ORIGIN_A.offset(2, 1, 0),
                SteamParallelMultiblockMachine.class, "shared-wall steam centrifuge A");
        var machineB = machine(helper, PAIR_ORIGIN_B.offset(2, 1, 0),
                SteamParallelMultiblockMachine.class, "shared-wall steam centrifuge B");
        helper.assertTrue(machineA.checkPatternWithLock(),
                "The shared-wall steam centrifuge A must match its blueprint after installing the shared outlet");
        helper.assertTrue(machineB.checkPatternWithLock(),
                "The shared-wall steam centrifuge B must match its blueprint after installing the shared outlet");

        var sharedFluid = machine(helper, sharedFluidPos, FluidHatchPartMachine.class, "shared fluid output hatch");
        var sharedItem = machine(helper, sharedItemPos, ItemBusPartMachine.class, "shared item output bus");
        var pair = new SharedPair(machineA, machineB,
                fluidTank(helper, PAIR_ORIGIN_A.offset(2, 0, 0), "steam hatch A"),
                fluidTank(helper, PAIR_ORIGIN_B.offset(2, 0, 0), "steam hatch B"),
                fluidTank(helper, PAIR_ORIGIN_A.offset(1, 0, 0), "fluid input hatch A"),
                fluidTank(helper, PAIR_ORIGIN_B.offset(1, 0, 0), "fluid input hatch B"),
                itemInventory(helper, PAIR_ORIGIN_A.offset(1, 1, 0), "item input bus A"),
                itemInventory(helper, PAIR_ORIGIN_B.offset(1, 1, 0), "item input bus B"),
                sharedFluid.tank, sharedItem.getInventory(), sharedFluidPos, sharedItemPos);
        helper.assertTrue(pair.sharedItems().getSlots() == 4,
                "The shared steam output bus must expose its four real slots, found "
                        + pair.sharedItems().getSlots());
        return pair;
    }

    static SteamParallelMultiblockMachine controller(GameTestHelper helper) {
        return machine(helper, CONTROLLER, SteamParallelMultiblockMachine.class, "steam centrifuge controller");
    }

    static CompoundTag saveController(GameTestHelper helper) {
        BlockPos absolute = helper.absolutePos(CONTROLLER);
        var blockEntity = helper.getLevel().getBlockEntity(absolute);
        helper.assertTrue(blockEntity != null,
                "The steam centrifuge controller block entity must exist before saving NBT at " + absolute);
        return blockEntity.saveWithFullMetadata();
    }

    /**
     * Full block-entity NBT round trip at the same position, following the existing boiler reload
     * helper. The saved tag is the full {@code saveWithFullMetadata()} shape, so it must be restored
     * through the matching plain {@link net.minecraft.world.level.block.entity.BlockEntity#load}
     * path. The native async structure scan reattaches the real parts afterwards.
     */
    static SteamParallelMultiblockMachine reloadController(GameTestHelper helper, CompoundTag tag) {
        var level = helper.getLevel();
        BlockPos absolute = helper.absolutePos(CONTROLLER);
        BlockState state = level.getBlockState(absolute);
        CompoundTag copy = tag.copy();
        level.removeBlock(absolute, false);
        level.setBlockAndUpdate(absolute, state);
        var blockEntity = level.getBlockEntity(absolute);
        helper.assertTrue(blockEntity != null,
                "The reloaded steam centrifuge controller block entity must exist at " + absolute);
        blockEntity.load(copy);
        var machine = MetaMachine.getMachine(level, absolute);
        helper.assertTrue(machine instanceof SteamParallelMultiblockMachine,
                "The reloaded controller must be a steam centrifuge, found " + machine);
        var controller = (SteamParallelMultiblockMachine) machine;
        controller.onLoad();
        return controller;
    }

    /** Real GTM part-ownership count; used to prove the shared outlet is attached to both controllers. */
    static int sharedPartControllerCount(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        if (!(machine instanceof IMultiPart part)) return -1;
        return part.getControllers().size();
    }

    static int lpgAmount(NotifiableFluidTank tank) {
        FluidStack stack = tank.getFluidInTank(0);
        return !stack.isEmpty() && stack.getFluid() == GTMaterials.LPG.getFluid() ? stack.getAmount() : 0;
    }

    static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    static void fillStack(IItemHandlerModifiable inventory, int slot, Item item, int count) {
        inventory.setStackInSlot(slot, new ItemStack(item, count));
    }

    static void clearSlots(IItemHandlerModifiable inventory, int firstSlot) {
        for (int slot = firstSlot; slot < inventory.getSlots(); slot++) {
            inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
    }

    static String describe(SteamParallelMultiblockMachine machine) {
        var logic = machine.getRecipeLogic();
        return "formed=" + machine.isFormed() + " parts=" + machine.getParts().size()
                + " status=" + logic.getStatus() + " progress=" + logic.getProgress()
                + "/" + logic.getDuration();
    }

    static String fluidText(FluidStack stack) {
        return stack.isEmpty() ? "empty"
                : stack.getAmount() + "mB " + BuiltInRegistries.FLUID.getKey(stack.getFluid());
    }

    static String itemsText(IItemHandler inventory) {
        StringBuilder text = new StringBuilder("[");
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (slot > 0) text.append(", ");
            text.append(inventory.getStackInSlot(slot));
        }
        return text.append(']').toString();
    }

    private static void place(GameTestHelper helper, String blueprint, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, blueprint));
        BlockPos absolute = helper.absolutePos(origin);
        helper.assertTrue(template.getSize().getX() > 0 && template.getSize().getY() > 0
                        && template.getSize().getZ() > 0,
                "Missing shipped blueprint " + blueprint);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Could not place shipped blueprint " + blueprint + " at " + origin);
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos, String label) {
        return machine(helper, pos, FluidHatchPartMachine.class, label);
    }

    private static NotifiableFluidTank fluidTank(GameTestHelper helper, BlockPos pos, String label) {
        return hatch(helper, pos, label).tank;
    }

    private static IItemHandlerModifiable itemInventory(GameTestHelper helper, BlockPos pos, String label) {
        return machine(helper, pos, ItemBusPartMachine.class, label).getInventory();
    }

    private static <T> T machine(GameTestHelper helper, BlockPos pos, Class<T> type, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(type.isInstance(machine),
                "Expected the " + label + " at " + pos + " but found " + machine);
        return type.cast(machine);
    }

    record CentrifugeRig(SteamParallelMultiblockMachine machine, NotifiableFluidTank steam,
                         NotifiableFluidTank fluidInput, NotifiableFluidTank fluidOutput,
                         IItemHandlerModifiable itemInput, IItemHandlerModifiable itemOutput) {
        RecipeLogic logic() {
            return machine.getRecipeLogic();
        }

        int lpg() {
            return lpgAmount(fluidOutput);
        }

        int steamAmount() {
            return steam.getFluidInTank(0).getAmount();
        }

        void fillSteam(GameTestHelper helper, int amount) {
            helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(amount), FluidAction.EXECUTE) == amount,
                    "The steam hatch must accept " + amount + " mB; " + describe());
        }

        void fillButane(GameTestHelper helper, int amount) {
            helper.assertTrue(fluidInput.fill(GTMaterials.Butane.getFluid(amount), FluidAction.EXECUTE) == amount,
                    "The fluid input hatch must accept " + amount + " mB butane; " + describe());
        }

        void loadItemBatch(GameTestHelper helper, int portions, int circuit) {
            helper.assertTrue(itemInput.getStackInSlot(0).isEmpty() && itemInput.getStackInSlot(1).isEmpty(),
                    "The item input bus must start empty; " + describe());
            helper.assertTrue(itemInput.insertItem(0, new ItemStack(Items.COBBLESTONE, portions), false).isEmpty(),
                    "The item input bus must accept " + portions + " cobblestone; " + describe());
            helper.assertTrue(itemInput.insertItem(1, IntCircuitBehaviour.stack(circuit), false).isEmpty(),
                    "The item input bus must accept circuit " + circuit + "; " + describe());
        }

        String describe() {
            return "centrifuge " + SteamOutputRetryRig.describe(machine)
                    + " butane=" + fluidText(fluidInput.getFluidInTank(0))
                    + " steam=" + fluidText(steam.getFluidInTank(0))
                    + " fluidOut=" + fluidText(fluidOutput.getFluidInTank(0))
                    + " itemsIn=" + itemsText(itemInput)
                    + " itemsOut=" + itemsText(itemOutput);
        }
    }

    record SharedPair(SteamParallelMultiblockMachine machineA, SteamParallelMultiblockMachine machineB,
                      NotifiableFluidTank steamA, NotifiableFluidTank steamB,
                      NotifiableFluidTank fluidInputA, NotifiableFluidTank fluidInputB,
                      IItemHandlerModifiable itemInputA, IItemHandlerModifiable itemInputB,
                      NotifiableFluidTank sharedFluid, IItemHandlerModifiable sharedItems,
                      BlockPos sharedFluidPos, BlockPos sharedItemPos) {
        RecipeLogic logicA() {
            return machineA.getRecipeLogic();
        }

        RecipeLogic logicB() {
            return machineB.getRecipeLogic();
        }

        int sharedLpg() {
            return lpgAmount(sharedFluid);
        }

        int sharedFluidCapacity() {
            return sharedFluid.getTankCapacity(0);
        }

        void fillSteam(GameTestHelper helper, boolean isA, int amount) {
            var tank = isA ? steamA : steamB;
            helper.assertTrue(tank.fill(GTMaterials.Steam.getFluid(amount), FluidAction.EXECUTE) == amount,
                    "The steam hatch of " + (isA ? "A" : "B") + " must accept " + amount + " mB; "
                            + describe());
        }

        void fillButane(GameTestHelper helper, boolean isA, int amount) {
            var tank = isA ? fluidInputA : fluidInputB;
            helper.assertTrue(tank.fill(GTMaterials.Butane.getFluid(amount), FluidAction.EXECUTE) == amount,
                    "The fluid input hatch of " + (isA ? "A" : "B") + " must accept " + amount
                            + " mB butane; " + describe());
        }

        void loadItemBatch(GameTestHelper helper, boolean isA, int portions, int circuit) {
            var inventory = isA ? itemInputA : itemInputB;
            String label = isA ? "A" : "B";
            helper.assertTrue(inventory.getStackInSlot(0).isEmpty() && inventory.getStackInSlot(1).isEmpty(),
                    "The item input bus of " + label + " must start empty; " + describe());
            helper.assertTrue(inventory.insertItem(0, new ItemStack(Items.COBBLESTONE, portions), false).isEmpty(),
                    "The item input bus of " + label + " must accept " + portions + " cobblestone; "
                            + describe());
            helper.assertTrue(inventory.insertItem(1, IntCircuitBehaviour.stack(circuit), false).isEmpty(),
                    "The item input bus of " + label + " must accept circuit " + circuit + "; " + describe());
        }

        String describe() {
            return "shared-pair A[" + SteamOutputRetryRig.describe(machineA)
                    + " butane=" + fluidText(fluidInputA.getFluidInTank(0))
                    + " steam=" + fluidText(steamA.getFluidInTank(0)) + "]"
                    + " B[" + SteamOutputRetryRig.describe(machineB)
                    + " butane=" + fluidText(fluidInputB.getFluidInTank(0))
                    + " steam=" + fluidText(steamB.getFluidInTank(0)) + "]"
                    + " sharedFluid=" + fluidText(sharedFluid.getFluidInTank(0))
                    + " sharedItems=" + itemsText(sharedItems);
        }
    }
}
