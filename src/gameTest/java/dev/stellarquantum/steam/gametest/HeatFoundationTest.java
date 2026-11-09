package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.chance.logic.ChanceLogic;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatCapability;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.IHeatNode;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Foundation-level heat GameTests: LV hatch caps, side-bound Forge views, runtime quotas,
 * conservation, persistence/lifecycle and the wire/json round trips needed by a dedicated server.
 *
 * <p>Every failure message includes the current HU/T/flow state so an acceptance run can tell a
 * broken production law from a stale test expectation.
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatFoundationTest {

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void lvHatchesExposeSourceRatingsAndDirectionalViews(GameTestHelper helper) {
        var input = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH);
        var output = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, true, Direction.UP);
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            assertLvRatings(helper, input);
            assertLvRatings(helper, output);

            // The input hatch accepts all six world faces; the output hatch only its front.
            for (Direction side : Direction.values()) {
                helper.assertTrue(input.canInputHeat(side),
                        "Import hatch must accept heat from " + side + "; " + HeatTestRig.describe(input));
                helper.assertFalse(input.canOutputHeat(side),
                        "Import hatch must never output heat from " + side + "; " + HeatTestRig.describe(input));
            }
            helper.assertFalse(output.canInputHeat(output.getFrontFacing()),
                    "Export hatch must not accept heat from its front; " + HeatTestRig.describe(output));
            helper.assertTrue(output.canOutputHeat(output.getFrontFacing()),
                    "Export hatch must output from its front (" + output.getFrontFacing() + "); " +
                            HeatTestRig.describe(output));
            for (Direction side : Direction.values()) {
                if (side == output.getFrontFacing()) continue;
                helper.assertFalse(output.canOutputHeat(side),
                        "Export hatch must not output from " + side + "; " + HeatTestRig.describe(output));
            }
            helper.assertFalse(output.canOutputHeat(null),
                    "Export hatch must reject a directionless output; " + HeatTestRig.describe(output));

            var inputBe = blockEntity(helper, HeatTestRig.STANDALONE_A);
            for (Direction side : Direction.values()) {
                var view = inputBe.getCapability(HeatCapability.HEAT, side).orElse(null);
                helper.assertTrue(view != null,
                        "Import hatch capability must exist on every side, missing " + side + "; " +
                                HeatTestRig.describe(input));
                helper.assertTrue(view.getMaxInputHeatFlow() == HeatTestRig.LV_HEAT_FLOW &&
                                view.getMaxOutputHeatFlow() == 0,
                        "Import hatch side view must be receive-only on " + side + "; " +
                                HeatTestRig.describe(input));
                helper.assertTrue(view.extractHeat(1, true) == 0,
                        "Import hatch side view must never export on " + side + "; " +
                                HeatTestRig.describe(input));
                helper.assertTrue(view.receiveHeat(1, 400, true) == 1,
                        "Import hatch side view must receive on " + side + "; " +
                                HeatTestRig.describe(input));
                helper.assertTrue(view.receiveHeat(1, 400, false) == 1,
                        "Import hatch side view must really receive on " + side + "; " +
                                HeatTestRig.describe(input));
            }
            helper.assertTrue(input.getHeatContainer().getHeatStored() == Direction.values().length,
                    "The import hatch must accept one HU from every face, stored " +
                            input.getHeatContainer().getHeatStored() + " HU; " +
                            HeatTestRig.describe(input));
            var outputBe = blockEntity(helper, HeatTestRig.STANDALONE_B);
            output.getHeatContainer().changeHeat(500 - output.getHeatContainer().getHeatStored());
            output.getHeatContainer().setTemperature(450);
            for (Direction side : Direction.values()) {
                var view = outputBe.getCapability(HeatCapability.HEAT, side).orElse(null);
                helper.assertTrue(view != null,
                        "Export hatch capability must exist on every side, missing " + side + "; " +
                                HeatTestRig.describe(output));
                if (side == output.getFrontFacing()) {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == HeatTestRig.LV_HEAT_FLOW,
                            "Export hatch front view must allow 640 HU/t; " + HeatTestRig.describe(output));
                    helper.assertTrue(view.extractHeat(100, true) == 100,
                            "Export hatch front view must export heat; " + HeatTestRig.describe(output));
                } else {
                    helper.assertTrue(view.getMaxOutputHeatFlow() == 0,
                            "Export hatch must not allow output on " + side + "; " +
                                    HeatTestRig.describe(output));
                    helper.assertTrue(view.extractHeat(100, false) == 0,
                            "Export hatch must not export heat on " + side + "; " +
                                    HeatTestRig.describe(output));
                }
                helper.assertTrue(view.receiveHeat(100, 600, false) == 0,
                        "Export hatch must never receive heat on " + side + "; " +
                                HeatTestRig.describe(output));
            }
            var unsided = outputBe.getCapability(HeatCapability.HEAT, null).orElse(null);
            helper.assertTrue(unsided != null && unsided.extractHeat(100, false) == 0 &&
                            unsided.getMaxOutputHeatFlow() == 0,
                    "A directionless export view must be inert, not a bypass; " +
                            HeatTestRig.describe(output));
            helper.assertTrue(output.getHeatContainer().receiveHeat(1, HeatTestRig.LV_MAX_TEMPERATURE, true) == 0,
                    "Export hatch must reject external receive even through its own container; " +
                            HeatTestRig.describe(output));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void quotaSimulationAndLongBoundariesAreStateSafe(GameTestHelper helper) {
        var input = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH);
        var output = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, true, Direction.UP);
        var source = output.getHeatContainer();
        var sink = input.getHeatContainer();
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    long beforeHu = sink.getHeatStored();
                    int beforeT = sink.getTemperature();
                    long simulated = sink.receiveHeat(1000, 450, true);
                    helper.assertTrue(simulated == HeatTestRig.LV_HEAT_FLOW,
                            "A fresh LV import hatch must simulate at most 640 HU/t, got " + simulated + "; " +
                                    HeatTestRig.describe(input));
                    for (int i = 0; i < 4; i++) {
                        helper.assertTrue(sink.receiveHeat(1000, 450, true) == simulated,
                                "Repeated simulation must not consume the runtime quota; " +
                                        HeatTestRig.describe(input));
                    }
                    helper.assertTrue(sink.getHeatStored() == beforeHu && sink.getTemperature() == beforeT,
                            "Simulation must not change HU/T; " + HeatTestRig.describe(input));
                    long accepted = sink.receiveHeat(640, 450, false);
                    helper.assertTrue(accepted == HeatTestRig.LV_HEAT_FLOW,
                            "First real receive must accept 640 HU, got " + accepted + "; " +
                                    HeatTestRig.describe(input));
                    helper.assertTrue(sink.getTemperature() == 450,
                            "Hotter source temperature must be adopted; " + HeatTestRig.describe(input));
                    long afterFirst = sink.getHeatStored();
                    helper.assertTrue(sink.receiveHeat(1, 450, false) == 0,
                            "Second receive in the same tick must be quota-blocked; " +
                                    HeatTestRig.describe(input));
                    helper.assertTrue(sink.receiveHeat(1, 450, true) == 0 &&
                                    sink.getHeatStored() == afterFirst,
                            "Simulation after an exhausted quota must stay 0 and change nothing; " +
                                    HeatTestRig.describe(input));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    source.changeHeat(2000 - source.getHeatStored());
                    source.setTemperature(500);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    long before = source.getHeatStored();
                    long simulated = source.extractHeat(1000, true);
                    helper.assertTrue(simulated == HeatTestRig.LV_HEAT_FLOW,
                            "A fresh LV export hatch must simulate at most 640 HU/t, got " + simulated + "; " +
                                    HeatTestRig.describe(output));
                    for (int i = 0; i < 4; i++) {
                        helper.assertTrue(source.extractHeat(1000, true) == simulated,
                                "Repeated extract simulation must not consume the runtime quota; " +
                                        HeatTestRig.describe(output));
                    }
                    helper.assertTrue(source.getHeatStored() == before,
                            "Extract simulation must not change HU; " + HeatTestRig.describe(output));
                    long first = source.extractHeat(400, false);
                    long second = source.extractHeat(400, false);
                    helper.assertTrue(first == 400 && second == 240 && first + second == HeatTestRig.LV_HEAT_FLOW,
                            "Two extracts in one tick must total exactly 640, got " + first + "+" + second + "; " +
                                    HeatTestRig.describe(output));
                    helper.assertTrue(source.getHeatStored() == before - HeatTestRig.LV_HEAT_FLOW,
                            "Extraction must debit exactly the accepted amount; " + HeatTestRig.describe(output));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    long before = sink.getHeatStored();
                    int beforeT = sink.getTemperature();
                    helper.assertTrue(sink.receiveHeat(-7, 500, false) == 0 &&
                                    source.extractHeat(-7, false) == 0,
                            "Negative transfers must be rejected; " + HeatTestRig.describe(input) + "; " +
                                    HeatTestRig.describe(output));
                    helper.assertTrue(sink.getHeatStored() == before && sink.getTemperature() == beforeT,
                            "Negative transfers must not mutate the container; " + HeatTestRig.describe(input));

                    long huge = sink.receiveHeat(Long.MAX_VALUE, HeatTestRig.LV_MAX_TEMPERATURE, false);
                    helper.assertTrue(huge > 0 && huge <= HeatTestRig.LV_HEAT_FLOW &&
                                    sink.getHeatStored() >= before && sink.getHeatStored() <= sink.getHeatCapacity(),
                            "A Long.MAX_VALUE offer must clamp and never overflow, got accepted " + huge +
                                    "; " + HeatTestRig.describe(input));

                    long sourceBefore = source.getHeatStored();
                    long drained = source.extractHeat(Long.MAX_VALUE, false);
                    helper.assertTrue(drained == Math.min(sourceBefore, HeatTestRig.LV_HEAT_FLOW),
                            "Long.MAX_VALUE extract must be bounded by the 640 HU/t quota, got " + drained +
                                    " from " + sourceBefore + "; " + HeatTestRig.describe(output));
                    helper.assertTrue(source.getHeatStored() == sourceBefore - drained,
                            "Long.MAX_VALUE extract must debit exactly the accepted amount; " +
                                    HeatTestRig.describe(output));
                    sink.changeHeat(-sink.getHeatStored());
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void transferConservesHeatAndFullReceiverDoesNotDebitSource(GameTestHelper helper) {
        var sourceHatch = HeatTestRig.placeHeatHatch(helper, HeatTestRig.FLOW_SOURCE, true, Direction.UP);
        var receiverHatch = HeatTestRig.placeHeatHatch(helper, HeatTestRig.FLOW_RECEIVER, false, Direction.UP);
        var source = sourceHatch.getHeatContainer();
        var receiver = receiverHatch.getHeatContainer();
        long[] before = new long[2];
        long[] fullSource = { -1L };
        long[] fullReceiver = { -1L };
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    source.changeHeat(1000 - source.getHeatStored());
                    source.setTemperature(500);
                    receiver.changeHeat(-receiver.getHeatStored());
                    receiver.setTemperature(HeatTestRig.ROOM_TEMPERATURE);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    before[0] = source.getHeatStored();
                    before[1] = receiver.getHeatStored();
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    long sourceNow = source.getHeatStored();
                    long receiverNow = receiver.getHeatStored();
                    helper.assertTrue(before[0] + before[1] == sourceNow + receiverNow,
                            "Heat must be conserved across source->receiver, before " + before[0] + "+" + before[1] +
                                    " after " + sourceNow + "+" + receiverNow + "; " + HeatTestRig.describe(sourceHatch) +
                                    "; " + HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(receiverNow > before[1] && sourceNow < before[0],
                            "Heat must actually move from the export hatch to the import hatch; " +
                                    HeatTestRig.describe(sourceHatch) + "; " + HeatTestRig.describe(receiverHatch));
                })
                // User-chosen full-store semantics: a full receiver accepts 0 HU and never changes
                // its temperature, so it must never debit the sender. Only this fixture test pins
                // the full receiver to 293 K while the sender stays at 500 K; an accidental
                // contact warming would be visible here instead of hiding at the sender's 500 K.
                .thenExecute(() -> {
                    source.changeHeat(500 - source.getHeatStored());
                    source.setTemperature(500);
                    receiver.changeHeat(receiver.getHeatCapacity() - receiver.getHeatStored());
                    receiver.setTemperature(HeatTestRig.ROOM_TEMPERATURE);
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    long simulated = receiver.receiveHeat(HeatTestRig.LV_HEAT_FLOW, source.getTemperature(), true);
                    helper.assertTrue(simulated == 0,
                            "A full receiver must simulate accepting 0 HU, got " + simulated + " HU; " +
                                    HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(receiver.getHeatStored() == receiver.getHeatCapacity(),
                            "A full receiver must stay exactly full after a simulated receive, stored " +
                                    receiver.getHeatStored() + " HU; " + HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(receiver.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "A full receiver must not warm up during a simulated receive, got " +
                                    receiver.getTemperature() + " K; " + HeatTestRig.describe(receiverHatch));
                    fullSource[0] = source.getHeatStored();
                    fullReceiver[0] = receiver.getHeatStored();
                    helper.assertTrue(fullSource[0] == 500,
                            "A full receiver must not debit the source, source has " + fullSource[0] +
                                    " HU; " + HeatTestRig.describe(sourceHatch) + "; " +
                                    HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(source.getTemperature() == 500,
                            "The sender must stay at 500 K while the receiver is full, got " +
                                    source.getTemperature() + " K; " + HeatTestRig.describe(sourceHatch));
                })
                // Both stores and both temperatures must survive several further real server ticks.
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(source.getHeatStored() == fullSource[0],
                            "A full receiver must not debit the source across real server ticks, was " +
                                    fullSource[0] + " HU now " + source.getHeatStored() + " HU; " +
                                    HeatTestRig.describe(sourceHatch));
                    helper.assertTrue(receiver.getHeatStored() == fullReceiver[0],
                            "A full receiver must keep its exact HU across real server ticks, was " +
                                    fullReceiver[0] + " HU now " + receiver.getHeatStored() + " HU; " +
                                    HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(fullReceiver[0] == receiver.getHeatCapacity(),
                            "The receiver must be full at capacity " + receiver.getHeatCapacity() + " HU, was " +
                                    fullReceiver[0] + " HU; " + HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(receiver.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "A full receiver must stay at 293 K instead of being warmed by contact, got " +
                                    receiver.getTemperature() + " K; " + HeatTestRig.describe(receiverHatch));
                    helper.assertTrue(source.getTemperature() == 500,
                            "The sender temperature must stay 500 K while the receiver is full, got " +
                                    source.getTemperature() + " K; " + HeatTestRig.describe(sourceHatch));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void nbtRoundTripRestoresStateAndStaleViewsAreInert(GameTestHelper helper) {
        var first = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH);
        var firstContainer = first.getHeatContainer();
        firstContainer.changeHeat(1234 - firstContainer.getHeatStored());
        firstContainer.setTemperature(456);
        var firstBe = blockEntity(helper, HeatTestRig.STANDALONE_A);
        var snapshot = firstBe.saveWithFullMetadata();
        var staleView = firstBe.getCapability(HeatCapability.HEAT, Direction.UP).orElse(null);
        helper.assertTrue(staleView != null, "Expected a live capability before removal; " +
                HeatTestRig.describe(first));

        var second = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, false, Direction.NORTH);
        var secondBe = blockEntity(helper, HeatTestRig.STANDALONE_B);
        // Copy the tag: the saved compound must not alias live persisted state.
        secondBe.load(snapshot.copy());
        var restored = second.getHeatContainer();
        helper.assertTrue(restored != firstContainer,
                "Restoring a snapshot must not reuse the old container object");
        helper.assertTrue(restored.getHeatStored() == 1234 && restored.getTemperature() == 456,
                "NBT load must restore HU/T, got HU=" + restored.getHeatStored() + " T=" +
                        restored.getTemperature() + "K");

        helper.startSequence()
                .thenExecute(() -> helper.setBlock(HeatTestRig.STANDALONE_A, Blocks.AIR))
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertFalse(firstBe.getCapability(HeatCapability.HEAT, Direction.UP).isPresent(),
                            "Removing the block must invalidate its Forge heat view; " +
                                    HeatTestRig.describe(first));
                    helper.assertTrue(staleView.receiveHeat(100, 600, false) == 0,
                            "A stale view must reject receive after removal; " + HeatTestRig.describe(first));
                    helper.assertTrue(staleView.extractHeat(100, false) == 0,
                            "A stale view must reject extract after removal; " + HeatTestRig.describe(first));
                })
                .thenExecute(() -> {
                    var rebuilt = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false,
                            Direction.NORTH);
                    helper.assertTrue(rebuilt.getHeatContainer().getHeatStored() == 0,
                            "A rebuilt hatch must start empty instead of reusing removed state; " +
                                    HeatTestRig.describe(rebuilt));
                    helper.assertTrue(rebuilt.getHeatContainer().getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "A rebuilt hatch must start at room temperature, got " +
                                    rebuilt.getHeatContainer().getTemperature() + "K; " +
                                    HeatTestRig.describe(rebuilt));
                    helper.assertTrue(staleView.receiveHeat(100, 600, false) == 0,
                            "The old view must stay inert after the position is rebuilt; " +
                                    HeatTestRig.describe(rebuilt));
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void heatBankDrainsOddTotalsExactlyAcrossMultipleContainers(GameTestHelper helper) {
        var a = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH)
                .getHeatContainer();
        var b = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, false, Direction.NORTH)
                .getHeatContainer();
        var c = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_C, false, Direction.NORTH)
                .getHeatContainer();
        a.changeHeat(100 - a.getHeatStored());
        b.changeHeat(101 - b.getHeatStored());
        c.changeHeat(50 - c.getHeatStored());
        a.setTemperature(350);
        b.setTemperature(420);
        c.setTemperature(310);
        var bank = new HeatBank(List.of(a, b));
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            helper.assertTrue(bank.getHeatStored() == 201,
                    "HeatBank must sum 100+101 HU, got " + bank.getHeatStored());
            helper.assertTrue(bank.getHeatCapacity() == a.getHeatCapacity() + b.getHeatCapacity(),
                    "HeatBank capacity must sum its stores, got " + bank.getHeatCapacity());
            helper.assertTrue(bank.getTemperature() == 420,
                    "HeatBank temperature must be the hottest store, got " + bank.getTemperature() + "K");
            helper.assertTrue(bank.drain(101, true),
                    "Simulated odd drain of 101 from 201 HU must succeed");
            helper.assertTrue(bank.getHeatStored() == 201,
                    "Simulated drain must not change any store, got " + bank.getHeatStored());
            helper.assertTrue(bank.drain(101, false),
                    "Real odd drain of 101 from 201 HU must succeed");
            helper.assertTrue(bank.getHeatStored() == 100,
                    "Odd drain must remove exactly 101 HU with no remainder loss, got " + bank.getHeatStored());
            helper.assertFalse(bank.drain(101, false),
                    "A bank with 100 HU must refuse a 101 HU drain");
            helper.assertTrue(bank.getHeatStored() == 100,
                    "A refused drain must not mutate any store, got " + bank.getHeatStored());
            helper.assertTrue(a.getMaxOutputHeatFlow() == 0 && b.getMaxOutputHeatFlow() == 0,
                    "The bank fixture must use input hatches with outputLimit=0");
            helper.assertTrue(a.extractHeat(1, false) == 0 && b.extractHeat(1, false) == 0,
                    "External extraction from a 0-output-limit hatch must be impossible");
        }).thenExecute(() -> {
            var duplicated = new HeatBank(List.of(c, c));
            helper.assertTrue(duplicated.getHeatStored() == 50,
                    "A duplicated container must be counted once, got " + duplicated.getHeatStored());
            helper.assertFalse(duplicated.drain(51, false),
                    "A duplicated container must not fake extra HU");
            helper.assertTrue(duplicated.drain(50, false) && duplicated.getHeatStored() == 0,
                    "A duplicated bank must drain exactly its real 50 HU, got " + duplicated.getHeatStored());
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void huCapabilityAndTemperatureConditionRoundTripOnWireAndJson(GameTestHelper helper) {
        helper.assertTrue(HeatRecipeCapability.CAP.name.equals("stellar_quantum_steam_heat"),
                "Unexpected heat recipe capability key: " + HeatRecipeCapability.CAP.name);
        var serializer = HeatRecipeCapability.CAP.serializer;
        long heat = 4321L;
        JsonElement heatJson = serializer.toJson(heat);
        helper.assertTrue(serializer.fromJson(heatJson) == heat,
                "HU capability JSON round trip lost the long value");
        var network = new FriendlyByteBuf(Unpooled.buffer());
        serializer.toNetwork(network, heat);
        helper.assertTrue(serializer.fromNetwork(network) == heat,
                "HU capability network round trip lost the long value");

        var payload = new Content(heat, ChanceLogic.getMaxChancedValue(), ChanceLogic.getMaxChancedValue(), 0);
        JsonElement contentJson = serializer.toJsonContent(payload);
        Content jsonBack = serializer.fromJsonContent(contentJson);
        helper.assertTrue(HeatRecipeCapability.CAP.of(jsonBack.getContent()) == heat,
                "HU recipe content JSON round trip lost the long value");
        var contentNetwork = new FriendlyByteBuf(Unpooled.buffer());
        serializer.toNetworkContent(contentNetwork, payload);
        Content networkBack = serializer.fromNetworkContent(contentNetwork);
        helper.assertTrue(HeatRecipeCapability.CAP.of(networkBack.getContent()) == heat,
                "HU recipe content network round trip lost the long value");

        // Both the default and the reversed flag must survive the JSON and network codecs.
        for (boolean reversed : new boolean[] { false, true }) {
            var condition = new TemperatureCondition(reversed, 566);
            helper.assertTrue(condition.getType() != null,
                    "TemperatureCondition must have a registered RecipeConditionType");
            JsonObject conditionJson = condition.serialize();
            var fromJson = RecipeCondition.deserialize(conditionJson);
            helper.assertTrue(fromJson instanceof TemperatureCondition restored &&
                            restored.getMinKelvin() == 566 && restored.isReverse() == reversed,
                    "TemperatureCondition (reverse=" + reversed + ") JSON round trip changed it: " + fromJson);
            var conditionNetwork = new FriendlyByteBuf(Unpooled.buffer());
            condition.toNetwork(conditionNetwork);
            var fromNetwork = RecipeCondition.fromNetwork(conditionNetwork);
            helper.assertTrue(fromNetwork instanceof TemperatureCondition netRestored &&
                            netRestored.getMinKelvin() == 566 && netRestored.isReverse() == reversed,
                    "TemperatureCondition (reverse=" + reversed + ") network round trip changed it: " +
                            fromNetwork);
        }
        helper.succeed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void simulatedOverheatIsInertAndSubSafetyOverTemperatureKeepsTemperature(GameTestHelper helper) {
        var hatch = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH);
        var heat = hatch.getHeatContainer();
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            var holder = blockEntity(helper, HeatTestRig.STANDALONE_A);
            heat.changeHeat(100 - heat.getHeatStored());
            heat.setTemperature(350);

            // 900 K is above 1.2x the 673 K material maximum, so a real receive would start the
            // 40-tick warning and eventually explode the holder. Simulation must never even reach
            // the overheat path.
            long simulated = heat.receiveHeat(1000, 900, true);
            helper.assertTrue(simulated == HeatTestRig.LV_HEAT_FLOW,
                    "A simulated overheat must still report the 640 HU/t quota, got " + simulated + "; " +
                            HeatTestRig.describe(hatch));
            helper.assertTrue(heat.getHeatStored() == 100 && heat.getTemperature() == 350,
                    "A simulated overheat must not change HU/T, got HU=" + heat.getHeatStored() +
                            " T=" + heat.getTemperature() + "K; " + HeatTestRig.describe(hatch));
            helper.assertFalse(heat.isOverheatWarningActive() &&
                            heat.getOverheatWarningTicksRemaining() == 0,
                    "A simulated overheat must not start the 1.9 warning countdown; " +
                            HeatTestRig.describe(hatch));
            helper.assertTrue(blockEntity(helper, HeatTestRig.STANDALONE_A) == holder && !holder.isRemoved(),
                    "A simulated overheat must not damage or remove the holder; " +
                            HeatTestRig.describe(hatch));
            helper.assertTrue(holder.getCapability(HeatCapability.HEAT, Direction.UP).isPresent(),
                    "A simulated overheat must not invalidate the heat capability; " +
                            HeatTestRig.describe(hatch));

            // The same quota must still be available: simulation must not consume it.
            long accepted = heat.receiveHeat(HeatTestRig.LV_HEAT_FLOW, 750, false);
            helper.assertTrue(accepted == HeatTestRig.LV_HEAT_FLOW,
                    "A simulated overheat must not consume the input quota: a real 640 HU receive got " +
                            accepted + "; " + HeatTestRig.describe(hatch));
            helper.assertTrue(heat.getHeatStored() == 100 + HeatTestRig.LV_HEAT_FLOW,
                    "A real over-max source must still accept its HU, stored " + heat.getHeatStored() +
                            " HU; " + HeatTestRig.describe(hatch));
            helper.assertTrue(heat.getTemperature() == 350,
                    "A real source above max but below 1.2x max must be ignored, not clamped: got " +
                            heat.getTemperature() + " K; " + HeatTestRig.describe(hatch));
            helper.assertTrue(blockEntity(helper, HeatTestRig.STANDALONE_A) == holder && !holder.isRemoved(),
                    "A sub-safety over-temperature receive must not damage the holder; " +
                            HeatTestRig.describe(hatch));
            helper.assertTrue(heat.receiveHeat(1, 750, false) == 0,
                    "The real 640 HU receive must close the per-tick input quota; " +
                            HeatTestRig.describe(hatch));
            helper.assertTrue(heat.receiveHeat(1, 750, true) == 0 &&
                            heat.getHeatStored() == 100 + HeatTestRig.LV_HEAT_FLOW,
                    "Simulation after the quota closed must stay 0 and change nothing, stored " +
                            heat.getHeatStored() + " HU; " + HeatTestRig.describe(hatch));
        }).thenSucceed();
    }

    /**
     * The probe is a global Forge listener and {@code doesExplosionDamagesTerrain} is global config,
     * so both hatch-overheat cases install them in {@code @BeforeBatch} and release them in
     * {@code @AfterBatch}. The vanilla batch runner calls the after-batch function for a failed
     * batch as well as a passed one, so a failed assertion can never leak either side effect into
     * the next batch.
     */
    private static TestExplosionProbe terrainHatchProbe;
    private static boolean terrainHatchOldDamage = true;
    private static TestExplosionProbe safeHatchProbe;
    private static boolean safeHatchOldDamage = true;

    @BeforeBatch(batch = "heat_hatch_overheat_terrain")
    public static void installTerrainHatchBatchIsolation(ServerLevel level) {
        terrainHatchOldDamage = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = true;
        terrainHatchProbe = new TestExplosionProbe(level);
        terrainHatchProbe.install();
    }

    @AfterBatch(batch = "heat_hatch_overheat_terrain")
    public static void releaseTerrainHatchBatchIsolation(ServerLevel level) {
        if (terrainHatchProbe != null) {
            terrainHatchProbe.uninstall();
            terrainHatchProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = terrainHatchOldDamage;
    }

    @BeforeBatch(batch = "heat_hatch_overheat_no_terrain")
    public static void installSafeHatchBatchIsolation(ServerLevel level) {
        safeHatchOldDamage = ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain;
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = false;
        safeHatchProbe = new TestExplosionProbe(level);
        safeHatchProbe.install();
    }

    @AfterBatch(batch = "heat_hatch_overheat_no_terrain")
    public static void releaseSafeHatchBatchIsolation(ServerLevel level) {
        if (safeHatchProbe != null) {
            safeHatchProbe.uninstall();
            safeHatchProbe = null;
        }
        ConfigHolder.INSTANCE.machines.doesExplosionDamagesTerrain = safeHatchOldDamage;
    }

    /**
     * 1.9 overheat acceptance: the LV hatch is rated 673 K, and a real 873 K receipt is exactly a
     * 200 K delta. The source starts a 40 game-tick warning and then explodes with the tier value of
     * that delta, i.e. strength 1. This case keeps terrain damage enabled and checks both the real
     * blast point and the destroyed witness block.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, batch = "heat_hatch_overheat_terrain",
            timeoutTicks = 200)
    public static void lvHatchOverheatWarnsFortyGameTicksThenExplodesAtStrengthOneWithTerrainDamage(
            GameTestHelper helper) {
        var hatch = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false,
                Direction.NORTH);
        var heat = hatch.getHeatContainer();
        var probe = terrainHatchProbe;
        helper.assertTrue(probe != null,
                "The terrain hatch batch must install the explosion probe before the test");
        BlockPos absoluteHatch = helper.absolutePos(HeatTestRig.STANDALONE_A);
        BlockPos witness = HeatTestRig.STANDALONE_A.above();
        long[] warningStart = { -1L };
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.setBlock(witness, Blocks.DIRT);
                    heat.changeHeat(100L - heat.getHeatStored());
                    heat.setTemperature(HeatTestRig.ROOM_TEMPERATURE);

                    // Simulation must be completely inert even at a fatal source temperature.
                    helper.assertTrue(heat.receiveHeat(1L, 873, true) == 1L,
                            "The simulated 873 K receipt must report the real 1 HU acceptance; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertFalse(heat.isOverheatWarningActive(),
                            "A simulated overheat must not start the warning; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(probe.total() == 0,
                            "A simulated overheat must not explode anything; " +
                                    HeatTestRig.describe(hatch));

                    // The real receipt is the source trigger.
                    helper.assertTrue(heat.receiveHeat(1L, 873, false) == 1L,
                            "The real 873 K receipt must accept 1 HU; " +
                                    HeatTestRig.describe(hatch));
                    warningStart[0] = heat.getOverheatWarningStartedGameTime();
                    helper.assertTrue(warningStart[0] > 0L,
                            "The real overheat must record its warning start time; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(heat.getOverheatWarningTicksRemaining() == 40,
                            "The source warning is exactly 40 game ticks, found " +
                                    heat.getOverheatWarningTicksRemaining() + "; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(heat.getOverheatWarningPower() == 1.0F,
                            "673 K rated + 200 K overheat must map to source strength 1, found " +
                                    heat.getOverheatWarningPower() + "; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(helper.getBlockState(HeatTestRig.STANDALONE_A)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()),
                            "The hatch must still be present when the warning starts; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(probe.total() == 0,
                            "The warning start must not explode the hatch; " +
                                    HeatTestRig.describe(hatch));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 39L,
                        "Waiting for the 39th game tick of the LV hatch warning; " +
                                HeatTestRig.describe(hatch)))
                .thenExecute(() -> {
                    helper.assertTrue(heat.getOverheatWarningTicksRemaining() == 1,
                            "After 39 game ticks exactly one countdown tick must remain, found " +
                                    heat.getOverheatWarningTicksRemaining() + "; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(helper.getBlockState(HeatTestRig.STANDALONE_A)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()),
                            "39 ticks after the warning the hatch must still be present; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(probe.total() == 0,
                            "The hatch must not explode before the 40th game tick; " +
                                    HeatTestRig.describe(hatch));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 40L,
                        "Waiting for the 40th game tick of the LV hatch warning; " +
                                HeatTestRig.describe(hatch)))
                .thenExecute(() -> {
                    helper.assertFalse(helper.getBlockState(HeatTestRig.STANDALONE_A)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()),
                            "At 40 game ticks the LV hatch block must be removed by the source " +
                                    "explosion; " + HeatTestRig.describe(hatch));
                    helper.assertFalse(helper.getBlockState(witness).is(Blocks.DIRT),
                            "With terrain damage enabled the adjacent witness must be destroyed; " +
                                    "witness state " + helper.getBlockState(witness));
                    helper.assertTrue(probe.countNear(absoluteHatch, 0.75D) == 1,
                            "Exactly one real explosion must be centered on the hatch; " +
                                    "probe recorded " + probe.total() + " explosions");
                })
                .thenSucceed();
    }

    /**
     * The same LV overheat with terrain damage disabled, plus the exact 1.9 threshold and the
     * temperature-delta tier mapping. The witness must survive while the hatch block is still
     * removed, and simulation at 900 K must stay inert.
     */
    @GameTest(template = HeatTestRig.TEMPLATE, batch = "heat_hatch_overheat_no_terrain",
            timeoutTicks = 200)
    public static void lvHatchOverheatThresholdAndTierLawRemoveOnlyTheHatchWhenTerrainIsSafe(
            GameTestHelper helper) {
        var hatch = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, false,
                Direction.NORTH);
        var heat = hatch.getHeatContainer();
        var probe = safeHatchProbe;
        helper.assertTrue(probe != null,
                "The safe-terrain hatch batch must install the explosion probe before the test");
        BlockPos absoluteHatch = helper.absolutePos(HeatTestRig.STANDALONE_B);
        BlockPos witness = HeatTestRig.STANDALONE_B.above();
        long[] warningStart = { -1L };
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.setBlock(witness, Blocks.DIRT);
                    heat.changeHeat(100L - heat.getHeatStored());
                    heat.setTemperature(HeatTestRig.ROOM_TEMPERATURE);

                    // 1.9 threshold: 673 * 1.2 = 807.6, so 807 K is below and 808 K is fatal.
                    helper.assertTrue(HeatContainer.explosionPowerFor(873, 673) == 1.0F,
                            "The 873 K / 673 K case is a 200 K overheat, i.e. two 100 K steps; " +
                                    "source getExplosionPower(2) is ULV + 1 = strength 1, found " +
                                    HeatContainer.explosionPowerFor(873, 673));
                    helper.assertTrue(HeatContainer.explosionPowerFor(1573, 673) == 2.0F,
                            "A 900 K overheat is nine 100 K steps; source getExplosionPower(9) " +
                                    "is LV + 1 = strength 2, found " +
                                    HeatContainer.explosionPowerFor(1573, 673));

                    helper.assertTrue(heat.receiveHeat(1L, 900, true) == 1L &&
                                    !heat.isOverheatWarningActive() && probe.total() == 0,
                            "A simulated 900 K receipt must stay inert, including no warning; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(heat.getHeatStored() == 100L &&
                                    heat.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "Simulation must not change HU/T; " + HeatTestRig.describe(hatch));

                    helper.assertTrue(heat.receiveHeat(1L, 807, false) == 1L &&
                                    !heat.isOverheatWarningActive(),
                            "807 K is still below the 807.6 K source safety limit and must not " +
                                    "warn; " + HeatTestRig.describe(hatch));
                    helper.assertTrue(heat.getTemperature() == HeatTestRig.ROOM_TEMPERATURE,
                            "A sub-safety over-temperature receipt must be ignored, not clamped; " +
                                    HeatTestRig.describe(hatch));

                    helper.assertTrue(heat.receiveHeat(1L, 808, false) == 1L,
                            "808 K is the first fatal integer temperature; " +
                                    HeatTestRig.describe(hatch));
                    warningStart[0] = heat.getOverheatWarningStartedGameTime();
                    helper.assertTrue(warningStart[0] > 0L &&
                                    heat.getOverheatWarningTicksRemaining() == 40 &&
                                    heat.getOverheatWarningPower() == 1.0F,
                            "808 K must start the exact 40-tick / strength-1 warning, found " +
                                    heat.getOverheatWarningTicksRemaining() + " ticks / " +
                                    heat.getOverheatWarningPower() + " power; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(helper.getBlockState(HeatTestRig.STANDALONE_B)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()) &&
                                    probe.total() == 0,
                            "The warning start itself must not explode or remove the hatch; " +
                                    HeatTestRig.describe(hatch));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 39L,
                        "Waiting for the 39th game tick of the safe-terrain hatch warning; " +
                                HeatTestRig.describe(hatch)))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getBlockState(HeatTestRig.STANDALONE_B)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()),
                            "The safe-terrain hatch must survive 39 warning ticks; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(probe.total() == 0,
                            "No explosion may happen before the 40th tick; probe recorded " +
                                    probe.total());
                })
                .thenWaitUntil(() -> helper.assertTrue(
                                helper.getLevel().getGameTime() >= warningStart[0] + 40L,
                        "Waiting for the 40th game tick of the safe-terrain hatch warning; " +
                                HeatTestRig.describe(hatch)))
                .thenExecute(() -> {
                    helper.assertFalse(helper.getBlockState(HeatTestRig.STANDALONE_B)
                                    .is(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()),
                            "At 40 ticks the hatch block must be removed even with safe terrain; " +
                                    HeatTestRig.describe(hatch));
                    helper.assertTrue(helper.getBlockState(witness).is(Blocks.DIRT),
                            "With terrain damage disabled the adjacent witness must survive; " +
                                    "witness state " + helper.getBlockState(witness));
                    helper.assertTrue(probe.countNear(absoluteHatch, 0.75D) == 1,
                            "The safe-terrain explosion must still be centered on the hatch; " +
                                    "probe recorded " + probe.total() + " explosions");
                })
                .thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void twoInputHatchesJointlySatisfyTheRemainingHeatDemand(GameTestHelper helper) {
        var first = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_A, false, Direction.NORTH);
        var second = HeatTestRig.placeHeatHatch(helper, HeatTestRig.STANDALONE_B, false, Direction.NORTH);
        var a = first.getHeatContainer();
        var b = second.getHeatContainer();
        var recipe = heatRecipe("remaining_heat_protocol", 7L);
        helper.startSequence().thenIdle(1).thenExecute(() -> {
            a.changeHeat(5 - a.getHeatStored());
            b.changeHeat(5 - b.getHeatStored());

            // GTM simulates the whole handler list first; the first container must report the 2 HU
            // it cannot serve instead of refusing the demand outright.
            var simulatedRemaining = a.handleRecipeInner(IO.IN, recipe, List.of(7L), true);
            helper.assertTrue(simulatedRemaining != null && simulatedRemaining.size() == 1 &&
                            simulatedRemaining.get(0) == 2L,
                    "The first 5-HU container must simulate 5 of 7 HU and return the 2 HU remainder, got " +
                            simulatedRemaining + "; " + HeatTestRig.describe(first));
            helper.assertTrue(b.handleRecipeInner(IO.IN, recipe, simulatedRemaining, true) == null,
                    "The second 5-HU container must simulate absorbing the remaining 2 HU; " +
                            HeatTestRig.describe(second));
            helper.assertTrue(a.getHeatStored() == 5 && b.getHeatStored() == 5,
                    "A simulated remaining-content pass must not mutate either hatch, got " +
                            a.getHeatStored() + "+" + b.getHeatStored() + " HU; " +
                            HeatTestRig.describe(first) + "; " + HeatTestRig.describe(second));

            var remaining = a.handleRecipeInner(IO.IN, recipe, List.of(7L), false);
            helper.assertTrue(remaining != null && remaining.size() == 1 && remaining.get(0) == 2L,
                    "The real first container must serve 5 HU and return exactly 2 HU, got " + remaining +
                            "; " + HeatTestRig.describe(first));
            helper.assertTrue(a.getHeatStored() == 0,
                    "The real first container must debit exactly 5 HU, stored " + a.getHeatStored() +
                            " HU; " + HeatTestRig.describe(first));
            helper.assertTrue(b.handleRecipeInner(IO.IN, recipe, remaining, false) == null,
                    "The real second container must absorb the remaining 2 HU; " +
                            HeatTestRig.describe(second));
            helper.assertTrue(a.getHeatStored() == 0 && b.getHeatStored() == 3,
                    "Two 5-HU hatches must jointly serve exactly 7 HU in one tick, stored " +
                            a.getHeatStored() + "+" + b.getHeatStored() + " HU; " +
                            HeatTestRig.describe(first) + "; " + HeatTestRig.describe(second));
            helper.assertTrue(a.getHeatStored() + b.getHeatStored() == 10 - 7,
                    "Joint recipe consumption must conserve HU exactly, stored " +
                            (a.getHeatStored() + b.getHeatStored()) + " HU instead of 3 HU");

            // The whole demand list is validated first: one negative entry must reject it without
            // any partial consumption.
            a.changeHeat(5 - a.getHeatStored());
            b.changeHeat(5 - b.getHeatStored());
            var rejected = a.handleRecipeInner(IO.IN, recipe, List.of(3L, -1L), false);
            helper.assertTrue(rejected != null && rejected.contains(-1L),
                    "A negative HU demand must be rejected whole, got " + rejected + "; " +
                            HeatTestRig.describe(first));
            helper.assertTrue(a.getHeatStored() == 5 && b.getHeatStored() == 5,
                    "A rejected negative HU demand must not partially consume any hatch, got " +
                            a.getHeatStored() + "+" + b.getHeatStored() + " HU; " +
                            HeatTestRig.describe(first) + "; " + HeatTestRig.describe(second));
        }).thenSucceed();
    }

    @GameTest(template = HeatTestRig.TEMPLATE)
    public static void realGtRecipeKeepsTheHeatCapabilityAcrossJsonAndNetwork(GameTestHelper helper) {
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "gametest_heat_recipe_round_trip");
        var builder = GTRecipeBuilder.of(id, GTRecipeTypes.FURNACE_RECIPES);
        builder.perTick = true;
        builder.input(HeatRecipeCapability.CAP, 7L)
                .addCondition(new TemperatureCondition(566))
                .duration(20);
        var recipe = builder.buildRawRecipe();

        var json = new JsonObject();
        builder.toJson(json);
        var tickInputsJson = json.getAsJsonObject("tickInputs");
        helper.assertTrue(tickInputsJson != null && tickInputsJson.has(HeatRecipeCapability.CAP.name),
                "The serialized recipe JSON must carry the heat capability under its addon key, got " + json);
        var fromJson = GTRecipeSerializer.SERIALIZER.fromJson(id, json);
        helper.assertTrue(id.equals(fromJson.getId()),
                "The JSON round trip must keep the recipe id, got " + fromJson.getId());
        assertHeatRecipeRoundTrip(helper, fromJson, "The JSON round trip");

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        GTRecipeSerializer.SERIALIZER.toNetwork(buffer, recipe);
        var fromNetwork = GTRecipeSerializer.SERIALIZER.fromNetwork(id, buffer);
        helper.assertTrue(buffer.readableBytes() == 0,
                "The network round trip must consume exactly the written recipe, " + buffer.readableBytes() +
                        " bytes were left");
        helper.assertTrue(id.equals(fromNetwork.getId()),
                "The network round trip must keep the recipe id, got " + fromNetwork.getId());
        assertHeatRecipeRoundTrip(helper, fromNetwork, "The network round trip");
        helper.succeed();
    }

    private static GTRecipe heatRecipe(String path, long heatPerTick) {
        var builder = GTRecipeBuilder.of(
                ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "gametest_" + path),
                GTRecipeTypes.FURNACE_RECIPES);
        builder.perTick = true;
        return builder.input(HeatRecipeCapability.CAP, heatPerTick).duration(20).buildRawRecipe();
    }

    private static void assertHeatRecipeRoundTrip(GameTestHelper helper, GTRecipe recipe, String route) {
        helper.assertTrue(recipe.tickInputs.containsKey(HeatRecipeCapability.CAP),
                route + " must keep the heat capability key, got " + recipe.tickInputs.keySet());
        helper.assertTrue(HeatTestRig.heatInputOf(recipe) == 7L,
                route + " must keep 7 HU per tick, got " + HeatTestRig.heatInputOf(recipe) + " HU");
        helper.assertTrue(recipe.duration == 20,
                route + " must keep the 20-tick duration, got " + recipe.duration);
        var condition = HeatTestRig.temperatureCondition(recipe);
        helper.assertTrue(condition != null && condition.getMinKelvin() == 566 && !condition.isReverse(),
                route + " must keep the non-reversed 566 K condition, got " + condition);
    }

    private static void assertLvRatings(GameTestHelper helper, dev.stellarquantum.steam.HeatHatchMachine hatch) {
        var heat = hatch.getHeatContainer();
        helper.assertTrue(heat.getHeatCapacity() == HeatTestRig.LV_HEAT_CAPACITY,
                "LV hatch capacity must be 2048 HU, got " + heat.getHeatCapacity() + "; " +
                        HeatTestRig.describe(hatch));
        helper.assertTrue(heat.getMaxTemperature() == HeatTestRig.LV_MAX_TEMPERATURE,
                "LV hatch max temperature must be 673 K, got " + heat.getMaxTemperature() + "K; " +
                        HeatTestRig.describe(hatch));
        if (hatch.isExport) {
            helper.assertTrue(heat.getMaxInputHeatFlow() == 0 && heat.getMaxOutputHeatFlow() == 640,
                    "LV export hatch must be 0 in / 640 out, got in=" + heat.getMaxInputHeatFlow() +
                            " out=" + heat.getMaxOutputHeatFlow() + "; " + HeatTestRig.describe(hatch));
        } else {
            helper.assertTrue(heat.getMaxInputHeatFlow() == 640 && heat.getMaxOutputHeatFlow() == 0,
                    "LV import hatch must be 640 in / 0 out, got in=" + heat.getMaxInputHeatFlow() +
                            " out=" + heat.getMaxOutputHeatFlow() + "; " + HeatTestRig.describe(hatch));
        }
    }

    private static BlockEntity blockEntity(GameTestHelper helper, BlockPos pos) {
        var be = helper.getLevel().getBlockEntity(helper.absolutePos(pos));
        helper.assertTrue(be != null, "Missing block entity at " + pos);
        return be;
    }
}
