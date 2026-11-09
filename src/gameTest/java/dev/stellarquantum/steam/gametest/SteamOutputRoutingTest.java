package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * F regressions for the steam batch output-retry rule.
 *
 * <p>(1) Colour routing: the real {@code steam_centrifuge_two_outputs} fixture runs the real
 * four-parallel butane separation. Painting the real LV input hatch establishes the recipe group
 * colour; at progress 1..3 the two LV outlets become RED and BLUE and the matching RED hatch is
 * water-blocked. No LPG may enter the BLUE hatch, even after a controller NBT reload. (2) Oversized
 * persistence: a unique test-only ore-washer recipe emits one 256-count, custom-tagged stack (4x64;
 * {@code ItemStack.save} stores a byte count). A mid-run obstruction blocks the real four-slot output
 * bus, the paid batch is saved/reloaded, the obstruction cleared, and exactly 256 tagged items must
 * arrive. Test-only: colours, blockers and the probe recipe.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamOutputRoutingTest {
    private static final BlockPos CENTRIFUGE_CONTROLLER = new BlockPos(2, 2, 0);
    private static final BlockPos CENTRIFUGE_STEAM = new BlockPos(2, 1, 0);
    private static final BlockPos CENTRIFUGE_INPUT = new BlockPos(1, 1, 0);
    private static final BlockPos RED_OUTLET = new BlockPos(3, 1, 0);
    private static final BlockPos BLUE_OUTLET = new BlockPos(0, 3, 2);
    private static final int RED = DyeColor.RED.getTextColor();
    private static final int BLUE = DyeColor.BLUE.getTextColor();
    private static final int BUTANE_MB = 1280, STEAM_MB = 378, LPG_MB = 1480;

    private static final BlockPos WASHER_CONTROLLER = new BlockPos(7, 2, 1);
    private static final BlockPos WASHER_STEAM = new BlockPos(7, 1, 1);
    private static final BlockPos WASHER_INPUT = new BlockPos(8, 2, 1);
    private static final BlockPos WASHER_OUTPUT = new BlockPos(6, 2, 1);
    private static final int CIRCUIT = 28, BATCH_TICKS = 30, STEAM_FILL = 4000, OVERSIZED_COUNT = 256;
    private static final Item OVERSIZED_ITEM = Items.AMETHYST_SHARD;
    private static final ResourceLocation OVERSIZED_RECIPE = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "ore_washer/output_routing_oversized_probe");
    private static final CompoundTag OVERSIZED_TAG = outputTag();

    private SteamOutputRoutingTest() {}

    @GameTest(template = "steam_centrifuge_two_outputs", timeoutTicks = 900)
    public static void blockedMatchingOutletNeverLeaksLpgIntoWrongColour(GameTestHelper helper) {
        var machine = controller(helper, CENTRIFUGE_CONTROLLER);
        var logic = machine.getRecipeLogic();
        var steam = hatch(helper, CENTRIFUGE_STEAM);
        var input = hatch(helper, CENTRIFUGE_INPUT);
        var red = hatch(helper, RED_OUTLET);
        var blue = hatch(helper, BLUE_OUTLET);
        boolean[] blocked = {false};
        int[] capacity = {0};
        CompoundTag[] saved = {null};
        helper.onEachTick(() -> {
            if (!blocked[0]) return;
            helper.assertTrue(lpg(red) == 0 && lpg(blue) == 0 && blue.tank.getFluidInTank(0).isEmpty(),
                    "Blocked RED outlet leaked into the wrong hue: red=" + lpg(red) + " blue=" + lpg(blue));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the two-output centrifuge"))
                .thenExecute(() -> {
                    input.setPaintingColor(RED); // the painted input group becomes recipe.groupColor
                    helper.assertTrue(steam.tank.fill(GTMaterials.Steam.getFluid(STEAM_MB), FluidAction.EXECUTE) == STEAM_MB,
                            "Steam hatch must take " + STEAM_MB + " mB; " + where(machine));
                    helper.assertTrue(input.tank.fill(GTMaterials.Butane.getFluid(BUTANE_MB), FluidAction.EXECUTE) == BUTANE_MB,
                            "Input hatch must take " + BUTANE_MB + " mB butane; " + where(machine));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the butane batch; " + where(machine)))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.parallels == 4, "1280 mB butane must start four parallels; " + where(machine));
                    helper.assertTrue(recipe != null && recipe.groupColor == RED,
                            "The RED input must set groupColor RED, got " + (recipe == null ? "none" : recipe.groupColor) + "; " + where(machine));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getProgress() >= 1 && logic.getProgress() <= 3,
                        "Waiting for progress 1..3; " + where(machine)))
                .thenExecute(() -> {
                    red.setPaintingColor(RED);
                    blue.setPaintingColor(BLUE);
                    capacity[0] = red.tank.getTankCapacity(0);
                    helper.assertTrue(red.tank.fillInternal(GTMaterials.Water.getFluid(capacity[0]), FluidAction.EXECUTE) == capacity[0],
                            "The matching RED outlet must be water-blocked; " + where(machine));
                    helper.assertTrue(blue.tank.getFluidInTank(0).isEmpty(), "The incompatible BLUE outlet must start empty; " + where(machine));
                    blocked[0] = true;
                })
                .thenWaitUntil(() -> helper.assertFalse(logic.isWorking(), "Waiting for the paid batch behind the blocked RED outlet; " + where(machine)))
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(input.tank.getFluidInTank(0).isEmpty(), "The batch must debit all butane once; " + where(machine));
                    helper.assertTrue(lpg(red) == 0 && lpg(blue) == 0, "A blocked matching outlet must leave LPG pending; " + where(machine));
                    saved[0] = save(helper, CENTRIFUGE_CONTROLLER);
                })
                .thenExecute(() -> reload(helper, CENTRIFUGE_CONTROLLER, saved[0]))
                .thenWaitUntil(() -> helper.assertTrue(controller(helper, CENTRIFUGE_CONTROLLER).isFormed(),
                        "Waiting for the reloaded controller; " + state(helper, CENTRIFUGE_CONTROLLER)))
                .thenExecute(() -> {
                    helper.assertTrue(hatch(helper, RED_OUTLET).getPaintingColor() == RED && hatch(helper, BLUE_OUTLET).getPaintingColor() == BLUE,
                            "Outlet colours must survive reload; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertTrue(lpg(hatch(helper, RED_OUTLET)) == 0 && lpg(hatch(helper, BLUE_OUTLET)) == 0,
                            "The reloaded machine must keep LPG pending; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertTrue(hatch(helper, BLUE_OUTLET).tank.getFluidInTank(0).isEmpty(),
                            "The reloaded machine must not use BLUE; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertTrue(hatch(helper, RED_OUTLET).tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Water.getFluid(capacity[0])),
                            "The water blocker must survive reload; " + state(helper, CENTRIFUGE_CONTROLLER));
                })
                .thenExecute(() -> {
                    helper.assertTrue(hatch(helper, RED_OUTLET).tank.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount() == capacity[0],
                            "Unblocking RED must remove all water; " + state(helper, CENTRIFUGE_CONTROLLER));
                    blocked[0] = false;
                })
                .thenWaitUntil(() -> helper.assertTrue(lpg(hatch(helper, RED_OUTLET)) == LPG_MB,
                        "Waiting for " + LPG_MB + " mB LPG in RED; " + state(helper, CENTRIFUGE_CONTROLLER)))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(hatch(helper, RED_OUTLET).tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_MB)),
                            "RED must hold exactly " + LPG_MB + " mB once; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertTrue(hatch(helper, BLUE_OUTLET).tank.getFluidInTank(0).isEmpty(),
                            "BLUE must never receive LPG; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertTrue(input.tank.getFluidInTank(0).isEmpty() && steam.tank.getFluidInTank(0).isEmpty(),
                            "No re-debit after delivery; " + state(helper, CENTRIFUGE_CONTROLLER));
                    helper.assertFalse(controller(helper, CENTRIFUGE_CONTROLLER).getRecipeLogic().isWorking(),
                            "No extra batch after the paid delivery; " + state(helper, CENTRIFUGE_CONTROLLER));
                })
                .thenSucceed();
    }

    @GameTest(template = "steam_ore_washer", timeoutTicks = 900)
    public static void oversizedTaggedCountSurvivesControllerReload(GameTestHelper helper) {
        var machine = controller(helper, WASHER_CONTROLLER);
        var logic = machine.getRecipeLogic();
        var steam = hatch(helper, WASHER_STEAM);
        var input = bus(helper, WASHER_INPUT);
        var output = bus(helper, WASHER_OUTPUT);
        boolean[] blocked = {false};
        CompoundTag[] saved = {null};
        helper.onEachTick(() -> {
            if (blocked[0]) helper.assertTrue(tagged(bus(helper, WASHER_OUTPUT)) == 0,
                    "The blocked bus received a pending oversized batch, found " + tagged(bus(helper, WASHER_OUTPUT)));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the steam ore washer"))
                .thenExecute(() -> {
                    helper.assertTrue(output.getSlots() >= 4, "The steam output bus needs four physical slots, found " + output.getSlots());
                    helper.assertTrue(steam.tank.fill(GTMaterials.Steam.getFluid(STEAM_FILL), FluidAction.EXECUTE) == STEAM_FILL,
                            "Steam hatch must take " + STEAM_FILL + " mB; " + where(machine));
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.COBBLESTONE), false).isEmpty(),
                            "The input bus must take one cobblestone; " + where(machine));
                    helper.assertTrue(input.insertItem(1, IntCircuitBehaviour.stack(CIRCUIT), false).isEmpty(),
                            "The input bus must take circuit " + CIRCUIT + "; " + where(machine));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the oversized probe batch; " + where(machine)))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && OVERSIZED_RECIPE.equals(recipe.id),
                            "Expected the real oversized recipe, found " + (recipe == null ? "none" : recipe.id) + "; " + where(machine));
                    helper.assertTrue(logic.getDuration() == BATCH_TICKS, "The probe must keep its " + BATCH_TICKS + "-tick duration; " + where(machine));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getProgress() >= 1, "Waiting for progress 1; " + where(machine)))
                .thenExecute(() -> {
                    for (int slot = 0; slot < output.getSlots(); slot++) {
                        output.setStackInSlot(slot, new ItemStack(Items.DIRT, 64));
                    }
                    helper.assertTrue(tagged(output) == 0, "The obstruction must leave no room for the output; " + where(machine));
                    blocked[0] = true;
                })
                .thenWaitUntil(() -> helper.assertFalse(logic.isWorking(), "Waiting for the oversized batch to be paid; " + where(machine)))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(count(input, Items.COBBLESTONE) == 0, "The paid batch must consume its cobblestone once; " + where(machine));
                    helper.assertTrue(tagged(output) == 0, "The blocked bus must stay empty of the oversized output; " + where(machine));
                    saved[0] = save(helper, WASHER_CONTROLLER);
                })
                .thenExecute(() -> reload(helper, WASHER_CONTROLLER, saved[0]))
                .thenWaitUntil(() -> helper.assertTrue(controller(helper, WASHER_CONTROLLER).isFormed(),
                        "Waiting for the reloaded ore washer; " + state(helper, WASHER_CONTROLLER)))
                .thenExecute(() -> {
                    var reloadedBus = bus(helper, WASHER_OUTPUT);
                    helper.assertTrue(tagged(reloadedBus) == 0, "The reloaded machine must not use the blocked bus; " + state(helper, WASHER_CONTROLLER));
                    for (int slot = 0; slot < reloadedBus.getSlots(); slot++) reloadedBus.setStackInSlot(slot, ItemStack.EMPTY);
                    blocked[0] = false;
                })
                .thenWaitUntil(() -> helper.assertTrue(tagged(bus(helper, WASHER_OUTPUT)) == OVERSIZED_COUNT,
                        "Waiting for " + OVERSIZED_COUNT + " tagged items; " + state(helper, WASHER_CONTROLLER)))
                .thenIdle(20)
                .thenExecute(() -> {
                    var after = bus(helper, WASHER_OUTPUT);
                    helper.assertTrue(tagged(after) == OVERSIZED_COUNT,
                            "Exactly " + OVERSIZED_COUNT + " tagged items expected once, found " + tagged(after));
                    helper.assertTrue(count(after, Items.DIRT) == 0, "The obstruction must be fully cleared");
                    helper.assertTrue(count(input, Items.COBBLESTONE) == 0, "No cobblestone may remain");
                    helper.assertTrue(ItemStack.matches(input.getStackInSlot(1), IntCircuitBehaviour.stack(CIRCUIT)),
                            "The configured circuit must be retained");
                    helper.assertTrue(steam.tank.getFluidInTank(0).getAmount() < STEAM_FILL, "The paid batch must consume steam");
                    helper.assertFalse(controller(helper, WASHER_CONTROLLER).getRecipeLogic().isWorking(),
                            "No extra batch after the paid oversized delivery");
                    for (int slot = 0; slot < after.getSlots(); slot++) after.setStackInSlot(slot, ItemStack.EMPTY);
                })
                .thenIdle(10)
                .thenExecute(() -> helper.assertTrue(tagged(bus(helper, WASHER_OUTPUT)) == 0,
                        "No duplicate pending output may remain after the single 256-item delivery"))
                .thenSucceed();
    }

    private static SteamParallelMultiblockMachine controller(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof SteamParallelMultiblockMachine, "Expected a steam controller at " + pos + ", found " + machine);
        return (SteamParallelMultiblockMachine) machine;
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof FluidHatchPartMachine, "Expected a steam fluid hatch at " + pos + ", found " + machine);
        return (FluidHatchPartMachine) machine;
    }

    private static IItemHandlerModifiable bus(GameTestHelper helper, BlockPos pos) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof ItemBusPartMachine, "Expected a steam item bus at " + pos + ", found " + machine);
        return ((ItemBusPartMachine) machine).getInventory();
    }

    private static CompoundTag save(GameTestHelper helper, BlockPos pos) {
        var blockEntity = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
        helper.assertTrue(blockEntity != null, "The controller block entity must exist before saving at " + pos);
        CompoundTag tag = blockEntity.saveWithFullMetadata();
        helper.assertFalse(tag.isEmpty(), "The controller save must not be empty");
        return tag;
    }

    private static void reload(GameTestHelper helper, BlockPos pos, CompoundTag tag) {
        var level = helper.getLevel();
        BlockPos absolute = helper.absolutePos(pos);
        var state = level.getBlockState(absolute);
        CompoundTag copy = tag.copy();
        level.removeBlock(absolute, false);
        level.setBlockAndUpdate(absolute, state);
        var blockEntity = level.getBlockEntity(absolute);
        helper.assertTrue(blockEntity != null, "The reloaded controller block entity must exist at " + pos);
        blockEntity.load(copy);
        controller(helper, pos).onLoad();
    }

    private static int lpg(FluidHatchPartMachine hatch) {
        FluidStack stack = hatch.tank.getFluidInTank(0);
        return !stack.isEmpty() && stack.getFluid() == GTMaterials.LPG.getFluid() ? stack.getAmount() : 0;
    }

    private static int tagged(IItemHandler bus) {
        int total = 0;
        for (int slot = 0; slot < bus.getSlots(); slot++) {
            ItemStack stack = bus.getStackInSlot(slot);
            if (stack.is(OVERSIZED_ITEM) && OVERSIZED_TAG.equals(stack.getTag())) total += stack.getCount();
        }
        return total;
    }

    private static int count(IItemHandler bus, Item item) {
        int total = 0;
        for (int slot = 0; slot < bus.getSlots(); slot++) {
            ItemStack stack = bus.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static CompoundTag outputTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("routing_probe", "oversized_256");
        return tag;
    }

    private static String state(GameTestHelper helper, BlockPos pos) {
        return where(controller(helper, pos));
    }

    private static String where(SteamParallelMultiblockMachine machine) {
        RecipeLogic logic = machine.getRecipeLogic();
        return "formed=" + machine.isFormed() + " status=" + logic.getStatus() + " progress="
                + logic.getProgress() + "/" + logic.getDuration();
    }
}
