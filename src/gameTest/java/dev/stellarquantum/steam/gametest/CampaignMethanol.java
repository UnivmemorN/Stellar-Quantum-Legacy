package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatDistillationTowerMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.SolarCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.WoodChemistryMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Steam-era methanol stage of the isolated circuit campaign.
 *
 * <p>The stage runs after {@code CampaignDryDistillation} has left its real heat distillation
 * tower formed and after {@code CampaignHeat.appendLv} has left the real LV heat chemical reactor
 * at (14,3,30) formed. It never injects an item, fluid, EU or HU value: every product below is
 * drained from a real machine, and every machine, port, fuel and fluid is paid from the finite
 * {@link CampaignStock}.</p>
 *
 * <p>The shortest real survival route found for the pre-MV gate is:</p>
 * <ol>
 *     <li>one crafted LV brewery turns 140 farmed saplings and 14,000 mB water into 14,000 mB
 *     GTM biomass at the native {@code gtceu:brewery/biomass_from_sapling} recipe;</li>
 *     <li>seven 2,000 mB biomass batches in the earned heat distillation tower run
 *     {@code stellar_quantum_steam:heat_distillation/biomass_dry_distillation} (15 HU/t, 573 K,
 *     400 ticks), yielding 5,600 mB raw wood vinegar, 5,600 mB raw wood gas, 2,800 mB wood tar and
 *     56 charcoal;</li>
 *     <li>5 calcite dust are calcined by the real LV chemical reactor's
 *     {@code gtceu:chemical_reactor/quicklime_from_calcite} (30 EU/t, 200 ticks) into exactly two
 *     quicklime dust; the real LV mixer then runs {@code stellar_quantum_steam:mixer/calcimine}
 *     (7 EU/t, 100 ticks) on those two quicklime and 1,000 mB water, producing 1,000 mB calcimine;</li>
 *     <li>five 1,000 mB raw wood vinegar batches in the LV heat chemical reactor run
 *     {@code stellar_quantum_steam:heat_chemical/raw_wood_vinegar_purification} (10 HU/t, 573 K,
 *     400 ticks) with 100 mB calcimine each, producing 4,250 mB regular wood vinegar and 1,250 mB
 *     calcium acetate slurry;</li>
 *     <li>four 1,000 mB wood vinegar batches in the same tower run
 *     {@code stellar_quantum_steam:heat_distillation/wood_vinegar_fractionation} (25 HU/t, 598 K,
 *     800 ticks), producing 1,200 mB real GTM methanol plus 400 mB wood tar, 1,400 mB acetic acid and
 *     1,000 mB water.</li>
 * </ol>
 *
 * <p>The 1,200 mB methanol is banked; 1,000 mB is the campaign requirement and the remaining 200 mB
 * is deliberately left in the shared bank. Every machine is crafted through the loaded workbench
 * recipes, every item/fluid is withdrawn with {@link CampaignStock#take(String, int)} /
 * {@link CampaignStock#takeFluid(String, int)}, and every product is deposited with
 * {@link CampaignStock#put(ItemStack)} / {@link CampaignStock#putFluid(FluidStack)}. The only
 * bounded natural fixture this stage needs beyond the existing campaign bank is 140 saplings
 * (170 if the coal stage cannot bank 4,000 mB creosote) and 5 calcite dust; water, coal and steam
 * come from the existing finite campaign allocation.</p>
 *
 * <p>The tower keeps its two paid ordinary lead lava sources, real copper heat pipes and
 * bottom-centre LV hatch. Each source produces 8 HU/t at its 673 K ceiling and spends fuel from
 * the finite lava bank. Two ordinary lead solar sources preheat in open sky before connection to
 * separate paid LV hatches in the tower sides. Each solar source can add 4 HU/t. Before each
 * 800-tick fractionation the fixture waits until the measured stores and continuing lava heat
 * can supply the full 20,000 HU, allowing for pipe losses and a period without sunlight. The
 * reactor retains its own pair of ordinary lead lava sources.</p>
 */
final class CampaignMethanol {

    private static final int LV = GTValues.LV;
    private static final int ULV = GTValues.ULV;

    private static final String STEAM_ID = "gtceu:steam";
    private static final String WATER_ID = "minecraft:water";
    private static final String LAVA_ID = "minecraft:lava";
    private static final String CHARCOAL_ID = "minecraft:charcoal";
    private static final String CREOSOTE_ID = "gtceu:creosote";
    private static final String BIOMASS_ID = "gtceu:biomass";
    private static final String METHANOL_ID = "gtceu:methanol";

    private static final String BREWERY_ID = "gtceu:lv_brewery";
    private static final String MIXER_ID = "gtceu:lv_mixer";
    private static final String CHEMICAL_REACTOR_ID = "gtceu:lv_chemical_reactor";
    private static final String LV_TURBINE_ID = "gtceu:lv_steam_turbine";

    private static final String BREWERY_RECIPE = "brewery/biomass_from_sapling";
    private static final String DRY_DISTILLATION_RECIPE =
            "heat_distillation/biomass_dry_distillation";
    private static final String FRACTIONATION_RECIPE =
            "heat_distillation/wood_vinegar_fractionation";
    private static final String PURIFICATION_RECIPE =
            "heat_chemical/raw_wood_vinegar_purification";
    private static final String QUICKLIME_RECIPE = "chemical_reactor/quicklime_from_calcite";
    private static final String CALCIMINE_RECIPE = "mixer/calcimine";

    /**
     * The six recipe ids in the form the applied snapshot carries them, so the finish assertion
     * checks the full namespace and path instead of only the path suffix.
     */
    private static final ResourceLocation BREWERY_RECIPE_ID = GTCEu.id(BREWERY_RECIPE);
    private static final ResourceLocation QUICKLIME_RECIPE_ID = GTCEu.id(QUICKLIME_RECIPE);
    private static final ResourceLocation DRY_RECIPE_ID = customId(DRY_DISTILLATION_RECIPE);
    private static final ResourceLocation PURIFICATION_RECIPE_ID = customId(PURIFICATION_RECIPE);
    private static final ResourceLocation FRACTIONATION_RECIPE_ID = customId(FRACTIONATION_RECIPE);
    private static final ResourceLocation CALCIMINE_RECIPE_ID = customId(CALCIMINE_RECIPE);

    /**
     * The two constants of the production native-heat temperature bonus: every 200 K above the
     * loaded required temperature shortens the batch by another 10% (see {@code ThermalOverclock}).
     */
    private static final int TEMPERATURE_BONUS_STEP = 200;
    private static final double TEMPERATURE_DURATION_FACTOR = 0.9D;

    /**
     * The physical tower footprint origin left by CampaignDryDistillation: the 3x3 structure cells
     * are addressed from it. The placed controller itself sits one cell in on both feet at
     * {@link #TOWER_CONTROLLER}.
     */
    private static final BlockPos TOWER = new BlockPos(28, 3, 25);
    /** The actual formed controller inside the {@link #TOWER} footprint: TOWER.offset(1, 1, 0). */
    private static final BlockPos TOWER_CONTROLLER = TOWER.offset(1, 1, 0);
    /**
     * The four ordinary ULV one-tank fraction outputs {@code CampaignDryDistillation} already paid
     * for: three body layers plus the closed roof, one hatch per vertical layer starting at
     * {@code TOWER.offset(0, 2, 1)} (its {@code towerCell(0, 2 + layer, 1)}). This stage asserts
     * them; it never crafts or installs a tower fraction hatch itself.
     */
    private static final int TOWER_FLUID_OUTPUTS = 3 + 1;
    /** The ordinary ULV item output bus CampaignDryDistillation placed at its towerCell(2, 1, 0). */
    private static final BlockPos TOWER_ITEM_OUTPUT = TOWER.offset(2, 1, 0);
    /** The first (bottom body layer) fraction-output cell; the roof hatch is three cells above. */
    private static final BlockPos TOWER_FLUID_OUTPUT_BASE = TOWER.offset(0, 2, 1);
    /**
     * The two free exterior side cells of the controller layer that can take an extra LV heat
     * input. The controller, the item in/out buses and the fluid input already occupy the other
     * controller-layer casing cells; every one of these cells sits above the mandatory firebox
     * floor, so a source can never be placed underneath it.
     */
    private static final BlockPos TOWER_EAST_HATCH = TOWER.offset(2, 1, 1);
    private static final BlockPos TOWER_SOUTH_HATCH = TOWER.offset(1, 1, 2);
    /**
     * The clear outside cells whose rear faces point at the two hatches. Both have direct sky
     * above, which the ordinary lead solar sources need, and both are outside the tower footprint.
     */
    private static final BlockPos TOWER_EAST_SOURCE = TOWER.offset(3, 1, 1);
    private static final BlockPos TOWER_SOUTH_SOURCE = TOWER.offset(1, 1, 3);
    /** The controller left by CampaignHeat.appendLv. */
    private static final BlockPos REACTOR = new BlockPos(14, 3, 30);
    /** Disjoint EU corner: x=3..5, z=39..40, well clear of the heat and ore zones. */
    private static final BlockPos EU_TURBINE = new BlockPos(4, 3, 40);
    private static final BlockPos EU_BREWERY = new BlockPos(4, 3, 39);
    private static final BlockPos EU_MIXER = new BlockPos(3, 3, 40);
    private static final BlockPos EU_CHEM = new BlockPos(5, 3, 40);

    private static final int DRY_BATCHES = 7;
    private static final int PURIFICATION_BATCHES = 5;
    private static final int FRACTIONATION_BATCHES = 4;
    private static final int BIOMASS_PER_DRY_BATCH = 2_000;
    private static final int RAW_VINEGAR_PER_PURIFICATION = 1_000;
    private static final int CALCIMINE_PER_PURIFICATION = 100;
    private static final int WOOD_VINEGAR_PER_FRACTIONATION = 1_000;
    private static final int REQUIRED_METHANOL = 1_000;
    private static final int MIN_CALCITE = 5;
    private static final int MIN_QUICKLIME = 2;
    private static final int MIN_CALCIMINE = 1_000;

    /**
     * One ordinary lead lava source burns 100 mB per ignition and spreads that ignition over 1,200
     * ticks, so a 2,000 mB refill covers the whole dry/fractionation epoch with paid lava only.
     */
    private static final int LAVA_TOPUP_MB = 2_000;
    /** Lava one ordinary lead ignition burns; one ignition covers 1,200 real ticks of heat. */
    private static final int LAVA_IGNITION_MB = 100;
    /** The native fractionation batch: 25 HU/t for 800 ticks, i.e. 20,000 HU. */
    private static final long FRACTIONATION_HEAT_PER_TICK = 25L;
    private static final long FRACTIONATION_TICKS = 800L;
    private static final long FRACTIONATION_HEAT = FRACTIONATION_HEAT_PER_TICK * FRACTIONATION_TICKS;
    /** Ordinary lead lava generates on the ten-tick offset, so its store covers 80 pulses per batch. */
    private static final long PRIMARY_PULSES_PER_BATCH = FRACTIONATION_TICKS / 10L;
    /** Two extra generation pulses absorb the phase between the batch start and the first pulse. */
    private static final long CHARGE_PULSE_MARGIN = 2L;
    /** A paid ordinary lead source has naturally warmed when it is measurably generating. */
    private static final int SOURCE_HOT_TEMPERATURE = 640;

    private static final int BREW_DEADLINE = 160_000;
    private static final int FRACTIONATION_DEADLINE = 16_000;
    private static final int DRY_DEADLINE = 12_000;
    private static final int PURIFICATION_DEADLINE = 10_000;
    private static final int EU_DEADLINE = 8_000;
    private static final int HEAT_DEADLINE = 24_000;
    /** Bounded natural-daylight wait for the two paid solar sources to warm before connection. */
    private static final int SOLAR_HEAT_DEADLINE = 60_000;
    private static final int SOLAR_FORM_DEADLINE = 16_000;
    /** Bounded charge wait before each 800-tick batch; natural day/night and weather are allowed. */
    private static final int CHARGE_DEADLINE = 48_000;

    private CampaignMethanol() {}

    public static void append(GameTestSequence q, CampaignStock s) {
        // The stage owns a dedicated child sequence created up front, while the test is still being
        // built and no server tick is running. The parent only builds the real Stage once it reaches
        // this point and schedules every stage step on that existing child; the parent itself never
        // touches a Stage instance. The child starts empty and only starts running after the parent
        // reaches it, and its final step banks the stage and releases the parent's wait.
        GameTestSequence child = s.h.startSequence();
        boolean[] complete = new boolean[1];
        q.thenExecute(() -> {
            Stage stage = Stage.build(s);
            Steps c = new Steps(child, s.h);
            c.waitFor("the dry-distillation tower and LV reactor to be formed", 12_000,
                    stage::assertPriorFormed);
            c.exec(stage::addPorts);
            c.waitFor("the tower and reactor ports to reform", 16_000, stage::assertPortsFormed);
            c.exec(stage::buildEuRig);
            c.waitFor("the paid LV brewery, mixer, reactor and turbine", 4_000,
                    stage::assertEuRig);
            stage.brew(c);
            stage.quicklime(c);
            stage.calcimine(c);
            stage.towerHeat(c);
            stage.dryDistillation(c);
            stage.reactorHeat(c);
            stage.purification(c);
            stage.towerSolar(c);
            stage.fractionation(c);
            c.exec(() -> {
                stage.finish();
                complete[0] = true;
            });
        });
        q.thenWaitUntil(() -> s.h.assertTrue(complete[0], "Waiting for earned methanol"));
    }

    // ---------------------------------------------------------------------------------------------
    // Sequence helper: every wait is bounded and a permanent fault fails immediately.
    // ---------------------------------------------------------------------------------------------

    private static final class Steps {
        private final GameTestSequence q;
        private final GameTestHelper h;

        private Steps(GameTestSequence q, GameTestHelper h) {
            this.q = q;
            this.h = h;
        }

        private void exec(Runnable action) {
            // One idle tick preserves the first failure and lets a placed machine attach its ports.
            q.thenExecute(action).thenIdle(1);
        }

        private void waitFor(String label, int deadlineTicks, Runnable check) {
            long[] start = new long[1];
            String[] timeout = new String[1];
            q.thenExecute(() -> start[0] = h.getTick());
            q.thenWaitUntil(() -> {
                try {
                    check.run();
                } catch (GameTestAssertException pending) {
                    if (h.getTick() - start[0] < deadlineTicks) throw pending;
                    timeout[0] = pending.getMessage();
                }
            });
            exec(() -> {
                if (timeout[0] != null) {
                    throw new GameTestAssertException(label + " timed out after " + deadlineTicks
                            + " ticks: " + timeout[0]);
                }
            });
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Stage state and build
    // ---------------------------------------------------------------------------------------------

    private static final class Stage {
        private final CampaignStock s;
        private final GameTestHelper h;
        private final HeatDistillationTowerMachine tower;
        private final HeatChemicalReactorMachine reactor;

        private final String biomassId;
        private final String rawWoodVinegarId;
        private final String rawWoodGasId;
        private final String woodTarId;
        private final String woodVinegarId;
        private final String aceticAcidId;
        private final String calciumAcetateSlurryId;
        private final String calcimineId;
        private final String methanolId;
        private final String calciteId;
        private final String quicklimeId;
        private final String carbonDioxideId;
        private final String creosoteId;
        private final String saplingTag;

        private final List<SaplingStock> saplings = new ArrayList<>();
        private final int saplingsNeeded;
        private final int brewTarget;
        private final int waterTarget;

        private final int steamBefore;
        private final int waterBefore;
        private final int calciteBefore;
        private final int quicklimeBefore;
        private final int calcimineBefore;
        private final int rawVinegarBefore;
        private final int woodVinegarBefore;
        private final int methanolBefore;
        private final int charcoalBefore;
        private final int creosoteBefore;
        private final int lvCircuitsBefore;

        private SimpleGeneratorMachine turbine;
        private SimpleTieredMachine brewery;
        private SimpleTieredMachine mixer;
        private SimpleTieredMachine chemicalReactor;

        private FluidHatchPartMachine towerFluidIn;
        private final List<FluidHatchPartMachine> towerFluidOuts = new ArrayList<>();
        private ItemBusPartMachine towerItemOut;
        private final List<HeatHatchMachine> towerHeatHatches = new ArrayList<>();
        private HeatHatchMachine towerHeatHatch;

        private final List<FluidHatchPartMachine> reactorFluidIns = new ArrayList<>();
        private final List<FluidHatchPartMachine> reactorFluidOuts = new ArrayList<>();
        private final List<HeatHatchMachine> reactorHeatHatches = new ArrayList<>();
        private HeatHatchMachine reactorHeatHatch;

        private BlockPos towerSourcePos;
        private BlockPos reactorSourcePos;
        private LavaCombustorMachine towerSource;
        private LavaCombustorMachine reactorSource;
        /** The two independently paid ordinary lead solar sources and the hats they feed. */
        private final List<SolarCombustorMachine> towerSolarSources = new ArrayList<>();
        private final List<HeatHatchMachine> towerSideHatches = new ArrayList<>();

        private int saplingsTaken;
        private int waterTaken;
        private int biomassMade;
        private int steamTaken;
        private int calciteTaken;
        private int quicklimeTaken;
        private int calcimineTaken;
        private int rawVinegarTaken;
        private int woodVinegarTaken;
        private int methanolFractionated;

        private int dryRawGasBase;
        private int dryRawVinegarBase;
        private int dryWoodTarBase;
        private int dryCharcoalBase;

        private int fracWoodTarBase;
        private int fracAceticBase;
        private int fracMethanolBase;
        private int fracWaterBase;

        private int purWoodVinegarBase;
        private int purSlurryBase;

        /**
         * The recipe the current batch actually applied, snapshotted while its logic was still
         * working. GTM clears {@code lastRecipe} the moment the logic goes idle, so a finish
         * assertion that reads it at the idle instant rejects physically earned outputs. The field
         * is cleared before every batch and refilled by the first working observation.
         */
        private Applied applied;

        /**
         * One applied recipe as it was observed while the machine ran it: identity, capability,
         * ticks, parallels and the machine temperature when the batch was set up. The EU-only
         * machines record {@code -1} because nothing sizes them by temperature.
         */
        private record Applied(ResourceLocation id, int ticks, long euPerTick, long heatPerTick,
                int parallels, int temperature) {}

        private Stage(CampaignStock s, HeatDistillationTowerMachine tower,
                HeatChemicalReactorMachine reactor, String biomassId, String rawWoodVinegarId,
                String rawWoodGasId, String woodTarId, String woodVinegarId,
                String aceticAcidId, String calciumAcetateSlurryId, String calcimineId,
                String methanolId, String calciteId, String quicklimeId, String carbonDioxideId,
                String creosoteId, String saplingTag, int saplingsNeeded, int brewTarget,
                int waterTarget) {
            this.s = s;
            this.h = s.h;
            this.tower = tower;
            this.reactor = reactor;
            this.biomassId = biomassId;
            this.rawWoodVinegarId = rawWoodVinegarId;
            this.rawWoodGasId = rawWoodGasId;
            this.woodTarId = woodTarId;
            this.woodVinegarId = woodVinegarId;
            this.aceticAcidId = aceticAcidId;
            this.calciumAcetateSlurryId = calciumAcetateSlurryId;
            this.calcimineId = calcimineId;
            this.methanolId = methanolId;
            this.calciteId = calciteId;
            this.quicklimeId = quicklimeId;
            this.carbonDioxideId = carbonDioxideId;
            this.creosoteId = creosoteId;
            this.saplingTag = saplingTag;
            this.saplingsNeeded = saplingsNeeded;
            this.brewTarget = brewTarget;
            this.waterTarget = waterTarget;
            this.steamBefore = s.fluidCount(STEAM_ID);
            this.waterBefore = s.fluidCount(WATER_ID);
            this.calciteBefore = s.count(calciteId);
            this.quicklimeBefore = s.count(quicklimeId);
            this.calcimineBefore = s.fluidCount(calcimineId);
            this.rawVinegarBefore = s.fluidCount(rawWoodVinegarId);
            this.woodVinegarBefore = s.fluidCount(woodVinegarId);
            this.methanolBefore = s.fluidCount(methanolId);
            this.charcoalBefore = s.count(CHARCOAL_ID);
            this.creosoteBefore = s.fluidCount(creosoteId);
            this.lvCircuitsBefore = s.count(itemId(GTItems.ELECTRONIC_CIRCUIT_LV.get()));
        }

        private static Stage build(CampaignStock s) {
            GameTestHelper h = s.h;
            String biomassId = fluidId(GTMaterials.Biomass.getFluid(1).getFluid());
            String rawWoodVinegarId = fluidId(WoodChemistryMaterials.RAW_WOOD_VINEGAR.getFluid(1).getFluid());
            String rawWoodGasId = fluidId(WoodChemistryMaterials.RAW_WOOD_GAS.getFluid(1).getFluid());
            String woodTarId = fluidId(GTMaterials.WoodTar.getFluid(1).getFluid());
            String woodVinegarId = fluidId(GTMaterials.WoodVinegar.getFluid(1).getFluid());
            String aceticAcidId = fluidId(GTMaterials.AceticAcid.getFluid(1).getFluid());
            String slurryId = fluidId(WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY.getFluid(1).getFluid());
            String calcimineId = fluidId(CoalChemistryMaterials.CALCIMINE.getFluid(1).getFluid());
            String methanolId = fluidId(GTMaterials.Methanol.getFluid(1).getFluid());
            String carbonDioxideId = fluidId(GTMaterials.CarbonDioxide.getFluid(1).getFluid());
            String creosoteId = fluidId(GTMaterials.Creosote.getFluid(1).getFluid());
            String calciteId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Calcite));
            String quicklimeId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime));

            h.assertTrue(recipeLoaded(h, GTCEu.id(BREWERY_RECIPE)),
                    "The loaded recipe manager must contain gtceu:" + BREWERY_RECIPE);
            h.assertTrue(recipeLoaded(h, customId(DRY_DISTILLATION_RECIPE)),
                    "The loaded recipe manager must contain stellar_quantum_steam:"
                            + DRY_DISTILLATION_RECIPE);
            h.assertTrue(recipeLoaded(h, customId(FRACTIONATION_RECIPE)),
                    "The loaded recipe manager must contain stellar_quantum_steam:"
                            + FRACTIONATION_RECIPE);
            h.assertTrue(recipeLoaded(h, customId(PURIFICATION_RECIPE)),
                    "The loaded recipe manager must contain stellar_quantum_steam:"
                            + PURIFICATION_RECIPE);
            h.assertTrue(recipeLoaded(h, GTCEu.id(QUICKLIME_RECIPE)),
                    "The loaded recipe manager must contain gtceu:" + QUICKLIME_RECIPE);
            h.assertTrue(recipeLoaded(h, customId(CALCIMINE_RECIPE)),
                    "The loaded recipe manager must contain stellar_quantum_steam:"
                            + CALCIMINE_RECIPE);

            h.assertTrue(s.count(calciteId) >= MIN_CALCITE,
                    "CampaignMethanol needs the bounded mined-calcite fixture of " + MIN_CALCITE
                            + " x " + calciteId + ", found " + s.count(calciteId));
            h.assertTrue(s.fluidCount(STEAM_ID) > 0,
                    "The campaign steam ledger must not be empty before the methanol stage");

            int creosote = s.fluidCount(creosoteId);
            boolean towerCreosote = creosote >= 4_000;
            int brewTarget = towerCreosote ? 14_000 : 17_000;

            List<SaplingStock> stocks = saplingStocks(s);
            int saplingTotal = 0;
            for (SaplingStock stock : stocks) saplingTotal += stock.remaining;
            int saplingsNeeded = brewTarget / 100;
            h.assertTrue(saplingTotal >= saplingsNeeded,
                    "CampaignMethanol needs the bounded farmed-sapling fixture of " + saplingsNeeded
                            + " saplings for " + brewTarget + " mB biomass, found " + saplingTotal
                            + " across " + stocks.size() + " sapling types");
            h.assertTrue(s.fluidCount(WATER_ID) >= brewTarget + 1_000,
                    "CampaignMethanol needs " + (brewTarget + 1_000) + " mB of finite water, found "
                            + s.fluidCount(WATER_ID));

            HeatDistillationTowerMachine tower = CoalTestRig.machine(h, TOWER_CONTROLLER,
                    HeatDistillationTowerMachine.class, "CampaignDryDistillation tower");
            HeatChemicalReactorMachine reactor = CoalTestRig.machine(h, REACTOR,
                    HeatChemicalReactorMachine.class, "CampaignHeat LV reactor");

            Stage stage = new Stage(s, tower, reactor, biomassId, rawWoodVinegarId, rawWoodGasId,
                    woodTarId, woodVinegarId, aceticAcidId, slurryId, calcimineId, methanolId,
                    calciteId, quicklimeId, carbonDioxideId, creosoteId, "minecraft:oak_sapling",
                    saplingsNeeded, brewTarget, brewTarget + 1_000);
            stage.saplings.addAll(stocks);
            GTCEu.LOGGER.info("CampaignMethanol starts: tower={} reactor={}, biomass={} mB, "
                            + "saplings={}, calcite={}",
                    TOWER_CONTROLLER, REACTOR, brewTarget, saplingsNeeded, stage.calciteBefore);
            return stage;
        }

        private void assertPriorFormed() {
            h.assertTrue(tower.isFormed(),
                    "CampaignDryDistillation must leave the real heat distillation tower formed at "
                            + TOWER_CONTROLLER);
            h.assertTrue(reactor.isFormed(),
                    "CampaignHeat.appendLv must leave the real heat chemical reactor formed at "
                            + REACTOR);
        }

        // -----------------------------------------------------------------------------------------
        // Ports and paid EU corner
        // -----------------------------------------------------------------------------------------

        private void addPorts() {
            assertTowerPorts();
            addReactorPorts();
        }

        /**
         * Asserts the tower port layout {@code CampaignDryDistillation} already paid for: the four
         * ordinary ULV one-tank fraction outputs on the three body layers and the closed roof, plus
         * the ordinary ULV item output bus. This stage never repairs or adds a tower port. The
         * former fallback crafted a LV export hatch, which is not a workbench-attainable craft from
         * scratch, and the real tower already carries all four outputs, so a missing or wrong port
         * must fail here instead of being silently replaced.
         */
        private void assertTowerPorts() {
            int fluidOuts = 0;
            int itemOuts = 0;
            for (IMultiPart part : tower.getParts()) {
                Block block = part.self().getDefinition().getBlock();
                if (part instanceof FluidHatchPartMachine
                        && PartAbility.EXPORT_FLUIDS.isApplicable(block)) {
                    fluidOuts++;
                }
                if (part instanceof ItemBusPartMachine
                        && PartAbility.EXPORT_ITEMS.isApplicable(block)) {
                    itemOuts++;
                }
            }
            require(fluidOuts == TOWER_FLUID_OUTPUTS,
                    "CampaignDryDistillation must leave exactly " + TOWER_FLUID_OUTPUTS
                            + " ordinary ULV tower fraction outputs, found " + fluidOuts
                            + "; CampaignMethanol never adds a missing tower hatch");
            require(itemOuts == 1,
                    "CampaignDryDistillation must leave exactly one tower item output bus, found "
                            + itemOuts);
            for (int layer = 0; layer < TOWER_FLUID_OUTPUTS; layer++) {
                BlockPos pos = TOWER_FLUID_OUTPUT_BASE.above(layer);
                FluidHatchPartMachine hatch = CoalTestRig.fluidHatch(h, pos);
                Block block = hatch.getDefinition().getBlock();
                require(PartAbility.EXPORT_FLUIDS.isApplicable(block),
                        "The tower port at " + pos + " (body/roof layer " + layer
                                + ") must be a real fluid output");
                require(hatch.getTier() == ULV,
                        "The tower fraction output at " + pos + " must be the paid ordinary ULV "
                                + "hatch, found tier " + hatch.getTier());
                require(block == GTMachines.FLUID_EXPORT_HATCH[ULV].getBlock()
                                && hatch.getDefinition() == GTMachines.FLUID_EXPORT_HATCH[ULV],
                        "The tower fraction output at " + pos + " must be the ordinary "
                                + "FLUID_EXPORT_HATCH[ULV], found "
                                + hatch.getDefinition().getId());
            }
            ItemBusPartMachine itemOut = CoalTestRig.itemBus(h, TOWER_ITEM_OUTPUT);
            require(PartAbility.EXPORT_ITEMS.isApplicable(itemOut.getDefinition().getBlock()),
                    "The tower item port at " + TOWER_ITEM_OUTPUT
                            + " must be a real item output bus");
            require(itemOut.getTier() == ULV,
                    "The tower item output at " + TOWER_ITEM_OUTPUT
                            + " must be the paid ordinary ULV bus, found tier "
                            + itemOut.getTier());
            require(itemOut.getDefinition().getBlock()
                            == GTMachines.ITEM_EXPORT_BUS[ULV].getBlock()
                            && itemOut.getDefinition() == GTMachines.ITEM_EXPORT_BUS[ULV],
                    "The tower item output must be the ordinary ITEM_EXPORT_BUS[ULV], found "
                            + itemOut.getDefinition().getId());
            GTCEu.LOGGER.info("CampaignMethanol tower ports verified: {} ordinary ULV fraction "
                    + "outputs on 3 body layers + roof, one ordinary ULV item output", fluidOuts);
        }

        private void addReactorPorts() {
            int fluidIns = 0;
            int fluidOuts = 0;
            for (IMultiPart part : reactor.getParts()) {
                Block block = part.self().getDefinition().getBlock();
                if (!(part instanceof FluidHatchPartMachine)) continue;
                if (PartAbility.IMPORT_FLUIDS.isApplicable(block)) fluidIns++;
                if (PartAbility.EXPORT_FLUIDS.isApplicable(block)) fluidOuts++;
            }
            if (fluidIns < 2) {
                BlockPos pos = firstReactorCasing(
                        PrimitiveThermalRig.chemCell(REACTOR, 0, 0, 1),
                        PrimitiveThermalRig.chemCell(REACTOR, 0, 0, 2),
                        PrimitiveThermalRig.chemCell(REACTOR, 0, 2, 1),
                        PrimitiveThermalRig.chemCell(REACTOR, 2, 0, 2));
                replaceWith(pos, GTBlocks.CASING_STEEL_SOLID.get(),
                        craft(itemId(GTMachines.FLUID_IMPORT_HATCH[ULV].asStack()), 1),
                        Direction.EAST, "reactor second fluid input");
            }
            if (fluidOuts < 2) {
                BlockPos pos = firstReactorCasing(
                        PrimitiveThermalRig.chemCell(REACTOR, 2, 2, 1),
                        PrimitiveThermalRig.chemCell(REACTOR, 2, 0, 2),
                        PrimitiveThermalRig.chemCell(REACTOR, 0, 2, 2),
                        PrimitiveThermalRig.chemCell(REACTOR, 0, 0, 1));
                replaceWith(pos, GTBlocks.CASING_STEEL_SOLID.get(),
                        craft(itemId(GTMachines.FLUID_EXPORT_HATCH[ULV].asStack()), 1),
                        Direction.WEST, "reactor second fluid output");
            }
            GTCEu.LOGGER.info("CampaignMethanol reactor ports: fluid inputs={}, outputs={}",
                    Math.max(fluidIns, 2), Math.max(fluidOuts, 2));
        }

        private void buildEuRig() {
            brewery = placeProcessor(EU_BREWERY, BREWERY_ID, "real LV brewery");
            mixer = placeProcessor(EU_MIXER, MIXER_ID, "real LV mixer");
            chemicalReactor = placeProcessor(EU_CHEM, CHEMICAL_REACTOR_ID,
                    "real LV chemical reactor");
            turbine = placeGenerator(EU_TURBINE, LV_TURBINE_ID, "real LV steam turbine");
            brewery.setFrontFacing(Direction.NORTH);
            mixer.setFrontFacing(Direction.WEST);
            chemicalReactor.setFrontFacing(Direction.EAST);
            turbine.setFrontFacing(Direction.NORTH);
            for (var machine : List.of(brewery, mixer, chemicalReactor)) {
                require(machine.energyContainer.getInputVoltage() == 32,
                        "The paid EU machines must be real LV 32 V, found "
                                + machine.getDefinition().getId());
            }
            require(turbine.energyContainer.getOutputVoltage() == 32,
                    "The paid turbine must be a real LV 32 V steam turbine");
            require(turbine.getPos().relative(Direction.NORTH).equals(brewery.getPos()),
                    "The LV turbine must touch the brewery on its north face");
        }

        private void assertPortsFormed() {
            assertPriorFormed();
            towerFluidOuts.clear();
            towerHeatHatches.clear();
            towerFluidIn = null;
            towerItemOut = null;
            for (IMultiPart part : tower.getParts()) {
                Block block = part.self().getDefinition().getBlock();
                if (part instanceof FluidHatchPartMachine hatch) {
                    if (PartAbility.IMPORT_FLUIDS.isApplicable(block)) {
                        require(towerFluidIn == null,
                                "The tower must have exactly one fluid input, found a second at "
                                        + part.self().getPos());
                        towerFluidIn = hatch;
                    } else if (PartAbility.EXPORT_FLUIDS.isApplicable(block)) {
                        towerFluidOuts.add(hatch);
                    }
                } else if (part instanceof ItemBusPartMachine bus
                        && PartAbility.EXPORT_ITEMS.isApplicable(block)) {
                    towerItemOut = bus;
                } else if (part instanceof HeatHatchMachine hatch && !hatch.isExport) {
                    towerHeatHatches.add(hatch);
                }
            }
            require(towerFluidIn != null, "The earned tower has no fluid input hatch");
            require(towerItemOut != null, "The earned tower has no item output bus for charcoal");
            require(towerFluidOuts.size() >= 4,
                    "The earned tower must expose four fluid outputs, found "
                            + towerFluidOuts.size());
            require(!towerHeatHatches.isEmpty(),
                    "The earned tower must expose at least one heat input hatch");
            towerHeatHatch = chooseTowerHeatHatch();
            require(towerHeatHatch.getTier() >= LV,
                    "The tower heat hatch is ULV; the 598 K fractionation cannot run on tier "
                            + towerHeatHatch.getTier());
            require(HeatHatchMachine.maxTemperatureForTier(towerHeatHatch.getTier()) >= 598,
                    "The tower heat hatch cannot reach 598 K");

            reactorFluidIns.clear();
            reactorFluidOuts.clear();
            reactorHeatHatches.clear();
            for (IMultiPart part : reactor.getParts()) {
                Block block = part.self().getDefinition().getBlock();
                if (part instanceof FluidHatchPartMachine hatch) {
                    if (PartAbility.IMPORT_FLUIDS.isApplicable(block)) reactorFluidIns.add(hatch);
                    if (PartAbility.EXPORT_FLUIDS.isApplicable(block)) reactorFluidOuts.add(hatch);
                } else if (part instanceof HeatHatchMachine hatch && !hatch.isExport) {
                    reactorHeatHatches.add(hatch);
                }
            }
            require(reactorFluidIns.size() >= 2,
                    "The paid reactor needs two separate fluid inputs, found "
                            + reactorFluidIns.size());
            require(reactorFluidOuts.size() >= 2,
                    "The paid reactor needs two separate fluid outputs, found "
                            + reactorFluidOuts.size());
            require(reactorHeatHatches.size() == 1,
                    "The earned reactor must keep exactly one heat input hatch, found "
                            + reactorHeatHatches.size());
            reactorHeatHatch = reactorHeatHatches.get(0);
            require(HeatHatchMachine.maxTemperatureForTier(reactorHeatHatch.getTier()) >= 573,
                    "The reactor heat hatch cannot reach the 573 K purification");

            towerSourcePos = TOWER.offset(1, -2, 1);
            reactorSourcePos = PrimitiveThermalRig.chemCell(REACTOR, 1, 0, 1).below(2);
            GTCEu.LOGGER.info("CampaignMethanol ports formed: tower inputs={} outputs={} heat={}, "
                            + "reactor inputs={} outputs={} heat={}", towerFluidIn != null,
                    towerFluidOuts.size(), towerHeatHatch.getTier(), reactorFluidIns.size(),
                    reactorFluidOuts.size(), reactorHeatHatch.getTier());
        }

        private HeatHatchMachine chooseTowerHeatHatch() {
            HeatHatchMachine fallback = null;
            for (HeatHatchMachine hatch : towerHeatHatches) {
                if (fallback == null) fallback = hatch;
                BlockPos absolute = hatch.getPos().below();
                MetaMachine machine = MetaMachine.getMachine(h.getLevel(), absolute);
                if (machine == null || machine instanceof HeatSourceMachine) {
                    return hatch;
                }
            }
            require(fallback != null, "The earned tower exposes no heat input hatch");
            return fallback;
        }

        private void assertEuRig() {
            require(brewery != null && mixer != null && chemicalReactor != null && turbine != null,
                    "The paid LV corner was not placed");
            require(brewery.getPos().equals(h.absolutePos(EU_BREWERY))
                            && mixer.getPos().equals(h.absolutePos(EU_MIXER))
                            && chemicalReactor.getPos().equals(h.absolutePos(EU_CHEM))
                            && turbine.getPos().equals(h.absolutePos(EU_TURBINE)),
                    "The paid LV machines are not at their reserved positions");
        }

        // -----------------------------------------------------------------------------------------
        // Biomass brewing
        // -----------------------------------------------------------------------------------------

        private void brew(Steps c) {
            c.exec(() -> {
                applied = null;
                aimTurbine(Direction.NORTH, brewery);
                topUpBreweryWater();
                loadBrewerySaplings();
            });
            c.waitFor("the LV brewery to make " + brewTarget + " mB biomass", BREW_DEADLINE,
                    () -> {
                        var breweryLogic = brewery.getRecipeLogic();
                        // The wall-clock hint is limited to this one real single-block brewery
                        // wait: only a genuinely working brewery may skip the trial tick pause,
                        // so all 140 real sapling recipes (112,000 real ticks), every server tick,
                        // the normal 20 TPS profile, formation, weather and preheat stay unchanged.
                        if (breweryLogic.isWorking()) {
                            GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
                        }
                        captureApplied(breweryLogic, -1);
                        refillTurbine();
                        topUpBreweryWater();
                        loadBrewerySaplings();
                        drainBreweryBiomass();
                        h.assertTrue(biomassMade >= brewTarget,
                                "Waiting for " + brewTarget + " mB real biomass, banked "
                                        + biomassMade + "; brewery " + describe(brewery)
                                        + ", saplings=" + saplingsTaken + ", water=" + waterTaken);
                    });
            c.exec(this::finishBrewing);
        }

        private void topUpBreweryWater() {
            int need = brewTarget - waterTaken;
            if (need <= 0) return;
            int capacity = brewery.importFluids.getTankCapacity(0);
            int space = capacity - brewery.importFluids.getFluidInTank(0).getAmount();
            int request = Math.min(need, space);
            if (request <= 0) return;
            FluidStack water = s.takeFluid(WATER_ID, request);
            int filled = brewery.importFluids.fill(water, FluidAction.EXECUTE);
            require(filled == request, "The LV brewery accepted " + filled + "/" + request
                    + " mB water; " + describe(brewery));
            waterTaken += filled;
        }

        private void loadBrewerySaplings() {
            if (saplingsTaken >= saplingsNeeded) return;
            IItemHandlerModifiable input = brewery.importItems;
            if (!input.getStackInSlot(0).isEmpty()) return;
            for (SaplingStock stock : saplings) {
                if (stock.remaining <= 0 || saplingsTaken >= saplingsNeeded) continue;
                int amount = Math.min(64, Math.min(stock.remaining, saplingsNeeded - saplingsTaken));
                ItemStack taken = s.take(stock.id, amount);
                require(taken.getCount() == amount, "The bank returned " + taken + " for "
                        + amount + " x " + stock.id);
                ItemStack remainder = input.insertItem(0, taken, false);
                require(remainder.isEmpty(), "The LV brewery rejected saplings " + remainder);
                stock.remaining -= amount;
                saplingsTaken += amount;
                return;
            }
            require(false, "No sapling stock remains for the LV brewery, taken " + saplingsTaken
                    + "/" + saplingsNeeded);
        }

        private void drainBreweryBiomass() {
            biomassMade += drainAll(brewery.exportFluids);
        }

        private void finishBrewing() {
            drainBreweryBiomass();
            bankItems(brewery.importItems);
            bankFluid(brewery.importFluids);
            require(biomassMade == brewTarget, "The LV brewery made " + biomassMade + "/"
                    + brewTarget + " mB biomass; " + describe(brewery));
            require(s.fluidCount(biomassId) >= brewTarget,
                    "The bank holds " + s.fluidCount(biomassId) + " mB biomass after brewing");
            requireRecipe(brewery, BREWERY_RECIPE_ID, 800, 3, "The LV brewery");
            h.assertTrue(saplingsTaken == saplingsNeeded,
                    "The brewery must consume exactly " + saplingsNeeded + " saplings, took "
                            + saplingsTaken);
            h.assertTrue(waterTaken == brewTarget,
                    "The brewery must consume exactly " + brewTarget + " mB water, took "
                            + waterTaken);
            GTCEu.LOGGER.info("CampaignMethanol brewed {} mB biomass from {} saplings and {} mB "
                    + "water in the real LV brewery", biomassMade, saplingsTaken, waterTaken);
        }

        // -----------------------------------------------------------------------------------------
        // Quicklime and calcimine
        // -----------------------------------------------------------------------------------------

        private void quicklime(Steps c) {
            c.exec(this::loadQuicklime);
            c.waitFor("the LV chemical reactor to calcine 5 calcite dust", EU_DEADLINE, () -> {
                captureApplied(chemicalReactor.getRecipeLogic(), -1);
                refillTurbine();
                drainChemicalReactorOutputs();
                h.assertTrue(s.count(quicklimeId) - quicklimeBefore >= MIN_QUICKLIME
                                && !chemicalReactor.getRecipeLogic().isWorking(),
                        "Waiting for 2 real quicklime dust, banked "
                                + (s.count(quicklimeId) - quicklimeBefore) + "; "
                                + describe(chemicalReactor));
            });
            c.exec(this::finishQuicklime);
        }

        private void loadQuicklime() {
            applied = null;
            aimTurbine(Direction.EAST, chemicalReactor);
            chemicalReactor.getCircuitInventory().setStackInSlot(0,
                    IntCircuitBehaviour.stack(1));
            drainAll(chemicalReactor.exportFluids);
            bankItems(chemicalReactor.exportItems);
            ItemStack calcite = s.take(calciteId, MIN_CALCITE);
            require(calcite.getCount() == MIN_CALCITE,
                    "The bank returned " + calcite + " for 5 calcite dust");
            calciteTaken += MIN_CALCITE;
            ItemStack remainder = chemicalReactor.importItems.insertItem(0, calcite, false);
            require(remainder.isEmpty(), "The LV chemical reactor rejected calcite " + remainder);
            h.getLevel();
        }

        private void drainChemicalReactorOutputs() {
            drainAll(chemicalReactor.exportFluids);
            bankItems(chemicalReactor.exportItems);
        }

        private void finishQuicklime() {
            drainChemicalReactorOutputs();
            requireRecipe(chemicalReactor, QUICKLIME_RECIPE_ID, 200, 30,
                    "The LV chemical reactor");
            int made = s.count(quicklimeId) - quicklimeBefore;
            require(made == MIN_QUICKLIME, "The reactor made " + made + "/2 quicklime dust");
            GTCEu.LOGGER.info("CampaignMethanol calcined {} calcite dust into {} quicklime dust "
                    + "in the real LV chemical reactor", calciteTaken, made);
        }

        private void calcimine(Steps c) {
            c.exec(this::loadCalcimine);
            c.waitFor("the LV mixer to make 1,000 mB calcimine", EU_DEADLINE, () -> {
                captureApplied(mixer.getRecipeLogic(), -1);
                refillTurbine();
                drainAll(mixer.exportFluids);
                h.assertTrue(s.fluidCount(calcimineId) - calcimineBefore >= MIN_CALCIMINE
                                && !mixer.getRecipeLogic().isWorking(),
                        "Waiting for 1,000 mB calcimine, banked "
                                + (s.fluidCount(calcimineId) - calcimineBefore) + "; "
                                + describe(mixer));
            });
            c.exec(this::finishCalcimine);
        }

        private void loadCalcimine() {
            applied = null;
            aimTurbine(Direction.WEST, mixer);
            drainAll(mixer.exportFluids);
            bankFluid(mixer.importFluids);
            ItemStack quicklime = s.take(quicklimeId, MIN_QUICKLIME);
            require(quicklime.getCount() == MIN_QUICKLIME,
                    "The bank returned " + quicklime + " for 2 quicklime dust");
            quicklimeTaken += MIN_QUICKLIME;
            ItemStack remainder = mixer.importItems.insertItem(0, quicklime, false);
            require(remainder.isEmpty(), "The LV mixer rejected quicklime " + remainder);
            FluidStack water = s.takeFluid(WATER_ID, 1_000);
            require(mixer.importFluids.fill(water, FluidAction.EXECUTE) == 1_000,
                    "The LV mixer rejected 1,000 mB water; " + describe(mixer));
        }

        private void finishCalcimine() {
            drainAll(mixer.exportFluids);
            requireRecipe(mixer, CALCIMINE_RECIPE_ID, 100, 7, "The LV mixer");
            int made = s.fluidCount(calcimineId) - calcimineBefore;
            require(made >= MIN_CALCIMINE, "The mixer made " + made + "/1,000 mB calcimine");
            h.assertTrue(quicklimeTaken == MIN_QUICKLIME, "The mixer must consume both quicklime");
            GTCEu.LOGGER.info("CampaignMethanol mixed 2 quicklime and 1,000 mB water into {} mB "
                    + "calcimine", made);
        }

        // -----------------------------------------------------------------------------------------
        // Tower heat and dry distillation
        // -----------------------------------------------------------------------------------------

        private void towerHeat(Steps c) {
            c.exec(this::prepareTowerSource);
            c.waitFor("the paid ordinary lead lava tower pair to stabilise at full 673 K",
                    HEAT_DEADLINE, () -> {
                        pumpTowerSource();
                        var source = towerSource.getHeatContainer();
                        var heat = towerHeatHatch.getHeatContainer();
                        requireSustainedFuel(towerSource, "tower");
                        h.assertTrue(source.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE
                                        && source.getHeatStored() > 0
                                        && heat.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE
                                        && heat.getHeatStored() > 0
                                        && tower.getTemperature() >= 598,
                                "Waiting for the paid ordinary lead lava tower preheat: source "
                                        + source.getHeatStored() + "/" + source.getHeatCapacity()
                                        + " HU at " + source.getTemperature() + " K at "
                                        + towerSource.getPos() + ", centre LV hatch "
                                        + heat.getHeatStored() + "/" + heat.getHeatCapacity()
                                        + " HU at " + heat.getTemperature() + " K at "
                                        + towerHeatHatch.getPos() + " (it must be fed from "
                                        + towerHeatHatch.getPos().below(2) + "); "
                                        + describe(tower) + "; " + describe(towerSource));
                    });
            c.exec(() -> logHeatPhase("reconnected at 673 K", describe(tower), towerSourcePos,
                    towerHeatHatch, towerSource));
        }

        /**
         * Acquires the original paid ordinary lead lava source that {@code CampaignDryDistillation}
         * left under the tower's bottom-centre LV heat input hatch. This stage never buys a
         * replacement: a missing or wrong machine fails loudly here, and the acquired machine must
         * physically sit directly under the selected real hatch
         * ({@code source.getPos().above(2).equals(hatch.getPos())}), so a mirrored position can
         * never preheat a detached copy again.
         */
        private void prepareTowerSource() {
            MetaMachine below = MetaMachine.getMachine(h.getLevel(), h.absolutePos(towerSourcePos));
            require(below instanceof LavaCombustorMachine,
                    "The original paid tower ordinary lead lava source is missing at " + towerSourcePos
                            + " (" + h.absolutePos(towerSourcePos) + "), found " + below
                            + "; CampaignMethanol never buys a replacement source");
            towerSource = (LavaCombustorMachine) below;
            require(towerSource.getPos().above(2).equals(towerHeatHatch.getPos()),
                    "The paid tower source at " + towerSource.getPos()
                            + " must be the machine directly under the selected centre LV heat "
                            + "hatch at " + towerHeatHatch.getPos());
            require(isSafeLeadLavaSource(towerSource),
                    "The tower source at " + towerSource.getPos()
                            + " must be the paid ordinary lead lava source at the LV ceiling, found "
                            + towerSource.getProfile());
            require(towerSource.getProfile().maxTemperature()
                            <= towerHeatHatch.getHeatContainer().getMaxTemperature(),
                    "The paid tower source must never exceed its hatch rating: found "
                            + towerSource.getProfile() + " under hatch max "
                            + towerHeatHatch.getHeatContainer().getMaxTemperature() + " K");
            topUpLava(towerSource, LAVA_TOPUP_MB, "tower");
            logHeatPhase("prepared", describe(tower), towerSourcePos, towerHeatHatch, towerSource);
        }

        private static boolean isSafeLeadLavaSource(MetaMachine machine) {
            if (!(machine instanceof LavaCombustorMachine lava)) return false;
            HeatSourceProfile profile = lava.getProfile();
            return profile.kind() == HeatSourceProfile.Kind.LAVA
                    && !profile.dense()
                    && profile.maxTemperature() == HeatHatchMachine.MAX_TEMPERATURE;
        }

        /**
         * Tops a paid lava source up from the finite bank. Any residual fuel of another family is
         * first returned to the bank, so a paid fluid is never voided and the tank never ends up
         * holding a fuel the source cannot burn.
         */
        private void topUpLava(LavaCombustorMachine source, int targetMb, String label) {
            FluidStack held = source.fuelTank.getFluidInTank(0);
            if (!held.isEmpty() && !LAVA_ID.equals(fluidId(held.getFluid()))) {
                FluidStack drained = source.fuelTank.drainInternal(Integer.MAX_VALUE,
                        FluidAction.EXECUTE);
                if (!drained.isEmpty()) s.putFluid(drained);
                held = source.fuelTank.getFluidInTank(0);
            }
            int space = targetMb - held.getAmount();
            if (space <= 0) return;
            int amount = Math.min(space, s.fluidCount(LAVA_ID));
            if (amount <= 0) return;
            FluidStack lava = s.takeFluid(LAVA_ID, amount);
            int filled = source.fuelTank.fillInternal(lava, FluidAction.EXECUTE);
            require(filled == amount, "The paid " + label + " lava source accepted " + filled
                    + "/" + amount + " mB lava");
        }

        private void pumpTowerSource() {
            if (towerSource == null) return;
            topUpLava(towerSource, LAVA_TOPUP_MB, "tower");
            topUpLava(CampaignHeatSupply.partner(s, towerSourcePos), LAVA_TOPUP_MB, "tower supplement");
            bankItems(towerSource.exportItems);
        }

        /**
         * One real snapshot of a paid centre heat pair: the warehouse description, the physical
         * source and hatch positions, their temperatures/HU and the real fuel, so a mirrored or
         * shifted lookup shows up in the log instead of only in a later timeout message.
         */
        private void logHeatPhase(String phase, String label, BlockPos sourcePos,
                HeatHatchMachine hatch, LavaCombustorMachine source) {
            var sourceHeat = source.getHeatContainer();
            var hatchHeat = hatch.getHeatContainer();
            GTCEu.LOGGER.info("CampaignMethanol {} {}: paid source={} (structure {}, expected hatch={}) "
                            + "T={}K HU={}/{} fuel={} mB, LV hatch={} T={}K HU={}/{}, finite bank "
                            + "lava={} mB", phase, label, source.getPos(), sourcePos,
                    source.getPos().above(2), sourceHeat.getTemperature(),
                    sourceHeat.getHeatStored(), sourceHeat.getHeatCapacity(),
                    source.fuelTank.getFluidInTank(0).getAmount(), hatch.getPos(),
                    hatchHeat.getTemperature(), hatchHeat.getHeatStored(),
                    hatchHeat.getHeatCapacity(), s.fluidCount(LAVA_ID));
        }

        /**
         * A paid lava source holds its 673 K plateau only while it is burning or still holds one
         * ignition (100 mB lava) and the finite bank can pay another. Without this pre-check a
         * fuelless source would idle the bounded preheat wait instead of failing with the real
         * reason.
         */
        private void requireSustainedFuel(LavaCombustorMachine source, String label) {
            int held = source.fuelTank.getFluidInTank(0).getAmount();
            boolean burning = source.getFuelBurnTimeLeft() > 0 || source.getFuelMaxBurnTime() > 0;
            require(burning || held >= LAVA_IGNITION_MB || s.fluidCount(LAVA_ID) >= LAVA_IGNITION_MB,
                    "The paid " + label + " ordinary lead lava source at " + source.getPos()
                            + " cannot sustain its 673 K plateau: burning=" + burning + ", fuel="
                            + held + " mB, finite bank lava=" + s.fluidCount(LAVA_ID) + " mB");
        }

        // -----------------------------------------------------------------------------------------
        // Second and third tower heat inputs: paid ordinary lead solar sources, warmed first
        // -----------------------------------------------------------------------------------------

        private void towerSolar(Steps c) {
            c.exec(this::buildTowerSolar);
            c.waitFor("the two paid ordinary lead solar sources to warm before their LV hats",
                    SOLAR_HEAT_DEADLINE, this::assertSolarSourcesWarm);
            c.exec(this::installSolarHatches);
            c.waitFor("the tower to reform with three LV heat inputs", SOLAR_FORM_DEADLINE,
                    this::assertThreeTowerHeatInputs);
        }

        private void buildTowerSolar() {
            require(towerSolarSources.isEmpty(), "The tower solar sources were already built");
            assertFreeSideCell(TOWER_EAST_HATCH, TOWER_EAST_SOURCE, "east");
            assertFreeSideCell(TOWER_SOUTH_HATCH, TOWER_SOUTH_SOURCE, "south");
            towerSolarSources.add(placeSolarSource(TOWER_EAST_SOURCE, Direction.EAST,
                    TOWER_EAST_HATCH, "tower east ordinary lead solar source"));
            towerSolarSources.add(placeSolarSource(TOWER_SOUTH_SOURCE, Direction.SOUTH,
                    TOWER_SOUTH_HATCH, "tower south ordinary lead solar source"));
        }

        /**
         * The side heat cells are free steel solid casings and the source cells are clear outside
         * the tower. Their above cell must see the sky: that is the real solar predicate, never a
         * synthetic weather or time injection.
         */
        private void assertFreeSideCell(BlockPos hatch, BlockPos source, String label) {
            require(h.getBlockState(hatch).is(GTBlocks.CASING_STEEL_SOLID.get()),
                    "The " + label + " controller-layer heat cell " + hatch
                            + " must still be a free steel solid casing, found "
                            + h.getBlockState(hatch));
            require(h.getBlockState(source).isAir(),
                    "The " + label + " solar source cell " + source + " must be empty, found "
                            + h.getBlockState(source));
            require(h.getLevel().canSeeSky(h.absolutePos(source).above()),
                    "The " + label + " solar source at " + source
                            + " needs direct sky above its own position");
        }

        private SolarCombustorMachine placeSolarSource(BlockPos pos, Direction front, BlockPos hatch,
                String label) {
            ItemStack stack = craft(itemId(ThermalMachines.SOLAR_COMBUSTOR[0].asStack()), 1);
            place(pos, stack, front);
            SolarCombustorMachine source = machine(pos, SolarCombustorMachine.class, label);
            source.setFrontFacing(front);
            HeatSourceProfile profile = source.getProfile();
            require(profile.kind() == HeatSourceProfile.Kind.SOLAR && !profile.dense()
                            && profile.maxTemperature() == HeatHatchMachine.MAX_TEMPERATURE,
                    "The paid solar source must be ordinary lead at the LV ceiling, found " + profile);
            require(source.getFrontFacing() == front,
                    "The paid solar source at " + pos + " must face " + front + ", found "
                            + source.getFrontFacing());
            Direction rear = source.getFrontFacing().getOpposite();
            require(source.canOutputHeat(rear),
                    "The paid solar source at " + pos + " must output through its rear " + rear);
            require(pos.relative(rear).equals(hatch),
                    "The paid solar source at " + pos + " must aim its rear " + rear + " at "
                            + hatch);
            return source;
        }

        private boolean assertSolarSourcesWarm() {
            require(towerSolarSources.size() == 2,
                    "Two paid ordinary lead solar sources must exist, found "
                            + towerSolarSources.size());
            for (int index = 0; index < towerSolarSources.size(); index++) {
                var heat = towerSolarSources.get(index).getHeatContainer();
                h.assertTrue(heat.getTemperature() >= SOURCE_HOT_TEMPERATURE
                                && heat.getHeatStored() > 0,
                        "Waiting for paid ordinary lead solar source " + (index + 1)
                                + " to warm against air before its LV hatch: " + heat.getHeatStored()
                                + "/" + heat.getHeatCapacity() + " HU at " + heat.getTemperature()
                                + " K; " + describe(towerSolarSources.get(index)));
            }
            return true;
        }

        private void installSolarHatches() {
            towerSideHatches.clear();
            towerSideHatches.add(replaceCasingWithHeatHatch(TOWER_EAST_HATCH, Direction.EAST,
                    "tower east LV heat input"));
            towerSideHatches.add(replaceCasingWithHeatHatch(TOWER_SOUTH_HATCH, Direction.SOUTH,
                    "tower south LV heat input"));
        }

        /**
         * Replaces one free paid steel casing with a newly crafted paid LV input hatch and returns
         * the replaced casing to the bank. Occupied ports are never touched: the caller verified
         * that the cell is still the free casing.
         */
        private HeatHatchMachine replaceCasingWithHeatHatch(BlockPos pos, Direction facing,
                String label) {
            require(h.getBlockState(pos).is(GTBlocks.CASING_STEEL_SOLID.get()),
                    "Expected a free steel solid casing at " + pos + " for " + label + ", found "
                            + h.getBlockState(pos));
            ItemStack hatch = craft(itemId(ThermalMachines.HEAT_INPUT_HATCH[LV].asStack()), 1);
            Block block = Block.byItem(hatch.getItem());
            require(block != Blocks.AIR, hatch + " is not a placeable machine block");
            h.setBlock(pos, CoalTestRig.facing(block, facing));
            s.put(new ItemStack(GTBlocks.CASING_STEEL_SOLID.get().asItem(), 1));
            HeatHatchMachine machine = machine(pos, HeatHatchMachine.class, label);
            require(machine.getTier() == LV && !machine.isExport,
                    "The " + label + " must be a paid LV input hatch, found tier "
                            + machine.getTier() + " export=" + machine.isExport);
            return machine;
        }

        private boolean assertThreeTowerHeatInputs() {
            towerHeatHatches.clear();
            for (IMultiPart part : tower.getParts()) {
                if (part instanceof HeatHatchMachine hatch && !hatch.isExport) {
                    towerHeatHatches.add(hatch);
                }
            }
            h.assertTrue(tower.isFormed(),
                    "Waiting for the tower to reform with three LV heat inputs; " + describe(tower));
            h.assertTrue(towerHeatHatches.size() == 3,
                    "The tower must pool three LV heat input hatches, found "
                            + towerHeatHatches.size() + "; " + describe(tower));
            for (HeatHatchMachine hatch : towerHeatHatches) {
                require(hatch.getTier() == LV && !hatch.isExport,
                        "Every tower heat input must be a paid LV input hatch, found tier "
                                + hatch.getTier() + " export=" + hatch.isExport);
            }
            h.assertTrue(tower.getHeatCapacity() == 3L * HeatHatchMachine.capacityForTier(LV),
                    "The three-hatch tower bank must hold "
                            + (3L * HeatHatchMachine.capacityForTier(LV)) + " HU, found "
                            + tower.getHeatCapacity());
            h.assertTrue(tower.getHeatBank().getContainers().size() == 3,
                    "The tower bank must pool exactly three hatches, found "
                            + tower.getHeatBank().getContainers().size());
            require(towerSideHatches.size() == 2,
                    "The two new paid LV side heat hats must be installed, found "
                            + towerSideHatches.size());
            for (HeatHatchMachine side : towerSideHatches) {
                require(towerHeatHatches.stream()
                                .anyMatch(hatch -> hatch.getPos().equals(side.getPos())),
                        "The paid side LV heat hatch at " + side.getPos()
                                + " is not pooled by the reformed tower");
            }
            h.assertTrue(tower.getTemperature() >= 598,
                    "The reformed tower must still see the hot centre hatch; " + describe(tower));
            require(towerSolarSources.size() == 2, "The two paid solar sources disappeared");
            for (int index = 0; index < towerSolarSources.size(); index++) {
                SolarCombustorMachine source = towerSolarSources.get(index);
                Direction rear = source.getFrontFacing().getOpposite();
                BlockPos target = source.getPos().relative(rear);
                h.assertTrue(h.getLevel().getBlockState(target)
                                .is(ThermalMachines.HEAT_INPUT_HATCH[LV].getBlock()),
                        "Solar source " + (index + 1) + " must touch its paid LV hatch; "
                                + describe(source));
            }
            return true;
        }

        /** The real heat the three paid hats and the four paid source stores hold right now. */
        private long towerStoredHeat() {
            long total = tower.getHeatStored() + towerSource.getHeatContainer().getHeatStored()
                    + CampaignHeatSupply.partner(s, towerSourcePos).getHeatContainer().getHeatStored();
            for (SolarCombustorMachine source : towerSolarSources) {
                total += source.getHeatContainer().getHeatStored();
            }
            return total;
        }

        /** Guards every tower poll against the legacy 40-tick overheat explosion. */
        private void assertNoTowerOverheat() {
            for (HeatHatchMachine hatch : towerHeatHatches) {
                require(!hatch.getHeatContainer().isOverheatWarningActive(),
                        "A tower LV heat hatch entered the 1.9 overheat warning at "
                                + hatch.getHeatContainer().getTemperature()
                                + " K; no paid source may exceed 673 K");
            }
        }

        private void dryDistillation(Steps c) {
            for (int batch = 1; batch <= DRY_BATCHES; batch++) {
                final int index = batch;
                c.exec(() -> {
                    applied = null;
                    clearTower();
                    loadTowerFluid(BIOMASS_ID, BIOMASS_PER_DRY_BATCH);
                    dryRawGasBase = s.fluidCount(rawWoodGasId);
                    dryRawVinegarBase = s.fluidCount(rawWoodVinegarId);
                    dryWoodTarBase = s.fluidCount(woodTarId);
                    dryCharcoalBase = s.count(CHARCOAL_ID);
                });
                c.waitFor("dry distillation batch " + index, DRY_DEADLINE, () -> {
                    captureApplied(tower.getRecipeLogic(), tower.getTemperature());
                    pumpTower();
                    int rawGas = s.fluidCount(rawWoodGasId) - dryRawGasBase;
                    int rawVinegar = s.fluidCount(rawWoodVinegarId) - dryRawVinegarBase;
                    int woodTar = s.fluidCount(woodTarId) - dryWoodTarBase;
                    int charcoal = s.count(CHARCOAL_ID) - dryCharcoalBase;
                    h.assertTrue(rawGas >= 800 && rawVinegar >= 800 && woodTar >= 400
                                    && charcoal >= 8 && !tower.getRecipeLogic().isWorking(),
                            "Waiting for dry batch " + index + ": rawGas=" + rawGas
                                    + "/800, rawVinegar=" + rawVinegar + "/800, woodTar="
                                    + woodTar + "/400, charcoal=" + charcoal + "/8; "
                                    + describe(tower));
                });
                c.exec(() -> finishDry(index));
            }
            c.exec(() -> require(s.fluidCount(rawWoodVinegarId) >= 5_600,
                    "Seven dry batches must bank at least 5,600 mB raw wood vinegar, found "
                            + s.fluidCount(rawWoodVinegarId)));
        }

        private void finishDry(int index) {
            pumpTower();
            requireRecipe(tower, DRY_RECIPE_ID, 400, 15, 573,
                    "The heat distillation tower (dry batch " + index + ")");
            require(towerFluidInAmount(BIOMASS_ID) == 0,
                    "Dry batch " + index + " must consume its biomass, still holds "
                            + towerFluidInAmount(BIOMASS_ID) + " mB");
            GTCEu.LOGGER.info("CampaignMethanol dry batch {}/{}: banked rawGas={} rawVinegar={} "
                            + "woodTar={} charcoal={}", index, DRY_BATCHES,
                    s.fluidCount(rawWoodGasId), s.fluidCount(rawWoodVinegarId),
                    s.fluidCount(woodTarId), s.count(CHARCOAL_ID));
        }

        // -----------------------------------------------------------------------------------------
        // Reactor heat and purification
        // -----------------------------------------------------------------------------------------

        private void reactorHeat(Steps c) {
            c.exec(this::prepareReactorSource);
            c.waitFor("the paid ordinary lead lava reactor pair to stabilise at full 673 K",
                    HEAT_DEADLINE, () -> {
                        pumpReactorSource();
                        var source = reactorSource.getHeatContainer();
                        var heat = reactorHeatHatch.getHeatContainer();
                        requireSustainedFuel(reactorSource, "reactor");
                        h.assertTrue(source.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE
                                        && source.getHeatStored() > 0
                                        && heat.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE
                                        && heat.getHeatStored() > 0
                                        && reactor.getTemperature() == HeatHatchMachine.MAX_TEMPERATURE
                                        && reactor.getHeatStored() > 0,
                                "Waiting for the paid reactor ordinary lead lava source and LV hatch: source "
                                        + source.getHeatStored() + "/" + source.getHeatCapacity()
                                        + " HU at " + source.getTemperature() + " K at "
                                        + reactorSource.getPos() + ", LV hatch "
                                        + heat.getHeatStored() + "/" + heat.getHeatCapacity()
                                        + " HU at " + heat.getTemperature() + " K at "
                                        + reactorHeatHatch.getPos() + " (it must be fed from "
                                        + reactorHeatHatch.getPos().below(2) + "); "
                                        + describe(reactor) + "; " + describe(reactorSource));
                    });
            c.exec(() -> logHeatPhase("reconnected at 673 K", describe(reactor), reactorSourcePos,
                    reactorHeatHatch, reactorSource));
        }

        /**
         * Acquires the original paid ordinary lead lava source that {@code CampaignHeat} left under
         * the reactor's centre LV heat input hatch ({@code rCell(1,0,1)} of the paid rig). This
         * stage never buys a replacement: a missing or wrong machine fails loudly here, and the
         * acquired machine must physically sit directly under the selected real hatch.
         */
        private void prepareReactorSource() {
            MetaMachine below = MetaMachine.getMachine(h.getLevel(), h.absolutePos(reactorSourcePos));
            require(below instanceof LavaCombustorMachine,
                    "The original paid reactor ordinary lead lava source is missing at "
                            + reactorSourcePos + " (" + h.absolutePos(reactorSourcePos) + "), found "
                            + below + "; CampaignMethanol never buys a replacement source");
            reactorSource = (LavaCombustorMachine) below;
            require(reactorSource.getPos().above(2).equals(reactorHeatHatch.getPos()),
                    "The paid reactor source at " + reactorSource.getPos()
                            + " must be two blocks below the selected LV heat hatch at "
                            + reactorHeatHatch.getPos());
            require(isSafeLeadLavaSource(reactorSource),
                    "The reactor source at " + reactorSource.getPos()
                            + " must be the paid ordinary lead lava source at the LV ceiling, found "
                            + reactorSource.getProfile());
            require(reactorSource.getProfile().maxTemperature()
                            <= reactorHeatHatch.getHeatContainer().getMaxTemperature(),
                    "The paid reactor source must never exceed its hatch rating: found "
                            + reactorSource.getProfile() + " under hatch max "
                            + reactorHeatHatch.getHeatContainer().getMaxTemperature() + " K");
            topUpLava(reactorSource, LAVA_TOPUP_MB, "reactor");
            logHeatPhase("prepared", describe(reactor), reactorSourcePos, reactorHeatHatch,
                    reactorSource);
        }

        private void pumpReactorSource() {
            if (reactorSource == null) return;
            topUpLava(reactorSource, LAVA_TOPUP_MB, "reactor");
            topUpLava(CampaignHeatSupply.partner(s, reactorSourcePos), LAVA_TOPUP_MB, "reactor supplement");
            bankItems(reactorSource.exportItems);
        }

        private void purification(Steps c) {
            for (int batch = 1; batch <= PURIFICATION_BATCHES; batch++) {
                final int index = batch;
                c.exec(() -> {
                    applied = null;
                    clearReactor();
                    loadPurification();
                    purWoodVinegarBase = s.fluidCount(woodVinegarId);
                    purSlurryBase = s.fluidCount(calciumAcetateSlurryId);
                });
                c.waitFor("purification batch " + index, PURIFICATION_DEADLINE, () -> {
                    captureApplied(reactor.getRecipeLogic(), reactor.getTemperature());
                    pumpReactor();
                    int woodVinegar = s.fluidCount(woodVinegarId) - purWoodVinegarBase;
                    int slurry = s.fluidCount(calciumAcetateSlurryId) - purSlurryBase;
                    h.assertTrue(woodVinegar >= 850 && slurry >= 250
                                    && !reactor.getRecipeLogic().isWorking(),
                            "Waiting for purification batch " + index + ": woodVinegar="
                                    + woodVinegar + "/850, slurry=" + slurry + "/250; "
                                    + describe(reactor));
                });
                c.exec(() -> finishPurification(index));
            }
            c.exec(() -> require(s.fluidCount(woodVinegarId) >= 4_250,
                    "Five purifications must bank at least 4,250 mB wood vinegar, found "
                            + s.fluidCount(woodVinegarId)));
        }

        private void loadPurification() {
            require(reactorFluidIns.size() >= 2,
                    "The reactor needs two fluid inputs for the purification");
            FluidStack raw = s.takeFluid(rawWoodVinegarId, RAW_VINEGAR_PER_PURIFICATION);
            FluidStack calcimine = s.takeFluid(calcimineId, CALCIMINE_PER_PURIFICATION);
            rawVinegarTaken += raw.getAmount();
            calcimineTaken += calcimine.getAmount();
            int filledRaw = reactorFluidIns.get(0).tank.fillInternal(raw, FluidAction.EXECUTE);
            int filledLime = reactorFluidIns.get(1).tank.fillInternal(calcimine,
                    FluidAction.EXECUTE);
            require(filledRaw == RAW_VINEGAR_PER_PURIFICATION,
                    "The reactor accepted " + filledRaw + "/1000 mB raw wood vinegar");
            require(filledLime == CALCIMINE_PER_PURIFICATION,
                    "The reactor accepted " + filledLime + "/100 mB calcimine");
        }

        private void finishPurification(int index) {
            pumpReactor();
            requireRecipe(reactor, PURIFICATION_RECIPE_ID, 400, 10, 573,
                    "The LV reactor (purification " + index + ")");
            for (FluidHatchPartMachine hatch : reactorFluidIns) {
                require(fluidAmount(hatch.tank) == 0,
                        "Purification " + index + " left an input hatch non-empty: "
                                + fluidAmount(hatch.tank) + " mB");
            }
            GTCEu.LOGGER.info("CampaignMethanol purification {}/{}: banked woodVinegar={} "
                            + "slurry={}", index, PURIFICATION_BATCHES,
                    s.fluidCount(woodVinegarId), s.fluidCount(calciumAcetateSlurryId));
        }

        // -----------------------------------------------------------------------------------------
        // Fractionation
        // -----------------------------------------------------------------------------------------

        private void fractionation(Steps c) {
            for (int batch = 1; batch <= FRACTIONATION_BATCHES; batch++) {
                final int index = batch;
                c.waitFor("the three-input tower buffer to charge for fractionation " + index,
                        CHARGE_DEADLINE, () -> {
                            pumpTower();
                            h.assertTrue(!tower.getRecipeLogic().isWorking(),
                                    "The tower must be idle before its next charge check; "
                                            + describe(tower));
                            h.assertTrue(tower.getTemperature() >= 598,
                                    "The tower bank must hold at least 598 K before fractionation "
                                            + index + "; " + describe(tower));
                            var primary = towerSource.getHeatContainer();
                            h.assertTrue(primary.getTemperature() >= SOURCE_HOT_TEMPERATURE,
                                    "Waiting for the paid ordinary lead lava source to stay hot; "
                                            + describe(towerSource));
                            var partner = CampaignHeatSupply.partner(s, towerSourcePos);
                            int perPulse = towerSource.getTotalHeatOutput() + partner.getTotalHeatOutput();
                            h.assertTrue(perPulse > 0,
                                    "The paid ordinary lead lava source must generate at its 673 K "
                                            + "plateau before a fractionation batch; "
                                            + describe(towerSource));
                            // Only the two lava sources provide guaranteed generation. The solar stores are
                            // counted because they really hold heat, never because the sun is up.
                            long guaranteed = PRIMARY_PULSES_PER_BATCH * (perPulse - 1);
                            long required = Math.max(0L, FRACTIONATION_HEAT - guaranteed)
                                    + CHARGE_PULSE_MARGIN * perPulse;
                            long stored = towerStoredHeat();
                            h.assertTrue(stored >= required,
                                    "Waiting for the tower buffer before fractionation " + index
                                            + ": " + stored + "/" + required + " HU across three "
                                            + "LV hatches and four paid source stores; "
                                            + describe(tower) + "; " + describe(towerSource));
                        });
                c.exec(() -> {
                    applied = null;
                    clearTower();
                    loadTowerFluid(woodVinegarId, WOOD_VINEGAR_PER_FRACTIONATION);
                    fracWoodTarBase = s.fluidCount(woodTarId);
                    fracAceticBase = s.fluidCount(aceticAcidId);
                    fracMethanolBase = s.fluidCount(methanolId);
                    fracWaterBase = s.fluidCount(WATER_ID);
                });
                c.waitFor("wood vinegar fractionation " + index, FRACTIONATION_DEADLINE, () -> {
                    captureApplied(tower.getRecipeLogic(), tower.getTemperature());
                    pumpTower();
                    int woodTar = s.fluidCount(woodTarId) - fracWoodTarBase;
                    int acetic = s.fluidCount(aceticAcidId) - fracAceticBase;
                    int methanol = s.fluidCount(methanolId) - fracMethanolBase;
                    int water = s.fluidCount(WATER_ID) - fracWaterBase;
                    h.assertTrue(woodTar >= 100 && acetic >= 350 && methanol >= 300
                                    && water >= 250 && !tower.getRecipeLogic().isWorking(),
                            "Waiting for fractionation " + index + ": woodTar=" + woodTar
                                    + "/100, acetic=" + acetic + "/350, methanol=" + methanol
                                    + "/300, water=" + water + "/250; " + describe(tower));
                });
                c.exec(() -> finishFractionation(index));
            }
            c.exec(() -> {
                int made = s.fluidCount(methanolId) - methanolBefore;
                require(made >= 1_200, "Four fractionations must bank at least 1,200 mB methanol, "
                        + "found " + made);
            });
        }

        private void finishFractionation(int index) {
            pumpTower();
            requireRecipe(tower, FRACTIONATION_RECIPE_ID, 800, 25, 598,
                    "The heat distillation tower (fractionation " + index + ")");
            int made = s.fluidCount(methanolId) - methanolBefore;
            methanolFractionated = made;
            require(towerFluidInAmount(woodVinegarId) == 0,
                    "Fractionation " + index + " left " + towerFluidInAmount(woodVinegarId)
                            + " mB wood vinegar in the input");
            GTCEu.LOGGER.info("CampaignMethanol fractionation {}/{}: total methanol={} mB",
                    index, FRACTIONATION_BATCHES, made);
        }

        // -----------------------------------------------------------------------------------------
        // Tower plumbing
        // -----------------------------------------------------------------------------------------

        private void clearTower() {
            bankFluid(towerFluidIn.tank);
            drainTowerOutputs();
        }

        private void loadTowerFluid(String id, int amount) {
            int available = s.fluidCount(id);
            require(available >= amount, "The bank holds " + available + " mB of " + id
                    + ", the tower batch needs " + amount);
            FluidStack stack = s.takeFluid(id, amount);
            int filled = towerFluidIn.tank.fillInternal(stack, FluidAction.EXECUTE);
            require(filled == amount, "The tower fluid input accepted " + filled + "/" + amount
                    + " mB " + id);
        }

        private int towerFluidInAmount(String id) {
            int total = 0;
            for (int tank = 0; tank < towerFluidIn.tank.getTanks(); tank++) {
                FluidStack stack = towerFluidIn.tank.getFluidInTank(tank);
                if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) {
                    total += stack.getAmount();
                }
            }
            return total;
        }

        private void pumpTower() {
            assertNoTowerOverheat();
            drainTowerOutputs();
            pumpTowerSource();
        }

        private void drainTowerOutputs() {
            for (FluidHatchPartMachine hatch : towerFluidOuts) {
                bankFluid(hatch.tank);
            }
            if (towerItemOut != null) bankItems(towerItemOut.getInventory());
        }

        private void pumpReactor() {
            require(!reactorHeatHatch.getHeatContainer().isOverheatWarningActive(),
                    "The reactor LV heat hatch entered the 1.9 overheat warning at "
                            + reactorHeatHatch.getHeatContainer().getTemperature() + " K");
            for (FluidHatchPartMachine hatch : reactorFluidOuts) bankFluid(hatch.tank);
            pumpReactorSource();
        }

        private void clearReactor() {
            for (FluidHatchPartMachine hatch : reactorFluidIns) bankFluid(hatch.tank);
            for (FluidHatchPartMachine hatch : reactorFluidOuts) bankFluid(hatch.tank);
            for (IMultiPart part : reactor.getParts()) {
                if (part instanceof ItemBusPartMachine bus) {
                    bankItems(bus.getInventory());
                }
            }
        }

        // -----------------------------------------------------------------------------------------
        // Machines, heat sources and helper plumbing
        // -----------------------------------------------------------------------------------------

        private SimpleTieredMachine placeProcessor(BlockPos pos, String id, String label) {
            ItemStack stack = craft(id, 1);
            place(pos, stack, Direction.NORTH);
            return machine(pos, SimpleTieredMachine.class, label);
        }

        private SimpleGeneratorMachine placeGenerator(BlockPos pos, String id, String label) {
            ItemStack stack = craft(id, 1);
            place(pos, stack, Direction.NORTH);
            return machine(pos, SimpleGeneratorMachine.class, label);
        }

        private void place(BlockPos pos, ItemStack stack, Direction facing) {
            require(stack != null && !stack.isEmpty(), "Missing crafted block at " + pos);
            Block block = Block.byItem(stack.getItem());
            require(block != Blocks.AIR, stack + " is not a placeable machine block");
            require(h.getBlockState(pos).isAir(),
                    "The campaign needs empty space at " + pos + ", found "
                            + h.getBlockState(pos));
            h.setBlock(pos, CoalTestRig.facing(block, facing));
        }

        private void replaceWith(BlockPos pos, Block expected, ItemStack stack, Direction facing,
                String label) {
            require(h.getBlockState(pos).is(expected),
                    "Expected " + expected + " at " + pos + " for " + label + ", found "
                            + h.getBlockState(pos));
            Block block = Block.byItem(stack.getItem());
            require(block != Blocks.AIR, stack + " is not a placeable block");
            h.setBlock(pos, CoalTestRig.facing(block, facing));
        }

        private BlockPos firstReactorCasing(BlockPos first, BlockPos second, BlockPos third,
                BlockPos fourth) {
            for (BlockPos pos : List.of(first, second, third, fourth)) {
                if (h.getBlockState(pos).is(GTBlocks.CASING_STEEL_SOLID.get())) return pos;
            }
            return first;
        }

        private void aimTurbine(Direction facing, SimpleTieredMachine machine) {
            turbine.setFrontFacing(facing);
            h.assertTrue(turbine.getFrontFacing() == facing,
                    "The LV turbine must face " + facing + ", found "
                            + turbine.getFrontFacing());
            h.assertTrue(turbine.getPos().relative(facing).equals(machine.getPos()),
                    "The LV turbine at " + turbine.getPos() + " must touch "
                            + machine.getPos() + " on " + facing);
            h.assertTrue(turbine.energyContainer.outputsEnergy(facing)
                            && machine.energyContainer.inputsEnergy(facing.getOpposite()),
                    "The LV turbine and " + machine.getDefinition().getId()
                            + " must exchange real EU on " + facing);
        }

        private void refillTurbine() {
            int capacity = turbine.importFluids.getTankCapacity(0);
            int space = capacity - turbine.importFluids.getFluidInTank(0).getAmount();
            if (space <= 0) return;
            int accepted = turbine.importFluids.fill(GTMaterials.Steam.getFluid(space),
                    FluidAction.SIMULATE);
            if (accepted <= 0) return;
            FluidStack steam = s.takeFluid(STEAM_ID, accepted);
            int filled = turbine.importFluids.fill(steam, FluidAction.EXECUTE);
            require(filled == accepted, "The LV turbine accepted " + filled + "/" + accepted
                    + " mB steam");
            steamTaken += filled;
        }

        private int drainAll(NotifiableFluidTank tank) {
            int total = 0;
            for (int index = 0; index < tank.getTanks(); index++) {
                // getFluidInTank hands back the live internal stack; drainInternal shrinks that
                // same stack in place, so the expectation is copied before the drain and never
                // read again afterwards.
                FluidStack stored = tank.getFluidInTank(index).copy();
                if (stored.isEmpty()) continue;
                String expectedId = fluidId(stored.getFluid());
                int expectedMb = stored.getAmount();
                FluidStack drained = tank.drainInternal(stored, FluidAction.EXECUTE);
                require(drained.getAmount() == expectedMb
                                && drained.getFluid() == stored.getFluid(),
                        "Tank " + index + " must drain exactly the " + expectedId + " x "
                                + expectedMb + " mB sampled before the drain, paid "
                                + drained.getAmount() + " mB");
                s.putFluid(drained);
                total += drained.getAmount();
            }
            return total;
        }

        private void bankFluid(NotifiableFluidTank tank) {
            drainAll(tank);
        }

        private boolean bankItems(IItemHandler handler) {
            boolean changed = false;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                ItemStack extracted = handler.extractItem(slot, stack.getCount(), false);
                if (!extracted.isEmpty()) {
                    s.put(extracted);
                    changed = true;
                }
            }
            return changed;
        }

        private int fluidAmount(NotifiableFluidTank tank) {
            int total = 0;
            for (int index = 0; index < tank.getTanks(); index++) {
                total += tank.getFluidInTank(index).getAmount();
            }
            return total;
        }

        // -----------------------------------------------------------------------------------------
        // Finish
        // -----------------------------------------------------------------------------------------

        private void finish() {
            drainTowerOutputs();
            bankFluid(towerFluidIn.tank);
            for (FluidHatchPartMachine hatch : reactorFluidIns) bankFluid(hatch.tank);
            for (FluidHatchPartMachine hatch : reactorFluidOuts) bankFluid(hatch.tank);
            bankItems(brewery.importItems);
            bankFluid(brewery.importFluids);
            drainAll(brewery.exportFluids);
            bankItems(mixer.importItems);
            bankFluid(mixer.importFluids);
            drainAll(mixer.exportFluids);
            bankItems(chemicalReactor.importItems);
            bankFluid(chemicalReactor.importFluids);
            drainAll(chemicalReactor.exportFluids);
            bankItems(chemicalReactor.exportItems);
            bankFluid(turbine.importFluids);
            if (reactorSource != null) bankItems(reactorSource.exportItems);

            int methanol = s.fluidCount(methanolId) - methanolBefore;
            int rawVinegar = s.fluidCount(rawWoodVinegarId) - rawVinegarBefore;
            int woodVinegar = s.fluidCount(woodVinegarId) - woodVinegarBefore;
            int calcimine = s.fluidCount(calcimineId) - calcimineBefore;
            int calcite = calciteBefore - s.count(calciteId);
            int charcoal = s.count(CHARCOAL_ID) - charcoalBefore;
            int steam = steamBefore - s.fluidCount(STEAM_ID);
            int water = waterBefore - s.fluidCount(WATER_ID);

            h.assertTrue(methanol >= REQUIRED_METHANOL,
                    "CampaignMethanol must bank at least " + REQUIRED_METHANOL
                            + " mB real GTM methanol, found " + methanol);
            h.assertTrue(rawVinegar >= 500, "The dry stage must leave at least 500 mB raw wood "
                    + "vinegar banked, found " + rawVinegar);
            h.assertTrue(woodVinegar >= 200, "The purification stage must leave at least 200 mB "
                    + "wood vinegar banked, found " + woodVinegar);
            h.assertTrue(calcimine >= 400, "The mixer must leave at least 400 mB calcimine, found "
                    + calcimine);
            h.assertTrue(calcite == MIN_CALCITE, "Exactly 5 calcite dust must be consumed, found "
                    + calcite);
            h.assertTrue(charcoal >= 56, "Seven dry batches must bank 56 charcoal, found "
                    + charcoal);
            h.assertTrue(methanolFractionated == methanol,
                    "The fractionated methanol ledger must close, observed "
                            + methanolFractionated + " -> " + methanol);

            if (towerSource != null) {
                bankItems(towerSource.importItems);
                bankItems(towerSource.exportItems);
            }

            GTCEu.LOGGER.info("CampaignMethanol complete: {} mB real GTM methanol banked ({} mB "
                            + "required, {} mB conserved), rawVinegar={} woodVinegar={} "
                            + "calcimine={} charcoal={} calciteConsumed={} waterConsumed={} mB "
                            + "steamConsumed={} mB saplingsConsumed={} quicklimeConsumed={} "
                            + "lvCircuits {} -> {}",
                    methanol, REQUIRED_METHANOL, methanol - REQUIRED_METHANOL, rawVinegar,
                    woodVinegar, calcimine, charcoal, calcite, water, steam, saplingsTaken,
                    quicklimeTaken, lvCircuitsBefore,
                    s.count(itemId(GTItems.ELECTRONIC_CIRCUIT_LV.get())));
        }

        // -----------------------------------------------------------------------------------------
        // Small shared helpers
        // -----------------------------------------------------------------------------------------

        private ItemStack craft(String id, int count) {
            ItemStack stack = s.make(id, count);
            require(stack != null && !stack.isEmpty() && stack.getCount() == count,
                    "CampaignStock.make(" + id + ", " + count + ") returned " + stack);
            return stack;
        }

        private <T> T machine(BlockPos pos, Class<T> type, String label) {
            return CoalTestRig.machine(h, pos, type, label);
        }

        /**
         * Snapshots the recipe the machine is applying right now. Every polling callback of a batch
         * calls this, because GTM clears {@code lastRecipe} as soon as the logic goes idle: reading
         * it only at the finish instant rejected outputs the machines had really produced. The
         * first working observation wins, since that is the recipe the machine set up and the
         * temperature at which the production heat law sized the batch.
         */
        private void captureApplied(RecipeLogic logic, int temperature) {
            if (applied != null || !logic.isWorking()) return;
            GTRecipe recipe = logic.getLastRecipe();
            if (recipe == null) return;
            applied = new Applied(recipe.getId(), recipe.duration,
                    recipe.getInputEUt().getTotalEU(), HeatTestRig.heatInputOf(recipe),
                    recipe.parallels, temperature);
        }

        /** The snapshot of the batch that just ran, matched against the full recipe id. */
        private Applied requireApplied(ResourceLocation id, String label) {
            require(applied != null, label + " never exposed a working " + id + " recipe");
            require(id.equals(applied.id()), label + " applied " + applied.id() + " instead of "
                    + id + " (namespace " + id.getNamespace() + ", path " + id.getPath() + ")");
            return applied;
        }

        /** The recipe as the loaded recipe manager declares it, before any runtime modifier. */
        private GTRecipe loadedRecipe(ResourceLocation id) {
            GTRecipe loaded = (GTRecipe) h.getLevel().getRecipeManager().byKey(id).orElse(null);
            require(loaded != null, "The loaded recipe manager has no GT recipe " + id);
            return loaded;
        }

        /**
         * The runtime ticks of a native heat batch: the loaded ticks stand unless the executing
         * machine sat more than 200 K above the loaded required temperature, where every further
         * 200 K removes another 10% (the production {@code ThermalOverclock.temperatureBonus} /
         * {@code acceleratedDuration} law evaluated at the observed execution temperature).
         */
        private static int heatTicks(int loadedTicks, int requiredKelvin, int temperature) {
            int bonus = temperature <= requiredKelvin ? 0
                    : (temperature - requiredKelvin) / TEMPERATURE_BONUS_STEP;
            if (bonus <= 0) return loadedTicks;
            return Math.max(1, (int) (loadedTicks * Math.pow(TEMPERATURE_DURATION_FACTOR, bonus)));
        }

        private void requireRecipe(SimpleTieredMachine machine, ResourceLocation id, int ticks,
                long eut, String label) {
            Applied observed = requireApplied(id, label);
            require(observed.ticks() == ticks, label + " must take " + ticks + " ticks for " + id
                    + ", applied " + observed.ticks() + "; " + describe(machine));
            require(observed.euPerTick() == eut, label + " must draw " + eut + " EU/t for " + id
                    + ", applied " + observed.euPerTick() + "; " + describe(machine));
            require(observed.parallels() == 1, label + " must run one " + id + " parallel, applied "
                    + observed.parallels() + "; " + describe(machine));
        }

        private void requireRecipe(HeatDistillationTowerMachine machine, ResourceLocation id,
                int ticks, long heatPerTick, int kelvin, String label) {
            requireHeatRecipe(id, ticks, heatPerTick, kelvin, requireApplied(id, label),
                    label + "; " + describe(machine));
        }

        private void requireRecipe(HeatChemicalReactorMachine machine, ResourceLocation id,
                int ticks, long heatPerTick, int kelvin, String label) {
            requireHeatRecipe(id, ticks, heatPerTick, kelvin, requireApplied(id, label),
                    label + "; " + describe(machine));
        }

        /**
         * Checks one native heat batch against its loaded definition and its working snapshot. The
         * loaded HU/t, required temperature and ticks stay the recipe's own values; only the applied
         * ticks follow the production heat law, which is why a bank hot enough for the temperature
         * bonus legitimately finishes the batch in fewer ticks than the loaded definition.
         */
        private void requireHeatRecipe(ResourceLocation id, int ticks, long heatPerTick, int kelvin,
                Applied observed, String label) {
            GTRecipe loaded = loadedRecipe(id);
            require(loaded.duration == ticks, label + " is loaded with " + loaded.duration
                    + " ticks for " + id + ", expected " + ticks);
            long loadedHeat = HeatTestRig.heatInputOf(loaded);
            require(loadedHeat == heatPerTick, label + " is loaded with " + loadedHeat
                    + " HU/t for " + id + ", expected " + heatPerTick);
            var condition = HeatTestRig.temperatureCondition(loaded);
            require(condition != null, label + " is loaded without a temperature condition; " + id);
            require(condition.getMinKelvin() == kelvin, label + " is loaded for "
                    + condition.getMinKelvin() + " K, expected " + kelvin + " K for " + id);
            require(observed.heatPerTick() == heatPerTick && observed.euPerTick() == 0,
                    label + " applied " + observed.heatPerTick() + " HU/t and "
                            + observed.euPerTick() + " EU/t for " + id + ", expected "
                            + heatPerTick + " HU/t at 0 EU/t");
            require(observed.parallels() == 1, label + " applied " + observed.parallels()
                    + " parallels for " + id + ", expected one");
            int expected = heatTicks(ticks, kelvin, observed.temperature());
            require(observed.ticks() == expected, label + " applied " + observed.ticks()
                    + " ticks for " + id + " at " + observed.temperature() + " K, the production "
                    + "temperature bonus gives " + expected + " from the loaded " + ticks
                    + " ticks at " + kelvin + " K");
        }

        private static String describe(SimpleTieredMachine machine) {
            var logic = machine.getRecipeLogic();
            GTRecipe last = logic.getLastRecipe();
            return logic.getStatus() + (last == null ? "" : " " + last.getId().getPath()) + " "
                    + logic.getProgress() + "/" + logic.getMaxProgress();
        }

        private static String describe(HeatDistillationTowerMachine machine) {
            var logic = machine.getRecipeLogic();
            return "formed=" + machine.isFormed() + " HU=" + machine.getHeatStored() + "/"
                    + machine.getHeatCapacity() + " T=" + machine.getTemperature() + "K "
                    + logic.getStatus() + " " + logic.getProgress() + "/" + logic.getMaxProgress();
        }

        private static String describe(HeatChemicalReactorMachine machine) {
            var logic = machine.getRecipeLogic();
            return "formed=" + machine.isFormed() + " HU=" + machine.getHeatStored() + "/"
                    + machine.getHeatCapacity() + " T=" + machine.getTemperature() + "K "
                    + logic.getStatus() + " " + logic.getProgress() + "/" + logic.getMaxProgress();
        }

        private static String describe(HeatSourceMachine source) {
            var heat = source.getHeatContainer();
            return "source HU=" + heat.getHeatStored() + "/" + heat.getHeatCapacity() + " T="
                    + heat.getTemperature() + "K max=" + heat.getMaxTemperature() + "K";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Static helpers
    // ---------------------------------------------------------------------------------------------

    private static final class SaplingStock {
        private final String id;
        private int remaining;

        private SaplingStock(String id, int remaining) {
            this.id = id;
            this.remaining = remaining;
        }
    }

    private static List<SaplingStock> saplingStocks(CampaignStock s) {
        List<SaplingStock> stocks = new ArrayList<>();
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
            if (key == null) continue;
            if (!new ItemStack(item).is(ItemTags.SAPLINGS)) continue;
            int held = s.count(key.toString());
            if (held > 0) stocks.add(new SaplingStock(key.toString(), held));
        }
        return stocks;
    }

    private static boolean recipeLoaded(GameTestHelper h, ResourceLocation id) {
        return h.getLevel().getRecipeManager().byKey(id).isPresent();
    }

    private static ResourceLocation customId(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("Empty item has no registry id");
        }
        return itemId(stack.getItem());
    }

    private static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) throw new IllegalStateException("Unregistered item " + item);
        return key.toString();
    }

    private static String fluidId(Fluid fluid) {
        ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fluid);
        if (key == null) throw new IllegalStateException("Unregistered fluid " + fluid);
        return key.toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
