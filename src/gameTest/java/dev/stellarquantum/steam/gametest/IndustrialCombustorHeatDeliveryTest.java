package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.IndustrialCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Downstream HU delivery and the survival "preheat, then connect" order.
 *
 * <p>A real bronze industrial combustor is built and burned in isolation until it reaches its
 * pinned 1073 K ceiling and stores real HU. Only then is a fresh 3x3x3 heat chemical reactor
 * placed beside its output hatch. The test never writes HU or temperature: the delivered heat must
 * arrive through the real hatch front face and appear in the reactor's real heat bank.</p>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorHeatDeliveryTest {

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 600)
    public static void preheatedProducerDeliversHuToAFreshDownstreamConsumer(GameTestHelper helper) {
        IndustrialCombustorProfile profile = IndustrialCombustorProfile.BRONZE;
        BlockPos producerController = new BlockPos(9, 4, 7);
        // The output hatch is LARGE_HEAT = controller + (3, 0, 1) and faces EAST. The reactor is
        // placed so its own west-wall HV heat input is exactly that east neighbour.
        BlockPos chemController = new BlockPos(14, 4, 7);

        var producer = IndustrialCombustorTestRig.buildLarge(helper, profile, producerController,
                List.of(IndustrialCombustorTestRig.LARGE_HEAT),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        var producerHatch = producer.heat(0);
        var chem = new PrimitiveThermalRig.ChemRig[1];
        int[] preheat = new int[2];
        long[] preheatHeat = new long[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "Waiting for the isolated bronze producer; " + producer.describe()))
                .thenExecute(() -> producer.loadItem(0, new ItemStack(Items.COAL, 4)))
                .thenWaitUntil(() -> helper.assertTrue(
                        producer.machine().currentTemperature() >= profile.maxTemperature() &&
                                producerHatch.getHeatStored() > 0,
                        "Waiting for the isolated producer to preheat to " + profile.maxTemperature() +
                                " K; " + producer.describe()))
                .thenExecute(() -> {
                    var machine = producer.machine();
                    preheat[0] = machine.currentTemperature();
                    preheat[1] = machine.lastTickHeat();
                    preheatHeat[0] = producerHatch.getHeatStored();
                    helper.assertTrue(preheat[0] == profile.maxTemperature(),
                            "The isolated " + profile + " producer must hold its pinned ceiling " +
                                    profile.maxTemperature() + " K, found " + preheat[0] + " K; " +
                                    producer.describe());
                    helper.assertTrue(preheatHeat[0] > 0,
                            "The preheat must store real HU before any consumer exists; " +
                                    producer.describe());
                    helper.assertTrue(preheat[1] == IndustrialCombustorTestRig.expectedHeatPerTick(
                                    profile, 100),
                            "The preheat must come from the real nominal burn, found " + preheat[1] +
                                    " HU/t; " + producer.describe());
                    // No consumer exists yet: the preheated HU must stay in the producer hatch.
                    helper.assertTrue(producerHatch.getHeatStored() == preheatHeat[0],
                            "Without a consumer the preheated HU must stay in the producer; " +
                                    producer.describe());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(producer.machine().currentTemperature() ==
                                    IndustrialCombustorProfile.BRONZE.maxTemperature(),
                            "The isolated producer must keep its ceiling while no consumer is attached; " +
                                    producer.describe());
                    // Only now install the fresh consumer: the 1.9 preheat-before-connect rule.
                    // The chemical reactor pattern mandates its fluid in/out hatches, so the rig
                    // must build them; omitting them leaves the structure unformed forever.
                    chem[0] = PrimitiveThermalRig.buildChem(helper, chemController, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(chem[0].machine().isFormed(),
                        "Waiting for the fresh downstream reactor to form after the preheat; " +
                                chem[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(chem[0].heat().getHeatStored() > 0,
                        "Waiting for the preheated HU to arrive in the downstream input hatch; " +
                                "producer=" + producer.describe() + " reactor=" + chem[0].describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    var reactor = chem[0].machine();
                    var hatch = chem[0].heat();
                    helper.assertTrue(producer.heat(0).getHeatStored() >= 0,
                            "The producer output hatch must not go negative; " + producer.describe());
                    helper.assertTrue(hatch.getHeatStored() > 0,
                            "The downstream input hatch must hold the delivered HU; " + chem[0].describe());
                    helper.assertTrue(hatch.getTemperature() >=
                                    IndustrialCombustorProfile.BRONZE.maxTemperature() - 2,
                            "The downstream hatch must receive the preheated " +
                                    IndustrialCombustorProfile.BRONZE.maxTemperature() + " K, found " +
                                    hatch.getTemperature() + " K; " + chem[0].describe());
                    helper.assertTrue(reactor.getHeatStored() > 0,
                            "The downstream reactor bank must aggregate the delivered HU; " +
                                    chem[0].describe());
                    helper.assertTrue(reactor.getTemperature() >=
                                    IndustrialCombustorProfile.BRONZE.maxTemperature() - 2,
                            "The downstream reactor bank must see the delivered temperature, found " +
                                    reactor.getTemperature() + " K; " + chem[0].describe());
                    helper.assertTrue(hatch.getHeatStored() <= hatch.getHeatCapacity() &&
                                    reactor.getHeatStored() <= reactor.getHeatCapacity(),
                            "Delivered HU must respect the real store capacity; " + chem[0].describe());
                })
                .thenSucceed();
    }
}
