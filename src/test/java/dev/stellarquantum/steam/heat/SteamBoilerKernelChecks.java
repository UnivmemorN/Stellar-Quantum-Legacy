package dev.stellarquantum.steam.heat;

import java.math.BigInteger;
import java.util.Random;

/**
 * Standalone numerical checks for {@link SteamBoilerMath}.
 *
 * <p>This is a plain {@code main} harness with no JUnit, Minecraft, Forge or GT types, so it can
 * run on any JVM through a Gradle {@code JavaExec} task and can also be compiled with plain
 * {@code javac}. The deterministic anchors come from the source formulas plus the audited runtime
 * cycle totals; the randomized groups check water conservation and heat-credit mass balance
 * without copying the helper formulas. Any mismatch throws {@link AssertionError} naming the
 * failing inputs. A successful run prints one PASS line with the actual assertion count.</p>
 *
 * <p>This class validates the pure arithmetic only: the source steam/water/heat formulas plus the
 * exact fractional heat-credit planner. The full runtime resource transaction (tank drains,
 * output venting and the native dry explosion) lives in {@code HeatSteamBoilerMachine} and is
 * covered by the root's game/dedicated tests.</p>
 */
public final class SteamBoilerKernelChecks {

    /** Fixed seed so a failing randomized case is reproducible. */
    private static final long RANDOM_SEED = 20251009L;

    /** Independent randomized water-accounting cases. */
    private static final int RANDOM_WATER_CASES = 10_000;

    /** Consecutive ticks in the cumulative mass-balance sequence. */
    private static final int CONTINUOUS_TICKS = 10_000;

    /** Inclusive upper bound for a random per-tick steam amount. */
    private static final int MAX_RANDOM_STEAM = 100_000;

    /** Independent randomized heat-credit planning cases. */
    private static final int RANDOM_HEAT_CASES = 10_000;

    /** Maximum theoretical steam of a random heat-planning case. */
    private static final int MAX_RANDOM_THEORETICAL_STEAM = 1_000_000;

    /** {@code HeatUse}/credit denominator: one HU is 200 fractional units. */
    private static final BigInteger HU_UNITS_PER_HU = BigInteger.valueOf(200L);

    private static int checks;

    private SteamBoilerKernelChecks() {}

    public static void main(String[] args) {
        checkSteamPerTickAnchors();
        checkHeatIncrementAnchors();
        checkCoolingAnchors();
        checkHeatRatioAnchors();
        checkSplitSteamAnchors();
        checkWaterAnchors();
        checkHeatPlanAnchors();
        checkFractionalHeatCycleAnchors();
        runRandomWaterProperties();
        runContinuousMassBalance();
        runRandomHeatProperties();
        runHeatCreditConservation();

        System.out.println("SteamBoilerKernelChecks PASS: " + checks + " assertions, "
                + RANDOM_WATER_CASES + " random water cases, " + CONTINUOUS_TICKS
                + " continuous ticks, " + RANDOM_HEAT_CASES
                + " random heat cases (Long.MAX_VALUE banks included), seed="
                + RANDOM_SEED);
    }

    // ------------------------------------------------------------------
    // Deterministic source anchors
    // ------------------------------------------------------------------

    private static void checkSteamPerTickAnchors() {
        assertEqualsInt("steamPerTick(27, 373)", 600, SteamBoilerMath.steamPerTick(27, 373));
        assertEqualsInt("steamPerTick(27, 573)", 780, SteamBoilerMath.steamPerTick(27, 573));
        assertEqualsInt("steamPerTick(27, 873)", 1050, SteamBoilerMath.steamPerTick(27, 873));
        assertEqualsInt("steamPerTick(27, 372) below boiling", 0,
                SteamBoilerMath.steamPerTick(27, 372));
        assertEqualsInt("steamPerTick(27, 0) below boiling", 0,
                SteamBoilerMath.steamPerTick(27, 0));
    }

    private static void checkHeatIncrementAnchors() {
        assertEqualsInt("heatIncrement(0, 873, volume 1)", 7,
                SteamBoilerMath.heatIncrement(0, 873, 1));
        assertEqualsInt("heatIncrement(0, 873, volume 128)", 5,
                SteamBoilerMath.heatIncrement(0, 873, 128));
    }

    private static void checkCoolingAnchors() {
        assertEqualsInt("heatReduction(volume 1)", 1, SteamBoilerMath.heatReduction(1));
        assertEqualsInt("heatReduction(volume 27)", 5, SteamBoilerMath.heatReduction(27));
        assertEqualsInt("heatReduction(volume 2197)", 46, SteamBoilerMath.heatReduction(2197));
    }

    private static void checkHeatRatioAnchors() {
        assertEqualsDouble("heatRatio(373)", 4.0, SteamBoilerMath.heatRatio(373));
        assertEqualsDouble("heatRatio(573)", 3.0, SteamBoilerMath.heatRatio(573));
        assertEqualsDouble("heatRatio(773)", 2.0, SteamBoilerMath.heatRatio(773));
        assertEqualsDouble("heatRatio(973)", 1.0, SteamBoilerMath.heatRatio(973));
        assertEqualsDouble("heatRatio(974) above 973", 1.0, SteamBoilerMath.heatRatio(974));
    }

    private static void checkSplitSteamAnchors() {
        SteamBoilerMath.SteamSplit at473 = SteamBoilerMath.splitSteam(100, 473);
        assertEqualsInt("splitSteam(100, 473) steam", 50, at473.steam());
        assertEqualsInt("splitSteam(100, 473) exhaust", 50, at473.exhaust());
        assertEqualsInt("splitSteam(100, 473) conserved", 100,
                at473.steam() + at473.exhaust());

        SteamBoilerMath.SteamSplit at573 = SteamBoilerMath.splitSteam(100, 573);
        assertEqualsInt("splitSteam(100, 573) steam", 100, at573.steam());
        assertEqualsInt("splitSteam(100, 573) exhaust", 0, at573.exhaust());
        assertEqualsInt("splitSteam(100, 573) conserved", 100,
                at573.steam() + at573.exhaust());
    }

    private static void checkWaterAnchors() {
        SteamBoilerMath.WaterUse one = SteamBoilerMath.planWater(159, 0);
        assertEqualsInt("planWater(159, 0) amount", 1, one.amount());
        assertEqualsInt("planWater(159, 0) credit", 1, one.newExcess());

        SteamBoilerMath.WaterUse exact = SteamBoilerMath.planWater(100, 100);
        assertEqualsInt("planWater(100, 100) amount", 0, exact.amount());
        assertEqualsInt("planWater(100, 100) credit", 0, exact.newExcess());

        SteamBoilerMath.WaterUse small = SteamBoilerMath.planWater(1, 159);
        assertEqualsInt("planWater(1, 159) amount", 0, small.amount());
        assertEqualsInt("planWater(1, 159) credit", 158, small.newExcess());

        SteamBoilerMath.WaterUse multiple = SteamBoilerMath.planWater(320, 0);
        assertEqualsInt("planWater(320, 0) amount", 2, multiple.amount());
        assertEqualsInt("planWater(320, 0) credit", 0, multiple.newExcess());
    }

    private static void checkHeatPlanAnchors() {
        assertEqualsInt("heatRatioNumerator(373)", 800, SteamBoilerMath.heatRatioNumerator(373));
        assertEqualsInt("heatRatioNumerator(573)", 600, SteamBoilerMath.heatRatioNumerator(573));
        assertEqualsInt("heatRatioNumerator(773)", 400, SteamBoilerMath.heatRatioNumerator(773));
        assertEqualsInt("heatRatioNumerator(973)", 200, SteamBoilerMath.heatRatioNumerator(973));
        assertEqualsInt("heatRatioNumerator(974)", 200, SteamBoilerMath.heatRatioNumerator(974));

        // Under-heat 5 HU at ratio 3: only one steam, three HU charged, two HU safely retained.
        SteamBoilerMath.HeatUse underHeat = SteamBoilerMath.planHeat(5, 573, 5L, 0);
        assertEqualsInt("planHeat under-heat steam", 1, underHeat.steam());
        assertEqualsLong("planHeat under-heat charge", 3L, underHeat.heatCharge());
        assertEqualsInt("planHeat under-heat credit", 0, underHeat.heatCredit());
        assertTrue("planHeat under-heat retains two HU", 5L - underHeat.heatCharge() == 2L);

        // Fractional ratio 599/200: one steam costs 3 HU and carries 1/200 HU.
        SteamBoilerMath.HeatUse fractional = SteamBoilerMath.planHeat(1, 574, 3L, 0);
        assertEqualsInt("planHeat fractional steam", 1, fractional.steam());
        assertEqualsLong("planHeat fractional charge", 3L, fractional.heatCharge());
        assertEqualsInt("planHeat fractional credit", 1, fractional.heatCredit());

        SteamBoilerMath.HeatUse repeated = SteamBoilerMath.planHeat(1, 574, 3L, 1);
        assertEqualsInt("planHeat repeated steam", 1, repeated.steam());
        assertEqualsLong("planHeat repeated charge", 3L, repeated.heatCharge());
        assertEqualsInt("planHeat repeated credit", 2, repeated.heatCredit());

        // No affordable whole steam: the bank and credit stay untouched.
        SteamBoilerMath.HeatUse noSteam = SteamBoilerMath.planHeat(1, 973, 0L, 199);
        assertEqualsInt("planHeat no-steam actual", 0, noSteam.steam());
        assertEqualsLong("planHeat no-steam charge", 0L, noSteam.heatCharge());
        assertEqualsInt("planHeat no-steam credit", 199, noSteam.heatCredit());

        SteamBoilerMath.HeatUse exact = SteamBoilerMath.planHeat(1, 973, 1L, 0);
        assertEqualsInt("planHeat exact steam", 1, exact.steam());
        assertEqualsLong("planHeat exact charge", 1L, exact.heatCharge());
        assertEqualsInt("planHeat exact credit", 0, exact.heatCredit());

        SteamBoilerMath.HeatUse nothing = SteamBoilerMath.planHeat(0, 500, 1000L, 50);
        assertEqualsInt("planHeat zero steam", 0, nothing.steam());
        assertEqualsLong("planHeat zero charge", 0L, nothing.heatCharge());
        assertEqualsInt("planHeat zero keeps credit", 50, nothing.heatCredit());

        // Extreme bank/stored values must not overflow the fractional planner.
        SteamBoilerMath.HeatUse extreme = SteamBoilerMath.planHeat(Integer.MAX_VALUE, 973,
                Long.MAX_VALUE, 0);
        assertEqualsInt("planHeat extreme steam", Integer.MAX_VALUE, extreme.steam());
        assertEqualsLong("planHeat extreme charge", Integer.MAX_VALUE, extreme.heatCharge());
        assertEqualsInt("planHeat extreme credit", 0, extreme.heatCredit());
        assertEqualsLong("planHeat extreme fractional conservation",
                (long) Integer.MAX_VALUE * 200L,
                extreme.heatCharge() * 200L + extreme.heatCredit());

        // Worst realistic ratio (574 K -> 599/200 is the fractional anchor above; 374 K ->
        // 799/200 is the largest numerator the runtime can generate at): a maximal output and a
        // maximal bank must still conserve exactly.
        SteamBoilerMath.HeatUse worstRatio = SteamBoilerMath.planHeat(Integer.MAX_VALUE, 374,
                Long.MAX_VALUE, 0);
        assertEqualsInt("planHeat worst-ratio steam", Integer.MAX_VALUE, worstRatio.steam());
        assertEqualsLong("planHeat worst-ratio charge", 8_579_197_170L,
                worstRatio.heatCharge());
        assertEqualsInt("planHeat worst-ratio credit", 47, worstRatio.heatCredit());
        assertEqualsLong("planHeat worst-ratio fractional conservation",
                (long) Integer.MAX_VALUE * 799L + worstRatio.heatCredit(),
                worstRatio.heatCharge() * 200L);
    }

    /**
     * The exact paid-cycle anchors requested for the runtime: 873 K ratio 300/200 at 123 mB/t,
     * the 184.5 HU/t alternating credit, and the 100-tick 18450 HU cycle. Also locks the
     * deliberate retention of a sub-steam unit of HU (no whole steam mB affordable).
     */
    private static void checkFractionalHeatCycleAnchors() {
        // 573 K ratio 3, bank 5 HU: one steam pays 3 HU and leaves 2 HU in the bank.
        SteamBoilerMath.HeatUse underHeat = SteamBoilerMath.planHeat(5, 573, 5L, 0);
        assertEqualsInt("planHeat 573 K / 5 HU steam", 1, underHeat.steam());
        assertEqualsLong("planHeat 573 K / 5 HU charge", 3L, underHeat.heatCharge());
        assertEqualsInt("planHeat 573 K / 5 HU credit", 0, underHeat.heatCredit());
        assertEqualsLong("planHeat 573 K / 5 HU leftover", 2L, 5L - underHeat.heatCharge());

        // 873 K ratio 1.5, 123 mB/t: the first tick pays 185 HU and carries 100/200, the second
        // pays 184 HU and returns the carry to zero.
        SteamBoilerMath.HeatUse first = SteamBoilerMath.planHeat(123, 873, 185L, 0);
        assertEqualsInt("planHeat 873 K first tick steam", 123, first.steam());
        assertEqualsLong("planHeat 873 K first tick charge", 185L, first.heatCharge());
        assertEqualsInt("planHeat 873 K first tick credit", 100, first.heatCredit());

        SteamBoilerMath.HeatUse second = SteamBoilerMath.planHeat(123, 873, 184L, 100);
        assertEqualsInt("planHeat 873 K second tick steam", 123, second.steam());
        assertEqualsLong("planHeat 873 K second tick charge", 184L, second.heatCharge());
        assertEqualsInt("planHeat 873 K second tick credit", 0, second.heatCredit());

        // A huge bank is capped, not overflowed: the same first-tick split must come out.
        SteamBoilerMath.HeatUse longMax = SteamBoilerMath.planHeat(123, 873, Long.MAX_VALUE, 0);
        assertEqualsInt("planHeat 873 K Long.MAX bank steam", 123, longMax.steam());
        assertEqualsLong("planHeat 873 K Long.MAX bank charge", 185L, longMax.heatCharge());
        assertEqualsInt("planHeat 873 K Long.MAX bank credit", 100, longMax.heatCredit());

        // One full 100-tick paid cycle at 123 mB/t costs exactly 12300 * 1.5 = 18450 HU.
        long bank = 18_450L;
        int credit = 0;
        long totalCharge = 0L;
        long totalSteam = 0L;
        for (int tick = 0; tick < SteamBoilerMath.CYCLE_TICKS; tick++) {
            SteamBoilerMath.HeatUse use = SteamBoilerMath.planHeat(123, 873, bank, credit);
            assertEqualsInt("873 K cycle tick " + tick + " steam", 123, use.steam());
            assertTrue("873 K cycle tick " + tick + " charge fits the bank",
                    use.heatCharge() <= bank);
            bank -= use.heatCharge();
            totalCharge += use.heatCharge();
            totalSteam += use.steam();
            credit = use.heatCredit();
        }
        assertEqualsLong("873 K cycle total steam is 12300", 12_300L, totalSteam);
        assertEqualsLong("873 K cycle total heat is exactly 18450", 18_450L, totalCharge);
        assertEqualsLong("873 K cycle spends the whole bank", 0L, bank);
        assertEqualsInt("873 K cycle returns the credit to zero", 0, credit);

        // No whole steam mB affordable at 574 K (599/200): nothing is charged and the 2 HU stay.
        SteamBoilerMath.HeatUse unaffordable = SteamBoilerMath.planHeat(1, 574, 2L, 0);
        assertEqualsInt("planHeat no whole steam actual", 0, unaffordable.steam());
        assertEqualsLong("planHeat no whole steam charge", 0L, unaffordable.heatCharge());
        assertEqualsInt("planHeat no whole steam credit", 0, unaffordable.heatCredit());
    }

    // ------------------------------------------------------------------
    // Deterministic randomized properties
    // ------------------------------------------------------------------

    private static void runRandomWaterProperties() {
        Random random = new Random(RANDOM_SEED);
        for (int i = 0; i < RANDOM_WATER_CASES; i++) {
            int generated = random.nextInt(MAX_RANDOM_STEAM + 1);
            int credit = random.nextInt(SteamBoilerMath.STEAM_PER_WATER);
            String label = "random planWater(" + generated + ", " + credit + ")";
            SteamBoilerMath.WaterUse use = SteamBoilerMath.planWater(generated, credit);

            assertTrue(label + " amount is non-negative", use.amount() >= 0);
            assertTrue(label + " credit stays in 0..159",
                    use.newExcess() >= 0 &&
                            use.newExcess() < SteamBoilerMath.STEAM_PER_WATER);

            long balance = (long) credit +
                    (long) use.amount() * SteamBoilerMath.STEAM_PER_WATER - generated;
            assertEqualsLong(label + " conserves water credit", use.newExcess(), balance);
        }
    }

    private static void runContinuousMassBalance() {
        Random random = new Random(RANDOM_SEED ^ 0x5EEDL);
        int carry = 0;
        long totalSteam = 0L;
        long totalWater = 0L;

        for (int tick = 0; tick < CONTINUOUS_TICKS; tick++) {
            int generated = random.nextInt(MAX_RANDOM_STEAM + 1);
            SteamBoilerMath.WaterUse use = SteamBoilerMath.planWater(generated, carry);
            carry = use.newExcess();
            totalSteam += generated;
            totalWater += use.amount();

            String label = "continuous tick " + tick + " carry";
            assertTrue(label + " stays in 0..159",
                    carry >= 0 && carry < SteamBoilerMath.STEAM_PER_WATER);
            assertEqualsLong("continuous tick " + tick + " cumulative mass balance",
                    totalSteam, totalWater * SteamBoilerMath.STEAM_PER_WATER - carry);
        }

        assertEqualsLong("continuous total water equals ceil(total steam / 160)",
                (totalSteam + SteamBoilerMath.STEAM_PER_WATER - 1L) /
                        SteamBoilerMath.STEAM_PER_WATER,
                totalWater);
    }

    // ------------------------------------------------------------------
    // Heat-credit planning
    // ------------------------------------------------------------------

    /**
     * 10,000 independent {@link SteamBoilerMath#planHeat} cases, a quarter of them with a
     * {@code Long.MAX_VALUE} (or nearly maximal) bank, checked against first principles:
     * whole-steam limits, credit bounds, exact fractional conservation, a charge that never
     * exceeds the real bank, and the maximality of the chosen amount (one more steam mB must be
     * unaffordable). The numerator is derived from the independent {@code heatRatio} double
     * formula, not copied from {@code planHeat}'s integer shortcut. {@link BigInteger} keeps the
     * bank-budget inequalities exact for the maximal-bank cases.
     */
    private static void runRandomHeatProperties() {
        Random random = new Random(RANDOM_SEED ^ 0x48454154L);
        int longMaxCases = 0;
        for (int i = 0; i < RANDOM_HEAT_CASES; i++) {
            int theoretical = random.nextInt(MAX_RANDOM_THEORETICAL_STEAM + 1);
            int internalK = 374 + random.nextInt(1201 - 374);
            long bankStored;
            switch (i & 3) {
                case 0 -> {
                    bankStored = Long.MAX_VALUE;
                    longMaxCases++;
                }
                case 1 -> {
                    bankStored = Long.MAX_VALUE - random.nextInt(1_000_000);
                    longMaxCases++;
                }
                case 2 -> bankStored = random.nextLong(1_000_001L);
                default -> bankStored = random.nextLong(1L << 40);
            }
            int credit = random.nextInt(200);
            // Independent numerator: heatRatio is the source double formula, 200 units per HU.
            long numerator = Math.round(SteamBoilerMath.heatRatio(internalK) * 200.0);
            String label = "random planHeat(" + theoretical + ", " + internalK + ", "
                    + bankStored + ", " + credit + ")";
            assertEqualsInt(label + " numerator matches heatRatio",
                    (int) numerator, SteamBoilerMath.heatRatioNumerator(internalK));
            SteamBoilerMath.HeatUse use = SteamBoilerMath.planHeat(theoretical, internalK,
                    bankStored, credit);

            assertTrue(label + " steam is in 0..theoretical",
                    use.steam() >= 0 && use.steam() <= theoretical);
            assertTrue(label + " credit stays in 0..199",
                    use.heatCredit() >= 0 && use.heatCredit() < 200);
            assertTrue(label + " charge is non-negative and within the bank",
                    use.heatCharge() >= 0L && use.heatCharge() <= bankStored);

            BigInteger budgetUnits = BigInteger.valueOf(bankStored).multiply(HU_UNITS_PER_HU)
                    .add(BigInteger.valueOf(credit));
            if (use.steam() == 0) {
                assertEqualsLong(label + " zero steam charges nothing", 0L, use.heatCharge());
                assertEqualsInt(label + " zero steam keeps credit", credit, use.heatCredit());
                if (theoretical > 0) {
                    assertTrue(label + " zero steam is truly unaffordable",
                            budgetUnits.compareTo(BigInteger.valueOf(numerator)) < 0);
                }
            } else {
                BigInteger paidUnits = BigInteger.valueOf(use.steam())
                        .multiply(BigInteger.valueOf(numerator));
                assertEqualsLong(label + " fractional HU conservation",
                        (long) credit + use.heatCharge() * 200L,
                        paidUnits.longValueExact() + use.heatCredit());
                assertTrue(label + " paid units are available",
                        budgetUnits.compareTo(paidUnits) >= 0);
                if (use.heatCharge() > 0L) {
                    assertTrue(label + " charge is the smallest whole HU covering the debt",
                            (use.heatCharge() - 1L) * 200L < paidUnits.longValueExact() - credit);
                }
                if (use.steam() < theoretical) {
                    BigInteger nextUnits = BigInteger.valueOf(use.steam() + 1L)
                            .multiply(BigInteger.valueOf(numerator));
                    assertTrue(label + " one more steam mB was unaffordable",
                            budgetUnits.compareTo(nextUnits) < 0);
                }
            }

            if (bankStored == Long.MAX_VALUE && theoretical > 0) {
                assertEqualsInt(label + " maximal bank affords the whole theoretical output",
                        theoretical, use.steam());
            }
        }
        // Guard the property itself: the randomized mix must actually exercise maximal banks.
        assertTrue("random heat cases include Long.MAX_VALUE banks", longMaxCases > 0);
    }

    /**
     * 200 consecutive one-steam ticks at the fractional ratio 599/200: the carried credit must
     * make the total charge exactly 599 HU, not 600 rounded-up HU and not 598 rounded-away HU.
     */
    private static void runHeatCreditConservation() {
        long totalCharge = 0L;
        int credit = 0;
        for (int tick = 0; tick < 200; tick++) {
            SteamBoilerMath.HeatUse use = SteamBoilerMath.planHeat(1, 574, 3L, credit);
            assertEqualsInt("heat credit tick " + tick + " steam", 1, use.steam());
            assertTrue("heat credit tick " + tick + " charge fits bank", use.heatCharge() <= 3L);
            totalCharge += use.heatCharge();
            credit = use.heatCredit();
            assertTrue("heat credit tick " + tick + " stays in range",
                    credit >= 0 && credit < 200);
        }
        assertEqualsInt("heat credit returns to zero", 0, credit);
        assertEqualsLong("heat credit total charge is exactly 599", 599L, totalCharge);
    }

    // ------------------------------------------------------------------
    // Assertion plumbing
    // ------------------------------------------------------------------

    private static void assertEqualsInt(String label, int expected, int actual) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertEqualsLong(String label, long expected, long actual) {
        checks++;
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertEqualsDouble(String label, double expected, double actual) {
        checks++;
        if (Math.abs(expected - actual) > 1.0e-12) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(String label, boolean condition) {
        checks++;
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
