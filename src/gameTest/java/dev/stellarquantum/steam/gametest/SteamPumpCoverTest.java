package dev.stellarquantum.steam.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.cover.PumpCover;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.CoverPlaceBehavior;
import com.gregtechceu.gtceu.common.machine.storage.BufferMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamPumpCoverTest {

    // Independent expectations: literals are deliberately duplicated so the test does not drift with production.
    private static final String RATE_TOOLTIP_KEY = "stellar_quantum_steam.ulv_electric_pump.rate";
    private static final String PUMP_TOOLTIP_KEY = "item.gtceu.electric.pump.tooltip";
    private static final int EXPECTED_RATE = 32;
    private static final ResourceLocation PUMP_ID = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
            "pump.ulv");

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void installsRegisteredUlvPumpCoverFromExistingItem(GameTestHelper helper) {
        Fixture fixture = installPump(helper);
        ItemStack pumpStack = SteamItems.ULV_ELECTRIC_PUMP.asStack();
        PumpCover pump = (PumpCover) fixture.covers().getCoverAtSide(Direction.UP);
        helper.assertTrue(pump.tier == GTValues.ULV, "Expected the ULV tier, got tier " + pump.tier);
        helper.assertTrue(pump.maxFluidTransferRate == EXPECTED_RATE && pump.getTransferRate() == EXPECTED_RATE,
                "Expected the " + EXPECTED_RATE + " mB/t default rate, got " + pump.maxFluidTransferRate + " / "
                        + pump.getTransferRate());

        ResourceLocation recipeId = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "ulv_electric_pump");
        var recipe = helper.getLevel().getRecipeManager().byKey(recipeId);
        helper.assertTrue(recipe.isPresent(), "The existing pump recipe " + recipeId + " must be kept");
        helper.assertTrue(recipe.get().getResultItem(helper.getLevel().registryAccess()).is(pumpStack.getItem()),
                "The existing pump recipe must still produce the pump item");

        assertTooltips(helper, pumpStack);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void transfersTwoFullWindowsAndATail(GameTestHelper helper) {
        measureWindows(helper, 1440, 0, 640, 1280, 1440);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void transfersOnlyTheAvailableTwentyFiveMillibuckets(GameTestHelper helper) {
        measureWindows(helper, 25, 0, 25, 25);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void stopsAtDestinationCapacityAndConservesFluid(GameTestHelper helper) {
        // The real destination buffer already holds 63,900 mB, so only 100 mB of headroom is left.
        measureWindows(helper, 1440, 63900, 64000, 64000);
    }

    private static Fixture installPump(GameTestHelper helper) {
        BlockPos sourcePos = new BlockPos(0, 1, 0);
        BlockPos targetPos = sourcePos.above();
        helper.setBlock(sourcePos, GTMachines.BUFFER[GTValues.LV].getBlock());
        helper.setBlock(targetPos, GTMachines.BUFFER[GTValues.LV].getBlock());
        var source = (BufferMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(sourcePos));
        var target = (BufferMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(targetPos));

        ItemStack pumpStack = SteamItems.ULV_ELECTRIC_PUMP.asStack();
        var definition = GTRegistries.COVERS.get(PUMP_ID);
        helper.assertTrue(definition != null && CoverPlaceBehavior.isCoverBehaviorItem(pumpStack, null,
                cover -> cover == definition), "The pump item must place the registered " + PUMP_ID);
        ICoverable covers = source.getCoverContainer();
        helper.assertTrue(covers.placeCoverOnSide(Direction.UP, pumpStack, definition, null),
                "The ULV pump must attach to a fluid buffer");
        helper.assertTrue(covers.getCoverAtSide(Direction.UP) instanceof PumpCover,
                "The pump cover must be attached after placement");
        return new Fixture(source, target, covers);
    }

    /**
     * Warms the pump up while it is empty until the real 20-tick budget window restarts, then checks every window at
     * its exact end tick. Source amounts are derived from the initial total, so each window also proves conservation.
     */
    private static void measureWindows(GameTestHelper helper, int sourceFill, int targetPrefill,
                                       int... targetAmounts) {
        Fixture fixture = installPump(helper);
        fixture.target().getTank().setFluidInTank(0, new FluidStack(Fluids.WATER, targetPrefill));
        int initialTotal = sourceFill + targetPrefill;
        long[] windowStart = new long[1];

        GameTestSequence sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(fixture.covers().getOffsetTimer() % 20 == 0,
                        "Waiting for the pump budget window to align"))
                .thenExecute(() -> {
                    helper.assertTrue(totalFluid(fixture.source()) == 0,
                            "The pump must be warmed up and fully idle before measuring");
                    fixture.source().getTank().setFluidInTank(0, new FluidStack(Fluids.WATER, sourceFill));
                    windowStart[0] = fixture.covers().getOffsetTimer();
                });

        for (int index = 0; index < targetAmounts.length; index++) {
            int windowIndex = index;
            int expectedTarget = targetAmounts[index];
            long expectedElapsed = 20L * (windowIndex + 1);
            sequence = sequence
                    .thenWaitUntil(() -> helper.assertTrue(
                            fixture.covers().getOffsetTimer() - windowStart[0] == expectedElapsed,
                            "Waiting for window " + (windowIndex + 1) + " to end"))
                    .thenExecute(() -> {
                        helper.assertTrue(fixture.covers().getOffsetTimer() - windowStart[0] == expectedElapsed,
                                "Window " + (windowIndex + 1) + " must be measured at its exact end tick");
                        helper.assertTrue(totalFluid(fixture.target()) == expectedTarget,
                                "Window " + (windowIndex + 1) + " destination expected " + expectedTarget + " mB, got "
                                        + totalFluid(fixture.target()));
                        helper.assertTrue(totalFluid(fixture.source()) == initialTotal - expectedTarget,
                                "Window " + (windowIndex + 1) + " source expected " + (initialTotal - expectedTarget)
                                        + " mB, got " + totalFluid(fixture.source()));
                    });
        }
        sequence.thenSucceed();
    }

    private static int totalFluid(BufferMachine machine) {
        int total = 0;
        for (int tank = 0; tank < machine.getTank().getTanks(); tank++) {
            total += machine.getTank().getFluidInTank(tank).getAmount();
        }
        return total;
    }

    private static void assertTooltips(GameTestHelper helper, ItemStack pumpStack) {
        String rateLine = Component.translatable(RATE_TOOLTIP_KEY, EXPECTED_RATE).getString();
        String purposeLine = Component.translatable(PUMP_TOOLTIP_KEY).getString();
        helper.assertTrue(rateLine.contains(EXPECTED_RATE + " mB/t"),
                "The localized rate tooltip must render " + EXPECTED_RATE + " mB/t, got '" + rateLine + "'");
        helper.assertFalse(purposeLine.equals(PUMP_TOOLTIP_KEY),
                "The pump cover purpose tooltip must be translated");
        for (TooltipFlag flag : new TooltipFlag[] { TooltipFlag.NORMAL, TooltipFlag.ADVANCED }) {
            List<String> lines = pumpStack.getTooltipLines(null, flag).stream()
                    .map(Component::getString).toList();
            helper.assertTrue(lines.stream().filter(rateLine::equals).count() == 1,
                    flag + " tooltip must contain exactly one rate line '" + rateLine + "', got " + lines);
            helper.assertTrue(lines.stream().filter(purposeLine::equals).count() == 1,
                    flag + " tooltip must contain exactly one purpose line '" + purposeLine + "', got " + lines);
        }
        assertRateTemplate(helper, "en_us", "Average");
        assertRateTemplate(helper, "zh_cn", "平均");
    }

    private static void assertRateTemplate(GameTestHelper helper, String locale, String marker) {
        String path = "/assets/stellar_quantum_steam/lang/" + locale + ".json";
        try (InputStream stream = SteamPumpCoverTest.class.getResourceAsStream(path)) {
            helper.assertTrue(stream != null, "Missing packaged language file " + path);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                JsonObject lang = JsonParser.parseReader(reader).getAsJsonObject();
                helper.assertTrue(lang.has(RATE_TOOLTIP_KEY), locale + " is missing " + RATE_TOOLTIP_KEY);
                String template = lang.get(RATE_TOOLTIP_KEY).getAsString();
                helper.assertTrue(template.contains(marker),
                        locale + " rate tooltip must mention " + marker + ", got '" + template + "'");
                helper.assertTrue(template.contains("%s"),
                        locale + " rate tooltip must take a parameter, got '" + template + "'");
                helper.assertFalse(template.contains(String.valueOf(EXPECTED_RATE)),
                        locale + " rate tooltip must not hardcode the rate, got '" + template + "'");
                String rendered = String.format(Locale.ROOT, template, EXPECTED_RATE);
                helper.assertTrue(rendered.contains(EXPECTED_RATE + " mB/t"),
                        locale + " rate tooltip must render " + EXPECTED_RATE + " mB/t, got '" + rendered + "'");
            }
        } catch (IOException exception) {
            helper.fail("Could not read " + path + ": " + exception.getMessage());
        }
    }

    private record Fixture(BufferMachine source, BufferMachine target, ICoverable covers) {}
}
