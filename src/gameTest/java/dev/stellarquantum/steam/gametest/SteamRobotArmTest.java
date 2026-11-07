package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.cover.RobotArmCover;
import com.gregtechceu.gtceu.common.cover.data.TransferMode;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.CoverPlaceBehavior;
import com.gregtechceu.gtceu.common.machine.storage.BufferMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamRobotArmTest {

    // Independent expectations: the ULV robot arm shares the project's 8 items/s ULV budget, so TRANSFER_ANY moves
    // exactly 8 items per full 20-tick window. TRANSFER_EXACT and KEEP_EXACT legitimately move smaller amounts, and
    // the exact mode can bank a window's budget, so only the TRANSFER_ANY test assumes 8 items per window.
    private static final int ITEMS_PER_SECOND = 8;
    private static final int WINDOW_TICKS = 20;
    private static final int KEEP_EXACT_ITEMS = 11;
    // Shared contract for the item and cover handed over by the production change.
    private static final ResourceLocation ARM_ITEM_ID = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
            "ulv_robot_arm");
    private static final ResourceLocation ARM_COVER_ID = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
            "robot_arm.ulv");
    // GTM-owned tooltip keys: duplicated as literals so the test does not drift with production.
    private static final String ARM_TOOLTIP_KEY = "item.gtceu.robot.arm.tooltip";
    private static final String RATE_TOOLTIP_KEY = "gtceu.universal.tooltip.item_transfer_rate";

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void installsRegisteredUlvRobotArmCover(GameTestHelper helper) {
        Fixture fixture = install(helper);
        helper.assertTrue(fixture.cover().getTransferMode() == TransferMode.TRANSFER_ANY,
                "A freshly installed robot arm must start in TRANSFER_ANY");
        assertTooltips(helper, fixture.arm());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void transferAnyMovesTwoFullWindowsAndATail(GameTestHelper helper) {
        Fixture fixture = install(helper);
        fixture.cover().setTransferMode(TransferMode.TRANSFER_ANY);
        long[] windowStart = new long[1];
        GameTestSequence sequence = startMeasuredWindow(helper, fixture, 20, windowStart);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 1, 8, 12);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 2, 16, 4);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 3, 20, 0);
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void transferExactWaitsForTheWholeBatch(GameTestHelper helper) {
        Fixture fixture = install(helper);
        fixture.cover().setTransferMode(TransferMode.TRANSFER_EXACT);
        fixture.cover().setGlobalTransferLimit(7);
        long[] windowStart = new long[1];
        GameTestSequence sequence = startMeasuredWindow(helper, fixture, 6, windowStart);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 1, 0, 6);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 2, 0, 6);
        sequence = sequence.thenExecute(() -> helper.assertTrue(fixture.source().getInventory()
                        .insertItem(0, new ItemStack(Items.FLINT), false).isEmpty(),
                "Topping the source up from six to seven items must succeed"));
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 3, 7, 0);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 4, 7, 0);
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void keepExactFillsToTheAmountAndOnlyRefillsTheGap(GameTestHelper helper) {
        Fixture fixture = install(helper);
        fixture.cover().setTransferMode(TransferMode.KEEP_EXACT);
        fixture.cover().setGlobalTransferLimit(KEEP_EXACT_ITEMS);
        long[] windowStart = new long[1];
        GameTestSequence sequence = startMeasuredWindow(helper, fixture, 20, windowStart);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 1, 8, 12);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 2, KEEP_EXACT_ITEMS, 9);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 3, KEEP_EXACT_ITEMS, 9);
        sequence = sequence.thenExecute(() -> helper.assertTrue(
                fixture.target().getInventory().extractItem(0, 4, false).getCount() == 4,
                "Taking four items out of the kept stock must succeed"));
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 4, KEEP_EXACT_ITEMS, 5);
        sequence = expectWindowEnd(helper, sequence, fixture, windowStart, 5, KEEP_EXACT_ITEMS, 5);
        sequence.thenSucceed();
    }

    /**
     * Places the real robot arm item on a real GTM item buffer whose UP side faces a second buffer, so the native
     * cover import/export logic runs exactly as it does in game.
     */
    private static Fixture install(GameTestHelper helper) {
        BlockPos sourcePos = new BlockPos(0, 1, 0);
        BlockPos targetPos = sourcePos.above();
        helper.setBlock(sourcePos, GTMachines.BUFFER[GTValues.LV].getBlock());
        helper.setBlock(targetPos, GTMachines.BUFFER[GTValues.LV].getBlock());
        BufferMachine source = (BufferMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(sourcePos));
        BufferMachine target = (BufferMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(targetPos));

        helper.assertTrue(ForgeRegistries.ITEMS.containsKey(ARM_ITEM_ID), "Missing registered item " + ARM_ITEM_ID);
        ItemStack arm = new ItemStack(ForgeRegistries.ITEMS.getValue(ARM_ITEM_ID));
        var definition = GTRegistries.COVERS.get(ARM_COVER_ID);
        helper.assertTrue(definition != null, "Missing registered cover " + ARM_COVER_ID);
        helper.assertTrue(CoverPlaceBehavior.isCoverBehaviorItem(arm, null, cover -> cover == definition),
                "The robot arm item must place the registered " + ARM_COVER_ID);
        ICoverable covers = source.getCoverContainer();
        helper.assertTrue(covers.placeCoverOnSide(Direction.UP, arm, definition, null),
                "The ULV robot arm must attach to an item buffer");
        helper.assertTrue(covers.getCoverAtSide(Direction.UP) instanceof RobotArmCover,
                "The robot arm cover must be attached after placement");
        RobotArmCover cover = (RobotArmCover) covers.getCoverAtSide(Direction.UP);
        helper.assertTrue(cover.tier == GTValues.ULV, "Expected the ULV tier, got " + cover.tier);
        helper.assertTrue(cover.maxItemTransferRate == ITEMS_PER_SECOND,
                "Expected the " + ITEMS_PER_SECOND + " items/s ULV budget, got " + cover.maxItemTransferRate);
        cover.setIo(IO.OUT);
        return new Fixture(source, target, covers, cover, arm);
    }

    /**
     * The item and rate tooltips come from GTM's lang files. An untranslated key renders as the key itself, so the
     * guards reject that before matching the exact lines in both tooltip modes.
     */
    private static void assertTooltips(GameTestHelper helper, ItemStack arm) {
        String purposeLine = Component.translatable(ARM_TOOLTIP_KEY).getString();
        String rateLine = Component.translatable(RATE_TOOLTIP_KEY, ITEMS_PER_SECOND).getString();
        helper.assertFalse(purposeLine.equals(ARM_TOOLTIP_KEY),
                "The robot arm purpose tooltip must be translated, got '" + purposeLine + "'");
        helper.assertTrue(rateLine.contains(ITEMS_PER_SECOND + " items/s"),
                "The localized rate tooltip must render " + ITEMS_PER_SECOND + " items/s, got '" + rateLine + "'");
        for (TooltipFlag flag : new TooltipFlag[] { TooltipFlag.NORMAL, TooltipFlag.ADVANCED }) {
            List<String> lines = arm.getTooltipLines(null, flag).stream().map(Component::getString).toList();
            helper.assertTrue(lines.stream().filter(purposeLine::equals).count() == 1,
                    flag + " tooltip must contain exactly one purpose line '" + purposeLine + "', got " + lines);
            helper.assertTrue(lines.stream().filter(rateLine::equals).count() == 1,
                    flag + " tooltip must contain exactly one rate line '" + rateLine + "', got " + lines);
        }
    }

    /**
     * Warms the cover up while both buffers are empty until the real 20-tick budget window restarts, then fills the
     * source. Measuring from that aligned tick keeps every expected count tied to the cover's own budget windows.
     */
    private static GameTestSequence startMeasuredWindow(GameTestHelper helper, Fixture fixture, int sourceItems,
                                                        long[] windowStart) {
        return helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(fixture.covers().getOffsetTimer() % WINDOW_TICKS == 0,
                        "Waiting for the robot arm transfer window to align"))
                .thenExecute(() -> {
                    helper.assertTrue(totalItems(fixture.source()) == 0,
                            "The robot arm must be idle before measuring");
                    fixture.source().getInventory().setStackInSlot(0, new ItemStack(Items.FLINT, sourceItems));
                    windowStart[0] = fixture.covers().getOffsetTimer();
                });
    }

    private static GameTestSequence expectWindowEnd(GameTestHelper helper, GameTestSequence sequence, Fixture fixture,
                                                    long[] windowStart, int window, int targetItems,
                                                    int sourceItems) {
        long elapsed = (long) WINDOW_TICKS * window;
        return sequence
                .thenWaitUntil(() -> helper.assertTrue(fixture.covers().getOffsetTimer() - windowStart[0] == elapsed,
                        "Waiting for transfer window " + window + " to end"))
                .thenExecute(() -> {
                    helper.assertTrue(fixture.covers().getOffsetTimer() - windowStart[0] == elapsed,
                            "Transfer window " + window + " must be measured at its exact end tick");
                    helper.assertTrue(totalItems(fixture.target()) == targetItems,
                            "Window " + window + " destination expected " + targetItems + " items, got "
                                    + totalItems(fixture.target()));
                    helper.assertTrue(totalItems(fixture.source()) == sourceItems,
                            "Window " + window + " source expected " + sourceItems + " items, got "
                                    + totalItems(fixture.source()));
                });
    }

    private static int totalItems(BufferMachine machine) {
        int total = 0;
        for (int slot = 0; slot < machine.getInventory().getSlots(); slot++) {
            total += machine.getInventory().getStackInSlot(slot).getCount();
        }
        return total;
    }

    private record Fixture(BufferMachine source, BufferMachine target, ICoverable covers, RobotArmCover cover,
                           ItemStack arm) {}
}
