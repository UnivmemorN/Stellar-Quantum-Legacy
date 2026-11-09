package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.IndustrialCombustorMachine;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Restart and invalidation behaviour of the industrial combustors.
 *
 * <p>The source recipe logic persists the paid burn, the carried fuel remainder and the throttle;
 * the port's primitive predecessor keeps the paid burn across an asynchronous structure
 * revalidation while the 1.9 large combustor reset the logic on invalidation. The save/load test
 * therefore requires the paid burn to be restored exactly from the controller's main NBT before a
 * single tick runs, and never allows duplication: the restored paid ticks must equal the saved
 * snapshot, no extra HU may appear, and the leftover fuel must not change. A broken shell must stop
 * production, freeze the paid burn and recover without charging extra fuel.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorRestartTest {

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 500)
    public static void controllerNbtReloadKeepsThePaidBurnOrResetsItWithoutDuplication(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        int[] saved = new int[3];
        long[] savedHeat = new long[2];
        HeatContainer[] expectedHeat = { null };
        // The detached revalidation window is sampled here and hard-failed in a later step: an
        // assertion thrown inside thenWaitUntil only retries, so it cannot be the sole guard for a
        // frozen-burn invariant.
        int[] detachedTicks = new int[1];
        int[] detachedMinRemaining = new int[1];
        int[] detachedMaxRemaining = new int[1];
        int[] detachedMaxLastTickHeat = new int[1];
        int[] detachedMinCoal = new int[1];
        int[] detachedMaxCoal = new int[1];
        long[] detachedMinHeat = new long[1];
        long[] detachedMaxHeat = new long[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the bronze combustor; " + rig.describe()))
                .thenExecute(() -> rig.loadItem(0, new ItemStack(Items.COAL, 2)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0 &&
                                rig.machine().lastTickHeat() > 0,
                        "Waiting for a paid coal burn; " + rig.describe()))
                .thenIdle(3)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.remainingFuelTicks() > 0 &&
                                    rig.heat(0).getHeatStored() > 0,
                            "The paid burn must be real before saving the controller; " + rig.describe());
                })
                .thenExecute(() -> {
                    var level = helper.getLevel();
                    BlockPos absolute = helper.absolutePos(controller);
                    // Mandatory order: snapshot the live state and the main NBT in the same tick,
                    // physically break and re-place the controller, load that snapshot, and read the
                    // paid burn back in this same step, before any tick can advance it.
                    // Capture the live state and the NBT in the same tick: a separate step would
                    // let one generation tick invalidate the exact hatch comparison below.
                    saved[0] = rig.machine().remainingFuelTicks();
                    saved[1] = rig.machine().lastTickHeat();
                    saved[2] = rig.itemCount(Items.COAL);
                    savedHeat[0] = rig.heat(0).getHeatStored();
                    savedHeat[1] = rig.heat(0).getTemperature();
                    var blockEntity = level.getBlockEntity(absolute);
                    helper.assertTrue(blockEntity != null,
                            "The combustor controller block entity must exist before saving its NBT");
                    CompoundTag tag = blockEntity.saveWithFullMetadata().copy();
                    BlockState state = level.getBlockState(absolute);
                    level.removeBlock(absolute, false);
                    level.setBlockAndUpdate(absolute, state);
                    var fresh = level.getBlockEntity(absolute);
                    helper.assertTrue(fresh != null,
                            "The reloaded combustor controller block entity must exist at " + absolute);
                    helper.assertTrue(fresh != blockEntity,
                            "The reload must physically replace the controller block entity so the " +
                                    "restored paid burn can only come from the saved NBT snapshot");
                    fresh.load(tag.copy());
                    var restored = MetaMachine.getMachine(level, absolute);
                    helper.assertTrue(restored instanceof IndustrialCombustorMachine,
                            "The reloaded controller must still be an industrial combustor, found " + restored);
                    var machine = (IndustrialCombustorMachine) restored;
                    machine.onLoad();

                    int remaining = machine.remainingFuelTicks();
                    helper.assertTrue(remaining == saved[0],
                            "The paid burn must be restored exactly from the main NBT before any tick: " +
                                    "saved " + saved[0] + " ticks, restored " + remaining + " ticks; " +
                                    rig.describe());
                    // Hatch state is real block-entity state, not controller state; the reload of the
                    // controller itself must not change it.
                    helper.assertTrue(rig.heat(0).getHeatStored() == savedHeat[0],
                            "Reloading the controller must not rewrite the real hatch HU: saved " +
                                    savedHeat[0] + ", found " + rig.heat(0).getHeatStored() + "; " +
                                    rig.describe());
                    helper.assertTrue(rig.heat(0).getTemperature() == savedHeat[1],
                            "Reloading the controller must not rewrite the real hatch temperature: saved " +
                                    savedHeat[1] + " K, found " + rig.heat(0).getTemperature() + " K; " +
                                    rig.describe());
                    helper.assertTrue(rig.itemCount(Items.COAL) == saved[2],
                            "Loading the saved controller before any tick must not consume or create " +
                                    "coal: saved " + saved[2] + " coal, found " +
                                    rig.itemCount(Items.COAL) + "; " + rig.describe());
                    // The physical hatch survives the controller reload untouched, so it stays the
                    // authoritative part-owned container the native async scan must reattach.
                    expectedHeat[0] = rig.heat(0);
                })
                // The formed flag is persisted, so it starts true from the NBT while the new
                // controller's part list is still empty: only the native async structure scan
                // reattaches the real, already-inspected part-owned container, exactly like the
                // boiler reload test. The wait is satisfied only by the real attachment, never by a
                // detached return, and the whole detached window is sampled: not one paid tick may
                // be spent on the detached bank (no progress, no heat, no fuel, no hatch rewrite).
                .thenWaitUntil(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.isFormed(),
                            "The persisted formed flag must survive the controller reload; " +
                                    rig.describe());
                    if (!machine.isPartsReady()) {
                        int remaining = machine.remainingFuelTicks();
                        int coal = rig.itemCount(Items.COAL);
                        long heatStored = rig.heat(0).getHeatStored();
                        if (detachedTicks[0] == 0) {
                            detachedMinRemaining[0] = remaining;
                            detachedMaxRemaining[0] = remaining;
                            detachedMinCoal[0] = coal;
                            detachedMaxCoal[0] = coal;
                            detachedMinHeat[0] = heatStored;
                            detachedMaxHeat[0] = heatStored;
                        } else {
                            detachedMinRemaining[0] = Math.min(detachedMinRemaining[0], remaining);
                            detachedMaxRemaining[0] = Math.max(detachedMaxRemaining[0], remaining);
                            detachedMinCoal[0] = Math.min(detachedMinCoal[0], coal);
                            detachedMaxCoal[0] = Math.max(detachedMaxCoal[0], coal);
                            detachedMinHeat[0] = Math.min(detachedMinHeat[0], heatStored);
                            detachedMaxHeat[0] = Math.max(detachedMaxHeat[0], heatStored);
                        }
                        detachedMaxLastTickHeat[0] = Math.max(detachedMaxLastTickHeat[0],
                                machine.lastTickHeat());
                        detachedTicks[0]++;
                    }
                    // Only actual attachment satisfies this wait: no unconditional successful
                    // detached return, so the following step always sees a reattached bank.
                    helper.assertTrue(machine.isPartsReady(),
                            "Awaiting native part attachment after the controller reload; " +
                                    rig.describe());
                    // Then proceed to the real attached bank verification: the attached list must
                    // be exactly the one real part-owned container that survived the reload.
                    var containers = machine.getHeatBank().getContainers();
                    helper.assertTrue(containers.size() == 1 && containers.get(0) == expectedHeat[0],
                            "Waiting for the reloaded combustor's native structure scan to reattach " +
                                    "the real heat container, found " + containers.size() +
                                    " attached container(s); " + rig.describe());
                })
                .thenExecute(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.isPartsReady(),
                            "The reattached controller must be parts-ready to spend paid ticks; " +
                                    rig.describe());
                    // The sampled detached window is asserted here, where a violation fails the
                    // test immediately instead of being retried by the wait.
                    helper.assertTrue(detachedTicks[0] == 0 ||
                                    (detachedMinRemaining[0] == saved[0] &&
                                            detachedMaxRemaining[0] == saved[0]),
                            "A reloaded controller whose real parts were still detached must freeze " +
                                    "the paid burn at " + saved[0] + " ticks; over " +
                                    detachedTicks[0] + " detached tick(s) the burn ranged " +
                                    detachedMinRemaining[0] + ".." + detachedMaxRemaining[0] +
                                    "; " + rig.describe());
                    helper.assertTrue(detachedMaxLastTickHeat[0] == 0,
                            "A reloaded controller whose real parts were still detached must " +
                                    "deliver no heat, but reported " + detachedMaxLastTickHeat[0] +
                                    "; " + rig.describe());
                    helper.assertTrue(detachedTicks[0] == 0 ||
                                    (detachedMinCoal[0] == saved[2] &&
                                            detachedMaxCoal[0] == saved[2]),
                            "A reloaded controller whose real parts were still detached must not " +
                                    "charge fuel; over " + detachedTicks[0] + " detached tick(s) the " +
                                    "coal count ranged " + detachedMinCoal[0] + ".." +
                                    detachedMaxCoal[0] + ", saved " + saved[2] + "; " +
                                    rig.describe());
                    helper.assertTrue(detachedTicks[0] == 0 ||
                                    (detachedMinHeat[0] == savedHeat[0] &&
                                            detachedMaxHeat[0] == savedHeat[0]),
                            "The detached reload must leave the real part-owned hatch HU untouched; " +
                                    "over " + detachedTicks[0] + " detached tick(s) the hatch HU " +
                                    "ranged " + detachedMinHeat[0] + ".." + detachedMaxHeat[0] +
                                    ", saved " + savedHeat[0] + "; " + rig.describe());
                    int remaining = machine.remainingFuelTicks();
                    helper.assertTrue(remaining > 0,
                            "The carried paid burn must still be active after revalidation, found " +
                                    remaining + "; " + rig.describe());
                    helper.assertTrue(remaining <= saved[0],
                            "Revalidation must never extend the paid burn: saved " + saved[0] +
                                    ", now " + remaining + "; " + rig.describe());
                    // The detached window may not eat the paid burn: after reattachment only the
                    // ticks since the scan finished can have been spent, so the drop is bounded.
                    helper.assertTrue(saved[0] - remaining <= 2,
                            "Waiting for the native scan to reattach the parts must not spend the paid " +
                                    "burn: saved " + saved[0] + " ticks, now " + remaining + "; " +
                                    rig.describe());
                    helper.assertTrue(machine.throttle() == 100,
                            "The default source throttle must survive the reload; " + rig.describe());
                    helper.assertTrue(machine.currentTemperature() >= savedHeat[1] - 1,
                            "The real hatch temperature must survive the controller reload: saved " +
                                    savedHeat[1] + " K, now " + machine.currentTemperature() +
                                    " K; " + rig.describe());
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    int remaining = machine.remainingFuelTicks();
                    helper.assertTrue(remaining <= saved[0],
                            "A carried paid burn must keep counting down after revalidation: saved " +
                                    saved[0] + ", now " + remaining + "; " + rig.describe());
                    helper.assertTrue(rig.itemCount(Items.COAL) <= saved[2],
                            "The reloaded burn must not duplicate fuel; " + rig.describe());
                    helper.assertTrue(rig.heat(0).getHeatStored() >= savedHeat[0],
                            "A carried burn must keep adding real HU after revalidation; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void aBrokenShellStopsProductionAndRecoversAfterRestore(GameTestHelper helper) {
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, IndustrialCombustorProfile.BRONZE,
                controller, List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        int[] frozenCoal = new int[1];
        long[] frozenHeat = new long[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the bronze combustor; " + rig.describe()))
                .thenExecute(() -> rig.loadItem(0, new ItemStack(Items.COAL, 2)))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0 &&
                                rig.machine().lastTickHeat() > 0,
                        "Waiting for a paid coal burn; " + rig.describe()))
                .thenExecute(() -> helper.setBlock(controller.offset(3, 0, 2),
                        Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> helper.assertTrue(!rig.machine().isFormed(),
                        "Breaking a real casing must invalidate the combustor; " + rig.describe()))
                .thenExecute(() -> {
                    // Capture after invalidation so the break tick itself cannot make the
                    // "stopped producing" ledger flaky.
                    frozenCoal[0] = rig.itemCount(Items.COAL);
                    frozenHeat[0] = rig.totalHeatStored();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(rig.totalHeatStored() == frozenHeat[0],
                            "An invalid combustor must not create heat; saved " + frozenHeat[0] +
                                    " HU, now " + rig.totalHeatStored() + "; " + rig.describe());
                    helper.assertTrue(machine.lastTickHeat() == 0,
                            "An invalid combustor must not report last-tick heat; " + rig.describe());
                    helper.assertTrue(rig.itemCount(Items.COAL) == frozenCoal[0],
                            "An invalid combustor must not consume fuel; saved " + frozenCoal[0] +
                                    " coal, now " + rig.itemCount(Items.COAL) + "; " + rig.describe());
                    helper.setBlock(controller.offset(3, 0, 2),
                            IndustrialCombustorProfile.BRONZE.casing().defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Restoring the casing must reform the combustor; " + rig.describe()))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "The restored combustor must resume the prepaid burn, not charge a new coal; " +
                                rig.describe()))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().lastTickHeat() > 0,
                            "The restored combustor must produce real heat again; " + rig.describe());
                    helper.assertTrue(rig.totalHeatStored() >= frozenHeat[0],
                            "The restored combustor must not lose the real hatch HU; " + rig.describe());
                    int resumed = rig.machine().remainingFuelTicks();
                    int coal = rig.itemCount(Items.COAL);
                    helper.assertTrue(resumed > 0,
                            "The restored combustor must resume its prepaid burn; " + rig.describe());
                    // The resumed burn is already paid, so no leftover coal may be charged for it.
                    helper.assertTrue(coal == frozenCoal[0],
                            "While the prepaid burn resumes, the leftover coal must stay untouched: " +
                                    "frozen " + frozenCoal[0] + " coal, now " + coal + "; " +
                                    rig.describe());
                })
                .thenSucceed();
    }
}
