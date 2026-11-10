package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

import static dev.stellarquantum.steam.gametest.CampaignPhenolicSupport.fluidAmount;
import static dev.stellarquantum.steam.gametest.CampaignPhenolicSupport.itemAmount;

/**
 * The phenolic chemistry epoch of the isolated circuit campaign: a real native-HU chain from
 * methanol to exactly one GT {@code PHENOLIC_BOARD}.
 *
 * <p>The stage first appends {@link CampaignMethanol}, so exactly 1000 mB of real methanol is
 * banked. It then reuses the paid {@link CampaignHeat} heat chemical reactor at {@code (14,3,30)}
 * and adds the second real single-tank fluid input and second real single-tank fluid output the
 * chain needs (crafting and placing the ULV hatches through the shared bank, over free casing
 * cells). CampaignMethanol replaced the reactor's baseline dense-lead lava source with a
 * dense-lead coal source, so this stage recovers that coal source's actual item and contents,
 * takes the paid LV heat hatch off first (preserving its actual item), crafts and places the paid
 * dense-lead lava source, refuels it from natural lava or the tower's earned creosote, waits for
 * it to preheat to 673 K without the hatch and only then reconnects the recovered LV hatch. The
 * LV hatch and the lava source each store 2048 HU at 16 HU/t, pooling to the 4096 HU buffer the
 * batches need; no MV hatch is crafted. No heat, temperature, energy or output is ever set
 * directly.</p>
 *
 * <p>Chain (every value from {@link PhenolicTrial}'s loaded recipes):</p>
 * <ol>
 *     <li>{@code heat_chemical/phenolic/formaldehyde}: 16 real silver dust (not consumed) plus
 *     1000 mB methanol becomes 100 mB formaldehyde and 200 mB hydrogen at 573 K, 20 HU/t, 100 t.</li>
 *     <li>{@code heat_chemical/phenolic/resin}: 1000 mB raw coal tar plus the 100 mB formaldehyde
 *     becomes 250 mB phenolic resin at 623 K, 25 HU/t, 300 t.</li>
 *     <li>{@code assembler/phenolic/impregnated_substrate}: a real crafted steam-powered LV
 *     assembler turns 1 coated board (crafted from an actually earned sealed wood plate), 8 copper
 *     foils, 4 red-alloy ingots and 4 tin ingots into 2 impregnated substrates at 30 EU/t, 100 t.</li>
 *     <li>{@code heat_chemical/phenolic/board}: 1 substrate plus the 250 mB resin becomes exactly
 *     one GT phenolic board at 648 K, 30 HU/t, 200 t.</li>
 * </ol>
 * <p>The 16 silver dust catalyst is earned honestly: a real vanilla furnace smelts cobblestone into
 * stone, the real {@code steel_mortar} tool is crafted, and the loaded {@code mortar_grind_silver}
 * workbench recipe converts 16 banked silver ingots into 16 silver dust. The catalyst stays in a
 * real item input bus; the board is banked for {@link CampaignMvParts} and one substrate is left
 * over, exactly as the campaign contract requires.</p>
 */
public final class CampaignPhenolicChemistry {

    /** The paid heat reactor CampaignHeat built and already ran for the 48 LV circuits. */
    private static final BlockPos REACTOR = new BlockPos(14, 3, 30);

    /** Disjoint corner of the 64x64 workshop, clear of the heat, ore, industry and MV rigs. */
    private static final BlockPos RIG_TURBINE = new BlockPos(58, 3, 55);
    private static final BlockPos RIG_ASSEMBLER = new BlockPos(58, 3, 56);
    private static final BlockPos FURNACE = new BlockPos(60, 3, 55);

    private static final int CATALYST_SILVER = 16;
    private static final int METHANOL_MB = 1000;
    private static final int RAW_TAR_MB = 1000;
    private static final int FORMALDEHYDE_MB = 100;
    private static final int HYDROGEN_MB = 200;
    private static final int RESIN_MB = 250;
    private static final int COPPER_FOIL = 8;
    private static final int RED_ALLOY_INGOTS = 4;
    private static final int TIN_INGOTS = 4;
    private static final int STONE_BATCH = 16;
    /** The 16 stone smelts need two coal; the third is margin against the final-tick fuel order. */
    private static final int COAL_BATCH = 3;
    private static final int STONE_PER_MORTAR = 5;

    private static final int LEAD_TEMP = 673;
    /**
     * The paid dense-lead lava source CampaignHeat's baseline rig uses: 2048 HU of storage at a
     * steady 16 HU/t at 673 K. Pooled with the paid LV heat hatch (also 2048 HU) it gives the
     * reactor a 4096 HU buffer, which carries the 300-t/25 HU/t resin (net 2700 HU), 200-t/30 HU/t
     * board (net 2800 HU) and 100-t/20 HU/t formaldehyde (net 400 HU) batches.
     */
    private static final long LEAD_SOURCE_RATE = 16L;
    /**
     * One lava ignition costs 100 mB, and a dense source spends two of its 100 fuel ticks per
     * 12-tick heating step, so one ignition covers 600 ticks. The refill below always pays for at
     * least ten ignitions, which outlast the whole epoch (the stone-smelting wait alone is longer
     * than one ignition).
     */
    private static final int REQUIRED_SOURCE_IGNITIONS = 10;

    private CampaignPhenolicChemistry() {}

    public static void append(GameTestSequence q, CampaignStock s) {
        // The independently owned methanol stage runs first and earns the real 1000 mB feed.
        CampaignMethanol.append(q, s);

        Stage[] stage = new Stage[1];
        CampaignPhenolicSupport.Steps c = new CampaignPhenolicSupport.Steps(q, s.h);
        c.exec(() -> {
            try {
                stage[0] = Stage.build(s);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignPhenolicChemistry could not build the phenolic epoch", failure);
                throw new IllegalStateException("CampaignPhenolicChemistry setup: " + failure.getMessage(),
                        failure);
            }
        });
        c.waitFor("16 real stone from the vanilla furnace", () -> stage[0].stoneDone());
        c.exec(() -> stage[0].obtainSilverCatalyst());
        c.waitFor("the disconnected lava source to cool to ambient", () -> {
            var source = stage[0].source;
            GameTestServerClock.allowFastCurrentTick(s.h.getLevel().getServer());
            s.h.assertTrue(source.getFuelMaxBurnTime() == 0 && source.getHeatContainer().getTemperature()
                            == HeatSourceMachine.AMBIENT_TEMPERATURE,
                    "Waiting for the old ignition to finish and the source to cool: "
                            + CampaignPhenolicSupport.describeSource(source));
        });
        c.exec(() -> {
            stage[0].beginPhase("lava source preheat");
            Stage.ensureSourceFuel(s, stage[0].source);
        });
        // The user requires the source preheat BEFORE the recovered LV hatch is reinstalled.
        c.waitFor("the paid lead lava source to preheat to 673 K", () -> stage[0].sourcePreheated());
        c.exec(() -> stage[0].installHeatHatch());
        c.waitFor("the paid reactor source and hatch at 673 K", () -> stage[0].reactorHot());
        c.waitFor("the heat store for formaldehyde", () -> stage[0].storeReady(100, 20L));
        c.exec(() -> stage[0].startFormaldehyde());
        c.waitFor("100 mB formaldehyde and 200 mB hydrogen", () -> stage[0].formaldehydeDone());
        c.exec(() -> stage[0].finishFormaldehyde());
        c.waitFor("the heat store for phenolic resin", () -> stage[0].storeReady(300, 25L));
        c.exec(() -> stage[0].startResin());
        c.waitFor("250 mB phenolic resin", () -> stage[0].resinDone());
        c.exec(() -> stage[0].finishResin());
        c.exec(() -> stage[0].startSubstrate());
        c.waitFor("two impregnated substrates", () -> stage[0].substrateDone());
        c.exec(() -> stage[0].finishSubstrate());
        c.waitFor("the heat store for the phenolic board", () -> stage[0].storeReady(200, 30L));
        c.exec(() -> stage[0].startBoard());
        c.waitFor("one real phenolic board", () -> stage[0].boardDone());
        c.exec(() -> stage[0].finishBoard());
        c.exec(() -> stage[0].finish());
    }

    private static final class Stage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final HeatChemicalReactorMachine reactor;
        private final HeatSourceMachine source;
        private final long sourceRate;
        private final SimpleGeneratorMachine turbine;
        private final SimpleTieredMachine assembler;
        private final FurnaceBlockEntity furnace;
        private final List<ItemBusPartMachine> itemIns;
        private final List<ItemBusPartMachine> itemOuts;
        private final List<FluidHatchPartMachine> fluidIns;
        private final List<FluidHatchPartMachine> fluidOuts;

        private final int rawTarBefore;
        private final int methanolBefore;
        private final int formaldehydeBefore;
        private final int hydrogenBefore;
        private final int resinBefore;
        private final int sealedWoodBefore;
        private final int stickyResinBefore;
        private final int silverIngotBefore;
        private final int copperFoilBefore;
        private final int redAlloyBefore;
        private final int tinBefore;
        private final int cobbleBefore;
        private final int coalBefore;
        private final int furnaceBefore;
        private final int steamBefore;
        private final int boardBefore;
        private final int substrateBefore;

        private String phase = "";
        private int phaseTicks;
        private int steamDrawn;
        private int turbineLevel = -1;
        private int steelBeforeMortar;
        private boolean catalystLoaded;
        /** The actual LV heat hatch item taken off before the lava-source swap, reinstalled later. */
        private ItemStack recoveredHatch = ItemStack.EMPTY;
        /**
         * The recipe the current phase actually applied, captured while the machine still worked.
         * GTM clears {@code getLastRecipe()} at idle, so every finish audit reads this local
         * snapshot; it is cleared before each phase load so an earlier batch can never be reused.
         */
        private GTRecipe applied;

        private Stage(CampaignStock s, HeatChemicalReactorMachine reactor, HeatSourceMachine source,
                      long sourceRate, SimpleGeneratorMachine turbine, SimpleTieredMachine assembler,
                      FurnaceBlockEntity furnace, List<ItemBusPartMachine> itemIns,
                      List<ItemBusPartMachine> itemOuts, List<FluidHatchPartMachine> fluidIns,
                      List<FluidHatchPartMachine> fluidOuts, int rawTarBefore, int methanolBefore,
                      int formaldehydeBefore, int hydrogenBefore, int resinBefore, int sealedWoodBefore,
                      int stickyResinBefore, int silverIngotBefore, int copperFoilBefore,
                      int redAlloyBefore, int tinBefore, int cobbleBefore, int coalBefore,
                      int furnaceBefore, int steamBefore, int boardBefore, int substrateBefore) {
            this.s = s;
            this.h = s.h;
            this.reactor = reactor;
            this.source = source;
            this.sourceRate = sourceRate;
            this.turbine = turbine;
            this.assembler = assembler;
            this.furnace = furnace;
            this.itemIns = itemIns;
            this.itemOuts = itemOuts;
            this.fluidIns = fluidIns;
            this.fluidOuts = fluidOuts;
            this.rawTarBefore = rawTarBefore;
            this.methanolBefore = methanolBefore;
            this.formaldehydeBefore = formaldehydeBefore;
            this.hydrogenBefore = hydrogenBefore;
            this.resinBefore = resinBefore;
            this.sealedWoodBefore = sealedWoodBefore;
            this.stickyResinBefore = stickyResinBefore;
            this.silverIngotBefore = silverIngotBefore;
            this.copperFoilBefore = copperFoilBefore;
            this.redAlloyBefore = redAlloyBefore;
            this.tinBefore = tinBefore;
            this.cobbleBefore = cobbleBefore;
            this.coalBefore = coalBefore;
            this.furnaceBefore = furnaceBefore;
            this.steamBefore = steamBefore;
            this.boardBefore = boardBefore;
            this.substrateBefore = substrateBefore;
        }

        private static Stage build(CampaignStock s) {
            GameTestHelper h = s.h;
            h.assertTrue(PhenolicTrial.enabled(),
                    "The phenolic chemistry epoch needs -D" + PhenolicTrial.PROPERTY + "=true");
            assertRecipes(h);

            String phenolicBoard = CampaignPhenolicSupport.phenolicBoardId();
            String substrate = CampaignPhenolicSupport.substrateId();
            h.assertTrue(s.count(phenolicBoard) == 0,
                    "The phenolic epoch must start with zero phenolic boards, found " + s.count(phenolicBoard));
            h.assertTrue(s.count(substrate) == 0,
                    "The phenolic epoch must start with zero impregnated substrates, found "
                            + s.count(substrate));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.phenolicResinId()) == 0,
                    "The phenolic epoch must start with zero phenolic resin");
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.formaldehydeId()) == 0,
                    "The phenolic epoch must start with zero formaldehyde");
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.hydrogenId()) == 0,
                    "The phenolic epoch must start with zero hydrogen");
            h.assertTrue(s.count(CampaignPhenolicSupport.sealedWoodPlateId()) >= 1,
                    "The phenolic epoch needs one earned sealed wood plate beyond CampaignHeat's 48; "
                            + "CampaignIndustry must seal at least one extra plate, found "
                            + s.count(CampaignPhenolicSupport.sealedWoodPlateId()));

            HeatChemicalReactorMachine reactor = CampaignPhenolicSupport.machine(h, REACTOR,
                    HeatChemicalReactorMachine.class, "paid heat chemical reactor");
            h.assertTrue(reactor.isFormed(), "The CampaignHeat reactor must still be formed: "
                    + CampaignPhenolicSupport.describe(reactor));

            // A prior stage may have left its own intermediates in the shared reactor; move every
            // real remainder back into the shared bank before this stage's exact charges.
            List<ItemBusPartMachine> existingItems = new ArrayList<>(CampaignPhenolicSupport.itemInputs(reactor));
            existingItems.addAll(CampaignPhenolicSupport.itemOutputs(reactor));
            List<FluidHatchPartMachine> existingFluids = new ArrayList<>(CampaignPhenolicSupport.fluidInputs(reactor));
            existingFluids.addAll(CampaignPhenolicSupport.fluidOutputs(reactor));
            CampaignPhenolicSupport.clearPorts(s, existingItems, existingFluids);

            addMissingFluidPorts(s, reactor);

            // The cleanup above also banks any raw feed that a prior stage left in the shared
            // reactor, so the two earned feeds are checked against the now-fully-banked state.
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.rawCoalTarId()) >= RAW_TAR_MB,
                    "CampaignDryDistillation must bank " + RAW_TAR_MB + " mB of real raw coal tar, found "
                            + s.fluidCount(CampaignPhenolicSupport.rawCoalTarId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.methanolId()) >= METHANOL_MB,
                    "CampaignMethanol must bank " + METHANOL_MB + " mB of real methanol, found "
                            + s.fluidCount(CampaignPhenolicSupport.methanolId()));

            // Read the real port parts while the reactor is still formed: restoring the baseline
            // lava source takes the paid LV heat hatch off (which unforms the structure) until the
            // hatch reconnects after the source preheat.
            List<ItemBusPartMachine> itemIns = CampaignPhenolicSupport.itemInputs(reactor);
            List<ItemBusPartMachine> itemOuts = CampaignPhenolicSupport.itemOutputs(reactor);
            List<FluidHatchPartMachine> fluidIns = CampaignPhenolicSupport.fluidInputs(reactor);
            List<FluidHatchPartMachine> fluidOuts = CampaignPhenolicSupport.fluidOutputs(reactor);
            h.assertTrue(itemIns.size() >= 2,
                    "The reactor needs two separate item input buses (catalyst + substrate), found "
                            + itemIns.size());
            h.assertTrue(itemOuts.size() >= 1,
                    "The reactor needs an item output bus, found " + itemOuts.size());
            h.assertTrue(fluidIns.size() >= 2,
                    "The reactor needs two separate single-tank fluid inputs, found " + fluidIns.size());
            h.assertTrue(fluidOuts.size() >= 2,
                    "The reactor needs two separate single-tank fluid outputs (formaldehyde + hydrogen), "
                            + "found " + fluidOuts.size());

            ItemStack[] recoveredHatch = new ItemStack[1];
            HeatSourceMachine source = restoreLeadLavaSource(s, recoveredHatch);
            HeatSourceProfile profile = source.getProfile();
            h.assertTrue(profile.dense() && profile.kind() == HeatSourceProfile.Kind.LAVA,
                    "The reactor must carry the paid dense lead lava source, found " + profile);
            h.assertTrue(profile.maxTemperature() == LEAD_TEMP,
                    "The paid reactor source must reach exactly " + LEAD_TEMP + " K, found " + profile);
            long sourceRate = CampaignPhenolicSupport.heatSourceRate(profile);
            h.assertTrue(sourceRate == LEAD_SOURCE_RATE,
                    "The paid reactor source must generate " + LEAD_SOURCE_RATE + " HU/t, found "
                            + sourceRate + " for " + profile);

            SimpleGeneratorMachine turbine = CampaignPhenolicSupport.placeGenerator(s, RIG_TURBINE,
                    CampaignPhenolicSupport.machineId(GTMachines.STEAM_TURBINE[GTValues.LV]));
            SimpleTieredMachine assembler = CampaignPhenolicSupport.placeProcessor(s, RIG_ASSEMBLER,
                    CampaignPhenolicSupport.machineId(GTMachines.ASSEMBLER[GTValues.LV]), Direction.NORTH);
            CampaignPhenolicSupport.aim(s, turbine, assembler, Direction.SOUTH, "LV assembler");
            h.assertTrue(assembler.importItems.getSlots() >= 4,
                    "The LV assembler needs four separate item input slots for the substrate recipe, found "
                            + assembler.importItems.getSlots());

            int cobbleBefore = s.count(CampaignPhenolicSupport.COBBLESTONE);
            int coalBefore = s.count(CampaignPhenolicSupport.COAL);
            int furnaceBefore = s.count(CampaignPhenolicSupport.FURNACE);
            // CampaignHeat's 48 coated boards exhaust the initial copper foil, so the substrate's
            // solids are topped up through the real workbench before the ledger baseline is read.
            CampaignPhenolicSupport.ensureStock(s, CampaignPhenolicSupport.copperFoilId(), COPPER_FOIL);
            CampaignPhenolicSupport.ensureStock(s, CampaignPhenolicSupport.redAlloyIngotId(),
                    RED_ALLOY_INGOTS);
            CampaignPhenolicSupport.ensureStock(s, CampaignPhenolicSupport.tinIngotId(), TIN_INGOTS);
            FurnaceBlockEntity furnace = placeFurnace(s);
            Stage stage = new Stage(s, reactor, source, sourceRate, turbine, assembler, furnace,
                    itemIns, itemOuts, fluidIns, fluidOuts,
                    s.fluidCount(CampaignPhenolicSupport.rawCoalTarId()),
                    s.fluidCount(CampaignPhenolicSupport.methanolId()),
                    s.fluidCount(CampaignPhenolicSupport.formaldehydeId()),
                    s.fluidCount(CampaignPhenolicSupport.hydrogenId()),
                    s.fluidCount(CampaignPhenolicSupport.phenolicResinId()),
                    s.count(CampaignPhenolicSupport.sealedWoodPlateId()),
                    s.count(CampaignPhenolicSupport.stickyResinId()),
                    s.count(CampaignPhenolicSupport.silverIngotId()),
                    s.count(CampaignPhenolicSupport.copperFoilId()),
                    s.count(CampaignPhenolicSupport.redAlloyIngotId()),
                    s.count(CampaignPhenolicSupport.tinIngotId()),
                    cobbleBefore, coalBefore, furnaceBefore,
                    s.fluidCount(CampaignPhenolicSupport.STEAM),
                    s.count(phenolicBoard), s.count(substrate));
            GTCEu.LOGGER.info("CampaignPhenolicChemistry is running the paid reactor at {} with {} fluid "
                            + "inputs / {} outputs and a real S-steam LV assembler at {}",
                    REACTOR, fluidIns.size(), fluidOuts.size(), RIG_ASSEMBLER);
            stage.recoveredHatch = recoveredHatch[0] == null ? ItemStack.EMPTY : recoveredHatch[0];
            return stage;
        }

        // ---------------------------------------------------------------------------------------
        // Real setup
        // ---------------------------------------------------------------------------------------

        /** Adds only the missing single-tank ports, paying for each through the shared bank. */
        private static void addMissingFluidPorts(CampaignStock s, HeatChemicalReactorMachine reactor) {
            List<BlockPos> used = new ArrayList<>();
            int inputs = CampaignPhenolicSupport.partCount(reactor, PartAbility.IMPORT_FLUIDS);
            while (inputs < 2) {
                BlockPos pos = CampaignPhenolicSupport.freeFluidPortCell(s.h, REACTOR, used);
                s.h.assertTrue(pos != null, "No free reactor casing cell for a second fluid input");
                used.add(pos);
                ItemStack hatch = CampaignPhenolicSupport.craft(s,
                        CampaignPhenolicSupport.machineId(GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV]), 1);
                CampaignPhenolicSupport.place(s.h, pos, hatch, Direction.NORTH);
                inputs++;
            }
            int outputs = CampaignPhenolicSupport.partCount(reactor, PartAbility.EXPORT_FLUIDS);
            while (outputs < 2) {
                BlockPos pos = CampaignPhenolicSupport.freeFluidPortCell(s.h, REACTOR, used);
                s.h.assertTrue(pos != null, "No free reactor casing cell for a second fluid output");
                used.add(pos);
                ItemStack hatch = CampaignPhenolicSupport.craft(s,
                        CampaignPhenolicSupport.machineId(GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV]), 1);
                CampaignPhenolicSupport.place(s.h, pos, hatch, Direction.NORTH);
                outputs++;
            }
            s.h.assertTrue(reactor.checkPatternWithLock() && reactor.isFormed(),
                    "The reactor must reform with the added real fluid ports: "
                            + CampaignPhenolicSupport.describe(reactor));
        }

        /**
         * Restores the paid dense-lead lava source the baseline CampaignHeat rig built under this
         * reactor. CampaignMethanol replaced it with a dense-lead coal source, so the coal source
         * item and every real item it still holds are recovered first, the paid LV heat hatch is
         * taken off next (its actual item is preserved for the reconnect), and only then is the
         * paid dense-lead lava source crafted, placed and read back. Both paths pay for fuel
         * when the catalyst is ready, after the vanilla furnace has finished smelting its stone.
         */
        private static HeatSourceMachine restoreLeadLavaSource(CampaignStock s,
                ItemStack[] recoveredHatch) {
            GameTestHelper h = s.h;
            BlockPos hatchPos = CampaignPhenolicSupport.reactorHeatHatchPos(REACTOR);
            BlockPos sourcePos = CampaignPhenolicSupport.reactorSourcePos(REACTOR);

            // Only the paid LV heat input hatch is allowed: no MV upgrade and no fake hatch.
            HeatHatchMachine hatch = CampaignPhenolicSupport.reactorHeatHatch(h, REACTOR);
            h.assertTrue(hatch.getTier() == GTValues.LV && !hatch.isExport,
                    "The reactor must keep its paid LV heat input hatch, found tier " + hatch.getTier());
            h.assertTrue(HeatHatchMachine.capacityForTier(hatch.getTier()) == HeatHatchMachine.HEAT_CAPACITY,
                    "The paid LV heat hatch must hold its real " + HeatHatchMachine.HEAT_CAPACITY
                            + " HU, found " + HeatHatchMachine.capacityForTier(hatch.getTier()));

            HeatSourceMachine existing = CampaignPhenolicSupport.reactorSource(h, REACTOR);
            ItemStack hatchItem = new ItemStack(h.getBlockState(hatchPos).getBlock().asItem());
            h.assertTrue(hatchItem.is(ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].asStack().getItem()),
                    "The reactor heat hatch item must stay the paid LV input hatch, found " + hatchItem);
            h.setBlock(hatchPos, Blocks.AIR.defaultBlockState());
            recoveredHatch[0] = hatchItem;
            if (existing instanceof LavaCombustorMachine lava) {
                // Preserve unburned fuel. Reheating from ambient keeps the lead source's
                // real 10 K increments aligned with its 673 K cap after the earlier long campaign.
                var unused = lava.fuelTank.drainInternal(Integer.MAX_VALUE, FluidAction.EXECUTE);
                if (!unused.isEmpty()) s.putFluid(unused);
                return existing;
            }
            h.assertTrue(existing instanceof CoalCombustorMachine,
                    "The reactor must sit on a paid dense heat source, found "
                            + CampaignPhenolicSupport.describeSource(existing));

            // Recover the retired coal source's real contents, then its actual machine item.
            CoalCombustorMachine coal = (CoalCombustorMachine) existing;
            recoverCoalContents(s, coal);
            ItemStack coalItem = new ItemStack(h.getBlockState(sourcePos).getBlock().asItem());
            h.assertTrue(coalItem.is(ThermalMachines.DENSE_COAL_COMBUSTOR[0].asStack().getItem()),
                    "The retired reactor source must be the paid dense lead coal source, found " + coalItem);


            s.put(coalItem);
            h.setBlock(sourcePos, Blocks.AIR.defaultBlockState());

            // Physically craft, place and read back the paid dense lead lava source.
            ItemStack lavaItem = CampaignPhenolicSupport.craft(s,
                    CampaignPhenolicSupport.machineId(ThermalMachines.DENSE_LAVA_COMBUSTOR[0]), 1);
            CampaignPhenolicSupport.place(h, sourcePos, lavaItem, Direction.NORTH);
            HeatSourceMachine source = CampaignPhenolicSupport.reactorSource(h, REACTOR);
            h.assertTrue(source instanceof LavaCombustorMachine,
                    "The reactor must sit on the paid dense lead lava source, found " + source);
            HeatSourceProfile profile = source.getProfile();
            h.assertTrue(profile.kind() == HeatSourceProfile.Kind.LAVA && profile.dense()
                            && profile.maxTemperature() == LEAD_TEMP
                            && profile.capacity() == HeatHatchMachine.HEAT_CAPACITY,
                    "The reactor source must be the paid dense lead lava source (" + LEAD_TEMP
                            + " K, " + HeatHatchMachine.HEAT_CAPACITY + " HU), found " + profile);
            GTCEu.LOGGER.info("CampaignPhenolicChemistry recovered the paid coal source {} and replaced it "
                            + "with the paid dense lead lava source at {}; the recovered LV heat hatch waits "
                            + "for the {} K preheat", coalItem, sourcePos, LEAD_TEMP);
            return source;
        }

        /** Banks every real item a retired coal source still holds; nothing is voided. */
        private static void recoverCoalContents(CampaignStock s, CoalCombustorMachine coal) {
            for (int pass = 0; pass < 2; pass++) {
                var handler = pass == 0 ? coal.importItems : coal.exportItems;
                for (int slot = 0; slot < handler.getSlots(); slot++) {
                    ItemStack stack = handler.getStackInSlot(slot);
                    if (stack.isEmpty()) continue;
                    ItemStack drained = handler.extractItem(slot, stack.getCount(), false);
                    if (!drained.isEmpty()) s.put(drained);
                }
            }
        }

        /**
         * Refuels the paid reactor lava source only through its real tank, paying from the tower's
         * earned creosote first and then from the campaign's extra natural lava. The lava source
         * burns 100 mB per ignition and a dense source spreads one ignition over 600 ticks, so the
         * {@link #REQUIRED_SOURCE_IGNITIONS} refill outlasts the whole epoch.
         */
        private static void ensureSourceFuel(CampaignStock s, HeatSourceMachine source) {
            if (!(source instanceof LavaCombustorMachine lava)) {
                s.h.fail("The paid reactor heat source must be the dense lead lava combustor, found "
                        + source);
                return;
            }
            FluidStack current = lava.fuelTank.getFluidInTank(0);
            int consumption = LavaCombustorMachine.getFuelToConsumption().getInt(current.getFluid());
            boolean enough = !current.isEmpty() && current.getTag() == null && consumption > 0
                    && current.getAmount() / consumption >= REQUIRED_SOURCE_IGNITIONS;
            if (enough) return;
            if (!current.isEmpty()) {
                FluidStack drained = lava.fuelTank.drainInternal(Integer.MAX_VALUE, FluidAction.EXECUTE);
                if (!drained.isEmpty()) s.putFluid(drained);
            }
            String fuelId = null;
            int wanted = 0;
            if (s.fluidCount(CampaignPhenolicSupport.CREOSOTE) >= 2000) {
                fuelId = CampaignPhenolicSupport.CREOSOTE;
                wanted = Math.min(3000, s.fluidCount(CampaignPhenolicSupport.CREOSOTE));
            } else if (s.fluidCount(CampaignPhenolicSupport.LAVA) >= 800) {
                fuelId = CampaignPhenolicSupport.LAVA;
                wanted = Math.min(1000, s.fluidCount(CampaignPhenolicSupport.LAVA));
            }
            s.h.assertTrue(fuelId != null,
                    "The paid reactor lava source needs a sustainable refill: bank at least 2000 mB "
                            + "of the tower's creosote or 800 mB of lava, or leave at least "
                            + REQUIRED_SOURCE_IGNITIONS + " ignitions in its paid tank");
            FluidStack fuel = s.takeFluid(fuelId, wanted);
            int filled = lava.fuelTank.fillInternal(fuel, FluidAction.EXECUTE);
            s.h.assertTrue(filled == wanted,
                    "The paid reactor lava source rejected " + wanted + " mB of " + fuelId
                            + ", accepted " + filled);
        }

        private static FurnaceBlockEntity placeFurnace(CampaignStock s) {
            ItemStack furnaceItem = s.take(CampaignPhenolicSupport.FURNACE, 1);
            CampaignPhenolicSupport.place(s.h, FURNACE, furnaceItem, Direction.NORTH);
            var found = s.h.getLevel().getBlockEntity(s.h.absolutePos(FURNACE));
            s.h.assertTrue(found instanceof FurnaceBlockEntity,
                    "The real vanilla furnace at " + FURNACE + " must expose its block entity, found " + found);
            FurnaceBlockEntity furnace = (FurnaceBlockEntity) found;
            ItemStack cobble = s.take(CampaignPhenolicSupport.COBBLESTONE, STONE_BATCH);
            s.h.assertTrue(cobble != null && cobble.getCount() == STONE_BATCH && cobble.is(Items.COBBLESTONE),
                    "The bank must supply " + STONE_BATCH + " cobblestone, found " + cobble);
            ItemStack coal = s.take(CampaignPhenolicSupport.COAL, COAL_BATCH);
            s.h.assertTrue(coal != null && coal.getCount() == COAL_BATCH && coal.is(Items.COAL),
                    "The bank must supply " + COAL_BATCH + " coal, found " + coal);
            furnace.setItem(0, cobble);
            furnace.setItem(1, coal);
            furnace.setChanged();
            return furnace;
        }

        // ---------------------------------------------------------------------------------------
        // Silver catalyst: real furnace -> stone -> steel mortar -> mortar-grind silver
        // ---------------------------------------------------------------------------------------

        private void stoneDone() {
            tick();
            FurnaceBlockEntity f = furnace();
            ItemStack input = f.getItem(0);
            ItemStack output = f.getItem(2);
            waitFor(input.isEmpty() && output.getCount() >= STONE_BATCH,
                    "Waiting for " + STONE_BATCH + " real stone, input=" + input + " output=" + output
                            + " fuel=" + f.getItem(1));
        }

        private void obtainSilverCatalyst() {
            beginPhase("silver catalyst");
            FurnaceBlockEntity f = furnace();
            ItemStack stone = f.removeItem(2, STONE_BATCH);
            h.assertTrue(stone.getCount() == STONE_BATCH && stone.is(Items.STONE),
                    "The vanilla furnace must release " + STONE_BATCH + " real stone, found " + stone);
            s.put(stone);
            ItemStack fuelLeft = f.removeItem(1, f.getItem(1).getCount());
            if (!fuelLeft.isEmpty()) s.put(fuelLeft);
            h.assertTrue(f.getItem(0).isEmpty() && f.getItem(2).isEmpty(),
                    "The furnace must consume every cobblestone and release every stone, found "
                            + f.getItem(0) + " / " + f.getItem(2));

            h.assertTrue(s.count(CampaignPhenolicSupport.STONE) >= STONE_PER_MORTAR,
                    "The smelted stone must cover a real mortar (" + STONE_PER_MORTAR + " stone), found "
                            + s.count(CampaignPhenolicSupport.STONE));

            // Bank one real steel mortar so the mortar-grind recipe resolves a known real tool.
            steelBeforeMortar = s.count(CampaignPhenolicSupport.steelIngotId());
            ItemStack mortar = CampaignPhenolicSupport.craft(s, CampaignPhenolicSupport.STEEL_MORTAR, 1);
            h.assertTrue(mortar.is(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse(
                            CampaignPhenolicSupport.STEEL_MORTAR))),
                    "The bank must craft a real steel mortar, found " + mortar);
            s.put(mortar);

            // 16 real silver ingots -> 16 real silver dust through the loaded mortar-grind recipe.
            ItemStack catalyst = s.make(CampaignPhenolicSupport.SILVER_DUST, CATALYST_SILVER);
            h.assertTrue(catalyst != null && catalyst.getCount() == CATALYST_SILVER
                            && catalyst.is(CampaignPhenolicSupport.silverDustItem()),
                    "The real mortar-grind recipe must return " + CATALYST_SILVER + " silver dust, found "
                            + catalyst);
            h.assertTrue(s.count(CampaignPhenolicSupport.silverDustId()) == 0,
                    "The catalyst must leave the bank for the reactor, found "
                            + s.count(CampaignPhenolicSupport.silverDustId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.silverIngotId())
                            == silverIngotBefore - CATALYST_SILVER,
                    "The silver-ingot ledger must close: " + silverIngotBefore + " -> "
                            + s.count(CampaignPhenolicSupport.silverIngotId()));
            h.assertTrue(steelBeforeMortar - s.count(CampaignPhenolicSupport.steelIngotId()) >= 2,
                    "The real steel mortar craft must spend at least two steel ingots: "
                            + steelBeforeMortar + " -> " + s.count(CampaignPhenolicSupport.steelIngotId()));

            ItemBusPartMachine bus = itemIns.get(0);
            h.assertTrue(bus.getInventory().getStackInSlot(0).isEmpty(),
                    "The catalyst item bus must be empty before loading, found "
                            + bus.getInventory().getStackInSlot(0));
            h.assertTrue(bus.getInventory().insertItem(0, catalyst, false).isEmpty(),
                    "The reactor item input bus rejected the " + CATALYST_SILVER + " silver dust catalyst");
            catalystLoaded = true;
            GTCEu.LOGGER.info("CampaignPhenolicChemistry smelted {} stone and ground {} real silver dust "
                            + "with a crafted steel mortar from {} silver ingots",
                    STONE_BATCH, CATALYST_SILVER, CATALYST_SILVER);
        }

        // ---------------------------------------------------------------------------------------
        // Native HU chain
        // ---------------------------------------------------------------------------------------

        /**
         * Waits for the paid dense-lead lava source to preheat to 673 K on its own, exactly as
         * CampaignHeat's baseline rig does before it places a heat hatch. The paid LV hatch is
         * still off the reactor here, so this is the source's own real temperature, never a set
         * value.
         */
        private void sourcePreheated() {
            tick();
            HeatSourceProfile profile = source.getProfile();
            int maxTemperature = profile.maxTemperature();
            int temperature = source.getHeatContainer().getTemperature();
            long stored = source.getHeatContainer().getHeatStored();
            waitFor(temperature >= maxTemperature && stored > 0,
                    "Waiting for the paid lava source to preheat to " + maxTemperature
                            + " K before the LV heat hatch reconnects, source=" + temperature
                            + " K stored=" + stored + " HU ("
                            + CampaignPhenolicSupport.describeSource(source) + ")");
        }

        /**
         * Reinstalls the actual LV heat hatch item taken off before the lava-source swap, then
         * waits for the reactor to reform so its paid bank charges. Keeps the LV tier: no MV
         * upgrade and no fake hatch.
         */
        private void installHeatHatch() {
            beginPhase("reconnect LV heat hatch");
            h.assertTrue(!recoveredHatch.isEmpty(), "The paid LV heat hatch must be off the reactor during preheat");
            CampaignPhenolicSupport.place(h, CampaignPhenolicSupport.reactorHeatHatchPos(REACTOR),
                    recoveredHatch, Direction.UP);
            recoveredHatch = ItemStack.EMPTY;
            HeatHatchMachine hatch = CampaignPhenolicSupport.reactorHeatHatch(h, REACTOR);
            h.assertTrue(hatch.getTier() == GTValues.LV && !hatch.isExport,
                    "The reactor must reconnect its recovered LV heat input hatch, found tier "
                            + hatch.getTier());
            h.assertTrue(HeatHatchMachine.capacityForTier(hatch.getTier()) == HeatHatchMachine.HEAT_CAPACITY,
                    "The reconnected LV hatch must hold its real " + HeatHatchMachine.HEAT_CAPACITY
                            + " HU, found " + HeatHatchMachine.capacityForTier(hatch.getTier()));
            GTCEu.LOGGER.info("CampaignPhenolicChemistry reconnected the recovered paid LV heat hatch after "
                    + "the dense lead lava source preheated to {} K", LEAD_TEMP);
        }

        private void reactorHot() {
            tick();
            h.assertTrue(reactor.isFormed(), "The reactor must be formed: "
                    + CampaignPhenolicSupport.describe(reactor));
            HeatBank bank = CampaignPhenolicSupport.heatBank(reactor);
            HeatSourceProfile profile = source.getProfile();
            int maxTemperature = profile.maxTemperature();
            int sourceTemperature = source.getHeatContainer().getTemperature();
            boolean fueled = CampaignPhenolicSupport.heatSourceFueled(source);
            waitFor(bank.getTemperature() >= maxTemperature && sourceTemperature >= maxTemperature
                            && fueled,
                    "Waiting for the paid source and hatch at " + maxTemperature + " K, source="
                            + sourceTemperature + " K bank=" + bank.getTemperature() + " K fueled=" + fueled
                            + " (" + CampaignPhenolicSupport.describeSource(source) + ")");
        }

        private void storeReady(int ticks, long heatPerTick) {
            tick();
            long need = Math.max(0L, ticks * (heatPerTick - sourceRate)) + 2L * 10L * sourceRate;
            waitFor(!reactor.getRecipeLogic().isWorking() && store() >= need,
                    "Waiting for the heat store to cover " + ticks + "t at " + heatPerTick + " HU/t with "
                            + sourceRate + " HU/t from the source, store=" + store() + " need=" + need);
        }

        private long store() {
            return CampaignPhenolicSupport.heatBank(reactor).getHeatStored()
                    + source.getHeatContainer().getHeatStored();
        }

        private void startFormaldehyde() {
            beginPhase("formaldehyde");
            applied = null;
            h.assertTrue(catalystLoaded, "The silver dust catalyst must be loaded before formaldehyde");
            h.assertTrue(!reactor.getRecipeLogic().isWorking(),
                    "The reactor must be idle before loading formaldehyde: "
                            + CampaignPhenolicSupport.describe(reactor));
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.methanolId()) == 0,
                    "The reactor fluid inputs must be empty before methanol, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.methanolId()) + " mB methanol");
            h.assertTrue(fluidAmount(fluidOuts, CampaignPhenolicSupport.formaldehydeId()) == 0
                            && fluidAmount(fluidOuts, CampaignPhenolicSupport.hydrogenId()) == 0,
                    "The reactor fluid outputs must be empty before formaldehyde");
            FluidStack methanol = s.takeFluid(CampaignPhenolicSupport.methanolId(), METHANOL_MB);
            h.assertTrue(methanol != null && methanol.getAmount() == METHANOL_MB,
                    "The bank must supply " + METHANOL_MB + " mB of real methanol, found " + methanol);
            h.assertTrue(fill(fluidIns.get(0), methanol) == METHANOL_MB,
                    "The reactor rejected " + METHANOL_MB + " mB of real methanol");
            h.assertTrue(itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()) == CATALYST_SILVER,
                    "The catalyst bus must hold the " + CATALYST_SILVER + " silver dust, found "
                            + itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()));
            h.assertTrue(itemIns.get(1).getInventory().getStackInSlot(0).isEmpty(),
                    "The second item bus must stay empty during formaldehyde, found "
                            + itemIns.get(1).getInventory().getStackInSlot(0));
        }

        private void formaldehydeDone() {
            tick();
            applied = CampaignPhenolicSupport.captureApplied(applied, reactor.getRecipeLogic());
            int formaldehyde = fluidAmount(fluidOuts, CampaignPhenolicSupport.formaldehydeId());
            int hydrogen = fluidAmount(fluidOuts, CampaignPhenolicSupport.hydrogenId());
            waitFor(!reactor.getRecipeLogic().isWorking() && formaldehyde == FORMALDEHYDE_MB
                            && hydrogen == HYDROGEN_MB,
                    "Waiting for " + FORMALDEHYDE_MB + " mB formaldehyde and " + HYDROGEN_MB
                            + " mB hydrogen, found " + formaldehyde + " / " + hydrogen);
        }

        private void finishFormaldehyde() {
            CampaignPhenolicSupport.assertAppliedHeat(h, applied,
                    "heat_chemical/phenolic/formaldehyde", 100, 20L, 573);
            int formaldehyde = CampaignPhenolicSupport.drainFluidToBank(s, fluidOuts,
                    CampaignPhenolicSupport.formaldehydeId());
            int hydrogen = CampaignPhenolicSupport.drainFluidToBank(s, fluidOuts,
                    CampaignPhenolicSupport.hydrogenId());
            h.assertTrue(formaldehyde == FORMALDEHYDE_MB && hydrogen == HYDROGEN_MB,
                    "The formaldehyde batch must release exactly " + FORMALDEHYDE_MB + " / " + HYDROGEN_MB
                            + " mB, drained " + formaldehyde + " / " + hydrogen);
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.methanolId()) == 0,
                    "The recipe must consume all " + METHANOL_MB + " mB of methanol, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.methanolId()));
            h.assertTrue(fluidAmount(fluidOuts, CampaignPhenolicSupport.formaldehydeId()) == 0
                            && fluidAmount(fluidOuts, CampaignPhenolicSupport.hydrogenId()) == 0,
                    "The formaldehyde output hatches must be drained");
            h.assertTrue(itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()) == CATALYST_SILVER,
                    "The 16 silver dust catalyst must survive formaldehyde, found "
                            + itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()));
            GTCEu.LOGGER.info("CampaignPhenolicChemistry ran formaldehyde at 573 K/20 HU/t and banked "
                    + "{} mB formaldehyde + {} mB hydrogen", formaldehyde, hydrogen);
        }

        private void startResin() {
            beginPhase("phenolic resin");
            applied = null;
            h.assertTrue(!reactor.getRecipeLogic().isWorking(),
                    "The reactor must be idle before the resin batch: "
                            + CampaignPhenolicSupport.describe(reactor));
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.rawCoalTarId()) == 0
                            && fluidAmount(fluidIns, CampaignPhenolicSupport.formaldehydeId()) == 0,
                    "Both fluid inputs must be empty before the resin charge");
            FluidStack tar = s.takeFluid(CampaignPhenolicSupport.rawCoalTarId(), RAW_TAR_MB);
            h.assertTrue(tar != null && tar.getAmount() == RAW_TAR_MB,
                    "The bank must supply " + RAW_TAR_MB + " mB of real raw coal tar, found " + tar);
            h.assertTrue(fill(fluidIns.get(0), tar) == RAW_TAR_MB,
                    "The reactor rejected " + RAW_TAR_MB + " mB of real raw coal tar");
            FluidStack formaldehyde = s.takeFluid(CampaignPhenolicSupport.formaldehydeId(), FORMALDEHYDE_MB);
            h.assertTrue(formaldehyde != null && formaldehyde.getAmount() == FORMALDEHYDE_MB,
                    "The bank must supply " + FORMALDEHYDE_MB + " mB of formaldehyde, found " + formaldehyde);
            h.assertTrue(fill(fluidIns.get(1), formaldehyde) == FORMALDEHYDE_MB,
                    "The reactor rejected " + FORMALDEHYDE_MB + " mB of formaldehyde");
        }

        private void resinDone() {
            tick();
            applied = CampaignPhenolicSupport.captureApplied(applied, reactor.getRecipeLogic());
            int resin = fluidAmount(fluidOuts, CampaignPhenolicSupport.phenolicResinId());
            waitFor(!reactor.getRecipeLogic().isWorking() && resin == RESIN_MB,
                    "Waiting for " + RESIN_MB + " mB of phenolic resin, found " + resin);
        }

        private void finishResin() {
            CampaignPhenolicSupport.assertAppliedHeat(h, applied,
                    "heat_chemical/phenolic/resin", 300, 25L, 623);
            int resin = CampaignPhenolicSupport.drainFluidToBank(s, fluidOuts,
                    CampaignPhenolicSupport.phenolicResinId());
            h.assertTrue(resin == RESIN_MB,
                    "The resin batch must release exactly " + RESIN_MB + " mB, drained " + resin);
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.rawCoalTarId()) == 0,
                    "The resin recipe must consume all " + RAW_TAR_MB + " mB of raw coal tar, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.rawCoalTarId()));
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.formaldehydeId()) == 0,
                    "The resin recipe must consume all " + FORMALDEHYDE_MB + " mB of formaldehyde, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.formaldehydeId()));
            h.assertTrue(itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()) == CATALYST_SILVER,
                    "The silver dust catalyst must survive the resin batch");
            GTCEu.LOGGER.info("CampaignPhenolicChemistry condensed {} mB of phenolic resin at 623 K/25 HU/t",
                    resin);
        }

        // ---------------------------------------------------------------------------------------
        // Substrate assembly on the real LV steam turbine / LV assembler pair
        // ---------------------------------------------------------------------------------------

        private void startSubstrate() {
            beginPhase("impregnated substrate");
            applied = null;
            h.assertTrue(!assembler.getRecipeLogic().isWorking(),
                    "The LV assembler must be idle before the substrate batch");
            CampaignPhenolicSupport.aim(s, turbine, assembler, Direction.SOUTH, "LV assembler");
            for (int slot = 0; slot < assembler.importItems.getSlots(); slot++) {
                h.assertTrue(assembler.importItems.getStackInSlot(slot).isEmpty(),
                        "The LV assembler input slot " + slot + " must be empty, found "
                                + assembler.importItems.getStackInSlot(slot));
            }
            ItemStack coated = craftCoatedBoard();
            ItemStack copper = s.take(CampaignPhenolicSupport.copperFoilId(), COPPER_FOIL);
            h.assertTrue(copper != null && copper.getCount() == COPPER_FOIL,
                    "The bank must supply " + COPPER_FOIL + " copper foil, found " + copper);
            ItemStack redAlloy = s.take(CampaignPhenolicSupport.redAlloyIngotId(), RED_ALLOY_INGOTS);
            h.assertTrue(redAlloy != null && redAlloy.getCount() == RED_ALLOY_INGOTS,
                    "The bank must supply " + RED_ALLOY_INGOTS + " red-alloy ingots, found " + redAlloy);
            ItemStack tin = s.take(CampaignPhenolicSupport.tinIngotId(), TIN_INGOTS);
            h.assertTrue(tin != null && tin.getCount() == TIN_INGOTS,
                    "The bank must supply " + TIN_INGOTS + " tin ingots, found " + tin);
            h.assertTrue(assembler.importItems.insertItem(0, coated, false).isEmpty(),
                    "The LV assembler rejected the coated board");
            h.assertTrue(assembler.importItems.insertItem(1, copper, false).isEmpty(),
                    "The LV assembler rejected the copper foil");
            h.assertTrue(assembler.importItems.insertItem(2, redAlloy, false).isEmpty(),
                    "The LV assembler rejected the red-alloy ingots");
            h.assertTrue(assembler.importItems.insertItem(3, tin, false).isEmpty(),
                    "The LV assembler rejected the tin ingots");
        }

        /**
         * Crafts exactly one coated board from a genuinely earned sealed wood plate. Surplus plates
         * are held out of the bank so the campaign always resolves the one-plate shapeless route;
         * they are returned untouched afterwards.
         */
        private ItemStack craftCoatedBoard() {
            int held = s.count(CampaignPhenolicSupport.sealedWoodPlateId());
            h.assertTrue(held >= 1,
                    "The phenolic epoch needs one earned sealed wood plate beyond CampaignHeat's 48; "
                            + "CampaignIndustry must seal at least 49 plates (ceil the seed charges), found "
                            + held);
            ItemStack surplus = ItemStack.EMPTY;
            int extra = held - 1;
            while (extra > 0) {
                int chunk = Math.min(extra, 64);
                ItemStack taken = s.take(CampaignPhenolicSupport.sealedWoodPlateId(), chunk);
                surplus = surplus.isEmpty() ? taken.copy() : surplus.copyWithCount(
                        surplus.getCount() + taken.getCount());
                extra -= chunk;
            }
            try {
                ItemStack coated = s.make(CampaignPhenolicSupport.coatedBoardId(), 1);
                h.assertTrue(coated != null && coated.getCount() == 1
                                && coated.is(CampaignPhenolicSupport.coatedBoardItem()),
                        "The loaded coated-board recipe must return one board, found " + coated);
                h.assertTrue(s.count(CampaignPhenolicSupport.coatedBoardId()) == 0,
                        "The coated board must leave the bank for the assembler, found "
                                + s.count(CampaignPhenolicSupport.coatedBoardId()));
                h.assertTrue(s.count(CampaignPhenolicSupport.stickyResinId()) == stickyResinBefore - 2,
                        "The single-board sealed-wood recipe must spend two sticky resin, "
                                + stickyResinBefore + " -> " + s.count(CampaignPhenolicSupport.stickyResinId()));
                return coated;
            } finally {
                if (!surplus.isEmpty()) s.put(surplus);
            }
        }

        private void substrateDone() {
            tick();
            applied = CampaignPhenolicSupport.captureApplied(applied, assembler.getRecipeLogic());
            tickTurbine();
            int made = CampaignPhenolicSupport.itemAmount(assembler, CampaignPhenolicSupport.substrateId());
            waitFor(!assembler.getRecipeLogic().isWorking() && made == 2,
                    "Waiting for two real impregnated substrates, found " + made + " (" + describeAssembler()
                            + ")");
        }

        private void finishSubstrate() {
            CampaignPhenolicSupport.assertAppliedAssembler(h, applied,
                    "assembler/phenolic/impregnated_substrate", 100, 30L);
            int made = CampaignPhenolicSupport.drainToBank(s, assembler, CampaignPhenolicSupport.substrateId());
            h.assertTrue(made == 2,
                    "The LV assembler must release exactly two impregnated substrates, drained " + made);
            for (int slot = 0; slot < assembler.importItems.getSlots(); slot++) {
                h.assertTrue(assembler.importItems.getStackInSlot(slot).isEmpty(),
                        "The substrate recipe must consume input slot " + slot + ", found "
                                + assembler.importItems.getStackInSlot(slot));
            }
            GTCEu.LOGGER.info("CampaignPhenolicChemistry assembled two impregnated substrates at 30 EU/t "
                    + "on the real LV steam turbine rig");
        }

        // ---------------------------------------------------------------------------------------
        // Board press
        // ---------------------------------------------------------------------------------------

        private void startBoard() {
            beginPhase("phenolic board");
            applied = null;
            h.assertTrue(!reactor.getRecipeLogic().isWorking(),
                    "The reactor must be idle before the board press: "
                            + CampaignPhenolicSupport.describe(reactor));
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.phenolicResinId()) == 0,
                    "The reactor fluid inputs must be empty before the resin charge, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.phenolicResinId()) + " mB resin");
            FluidStack resin = s.takeFluid(CampaignPhenolicSupport.phenolicResinId(), RESIN_MB);
            h.assertTrue(resin != null && resin.getAmount() == RESIN_MB,
                    "The bank must supply " + RESIN_MB + " mB of phenolic resin, found " + resin);
            h.assertTrue(fill(fluidIns.get(0), resin) == RESIN_MB,
                    "The reactor rejected " + RESIN_MB + " mB of phenolic resin");
            ItemStack substrate = s.take(CampaignPhenolicSupport.substrateId(), 1);
            h.assertTrue(substrate != null && substrate.getCount() == 1
                            && substrate.is(CampaignPhenolicSupport.substrateItem()),
                    "The bank must supply one impregnated substrate, found " + substrate);
            ItemBusPartMachine bus = itemIns.get(1);
            h.assertTrue(bus.getInventory().getStackInSlot(0).isEmpty(),
                    "The substrate item bus must be empty before loading, found "
                            + bus.getInventory().getStackInSlot(0));
            h.assertTrue(bus.getInventory().insertItem(0, substrate, false).isEmpty(),
                    "The reactor item input bus rejected the impregnated substrate");
        }

        private void boardDone() {
            tick();
            applied = CampaignPhenolicSupport.captureApplied(applied, reactor.getRecipeLogic());
            int made = CampaignPhenolicSupport.itemAmount(itemOuts, CampaignPhenolicSupport.phenolicBoardId());
            waitFor(!reactor.getRecipeLogic().isWorking() && made == 1,
                    "Waiting for one real phenolic board, found " + made + " ("
                            + CampaignPhenolicSupport.describe(reactor) + ")");
        }

        private void finishBoard() {
            CampaignPhenolicSupport.assertAppliedHeat(h, applied,
                    "heat_chemical/phenolic/board", 200, 30L, 648);
            int made = 0;
            for (ItemBusPartMachine bus : itemOuts) {
                made += CampaignPhenolicSupport.drainToBank(s, bus, CampaignPhenolicSupport.phenolicBoardId());
            }
            h.assertTrue(made == 1, "The board press must release exactly one phenolic board, drained " + made);
            h.assertTrue(s.count(CampaignPhenolicSupport.phenolicBoardId()) == 1,
                    "The bank must hold exactly one earned phenolic board for CampaignMvParts, found "
                            + s.count(CampaignPhenolicSupport.phenolicBoardId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.substrateId()) == 1,
                    "Exactly one impregnated substrate must be left over, found "
                            + s.count(CampaignPhenolicSupport.substrateId()));
            h.assertTrue(fluidAmount(fluidIns, CampaignPhenolicSupport.phenolicResinId()) == 0,
                    "The board recipe must consume all " + RESIN_MB + " mB of resin, found "
                            + fluidAmount(fluidIns, CampaignPhenolicSupport.phenolicResinId()));
            h.assertTrue(itemIns.get(1).getInventory().getStackInSlot(0).isEmpty(),
                    "The board recipe must consume the impregnated substrate, found "
                            + itemIns.get(1).getInventory().getStackInSlot(0));
            h.assertTrue(itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()) == CATALYST_SILVER,
                    "The 16 silver dust catalyst must remain in its real input bus, found "
                            + itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()));
            GTCEu.LOGGER.info("CampaignPhenolicChemistry pressed one real phenolic board at 648 K/30 HU/t "
                    + "from one substrate and {} mB of resin", RESIN_MB);
        }

        // ---------------------------------------------------------------------------------------
        // Final ledger
        // ---------------------------------------------------------------------------------------

        private void finish() {
            h.assertTrue(reactor.isFormed(),
                    "The paid reactor must remain formed at the end: "
                            + CampaignPhenolicSupport.describe(reactor));
            HeatHatchMachine hatch = CampaignPhenolicSupport.reactorHeatHatch(h, REACTOR);
            h.assertTrue(hatch.getTier() == GTValues.LV && !hatch.isExport,
                    "The paid reactor must keep its recovered LV heat input hatch, found tier "
                            + hatch.getTier());
            h.assertTrue(HeatHatchMachine.capacityForTier(hatch.getTier()) == HeatHatchMachine.HEAT_CAPACITY,
                    "The paid LV heat hatch must keep its real " + HeatHatchMachine.HEAT_CAPACITY
                            + " HU, found " + HeatHatchMachine.capacityForTier(hatch.getTier()));
            h.assertTrue(CampaignPhenolicSupport.heatSourceFueled(source),
                    "The paid reactor source must remain fueled: "
                            + CampaignPhenolicSupport.describeSource(source));
            h.assertTrue(CampaignPhenolicSupport.partCount(reactor, PartAbility.IMPORT_FLUIDS) >= 2
                            && CampaignPhenolicSupport.partCount(reactor, PartAbility.EXPORT_FLUIDS) >= 2,
                    "The reactor must keep two real fluid inputs and two real fluid outputs");
            h.assertTrue(itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()) == CATALYST_SILVER,
                    "The silver dust catalyst must be retained in the reactor, found "
                            + itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.silverDustId()) == 0,
                    "The bank must hold zero silver dust after the catalyst left for the reactor, found "
                            + s.count(CampaignPhenolicSupport.silverDustId()));

            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.rawCoalTarId()) == rawTarBefore - RAW_TAR_MB,
                    "The raw-coal-tar ledger must close: " + rawTarBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.rawCoalTarId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.methanolId()) == methanolBefore - METHANOL_MB,
                    "The methanol ledger must close: " + methanolBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.methanolId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.formaldehydeId()) == formaldehydeBefore,
                    "The formaldehyde ledger must close at its cleaned-up baseline "
                            + formaldehydeBefore + ", found "
                            + s.fluidCount(CampaignPhenolicSupport.formaldehydeId()) + " mB");
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.hydrogenId())
                            == hydrogenBefore + HYDROGEN_MB,
                    "The earned hydrogen must be banked exactly: " + hydrogenBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.hydrogenId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.phenolicResinId()) == resinBefore,
                    "The phenolic-resin ledger must close at its cleaned-up baseline " + resinBefore
                            + ", found " + s.fluidCount(CampaignPhenolicSupport.phenolicResinId()) + " mB");

            h.assertTrue(s.count(CampaignPhenolicSupport.copperFoilId()) == copperFoilBefore - COPPER_FOIL,
                    "The copper-foil ledger must close: " + copperFoilBefore + " -> "
                            + s.count(CampaignPhenolicSupport.copperFoilId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.redAlloyIngotId()) == redAlloyBefore - RED_ALLOY_INGOTS,
                    "The red-alloy ledger must close: " + redAlloyBefore + " -> "
                            + s.count(CampaignPhenolicSupport.redAlloyIngotId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.tinIngotId()) == tinBefore - TIN_INGOTS,
                    "The tin ledger must close: " + tinBefore + " -> "
                            + s.count(CampaignPhenolicSupport.tinIngotId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.silverIngotId())
                            == silverIngotBefore - CATALYST_SILVER,
                    "The silver-ingot ledger must close: " + silverIngotBefore + " -> "
                            + s.count(CampaignPhenolicSupport.silverIngotId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.sealedWoodPlateId()) == sealedWoodBefore - 1,
                    "The sealed-wood ledger must close: " + sealedWoodBefore + " -> "
                            + s.count(CampaignPhenolicSupport.sealedWoodPlateId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.stickyResinId()) == stickyResinBefore - 2,
                    "The sticky-resin ledger must close: " + stickyResinBefore + " -> "
                            + s.count(CampaignPhenolicSupport.stickyResinId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.COBBLESTONE) == cobbleBefore - STONE_BATCH,
                    "The cobblestone ledger must close: " + cobbleBefore + " -> "
                            + s.count(CampaignPhenolicSupport.COBBLESTONE));
            int coalSpent = coalBefore - s.count(CampaignPhenolicSupport.COAL);
            h.assertTrue(coalSpent >= 1 && coalSpent <= COAL_BATCH,
                    "The vanilla furnace may burn only its " + COAL_BATCH + " loaded coal, spent "
                            + coalSpent);
            h.assertTrue(s.count(CampaignPhenolicSupport.FURNACE) == furnaceBefore - 1,
                    "The vanilla-furnace ledger must close: " + furnaceBefore + " -> "
                            + s.count(CampaignPhenolicSupport.FURNACE));
            h.assertTrue(s.count(CampaignPhenolicSupport.STONE) < STONE_BATCH,
                    "The mortar craft must spend real stone, found "
                            + s.count(CampaignPhenolicSupport.STONE) + " of " + STONE_BATCH);
            h.assertTrue(s.count(CampaignPhenolicSupport.STEEL_MORTAR) == 1,
                    "The real steel mortar must remain banked, found "
                            + s.count(CampaignPhenolicSupport.STEEL_MORTAR));

            h.assertTrue(s.count(CampaignPhenolicSupport.phenolicBoardId()) == boardBefore + 1,
                    "The bank must hold the one new phenolic board: " + boardBefore + " -> "
                            + s.count(CampaignPhenolicSupport.phenolicBoardId()));
            h.assertTrue(s.count(CampaignPhenolicSupport.substrateId()) == substrateBefore + 1,
                    "The bank must hold the one leftover substrate: " + substrateBefore + " -> "
                            + s.count(CampaignPhenolicSupport.substrateId()));

            h.assertTrue(steamDrawn > 0, "The real LV steam turbine must burn bank steam");
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.STEAM) == steamBefore - steamDrawn,
                    "The steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.STEAM) + " with " + steamDrawn + " mB drawn");
            GTCEu.LOGGER.info("CampaignPhenolicChemistry banked one real phenolic board and one leftover "
                            + "substrate from the paid 673 K reactor and {} mB of real steam",
                    steamDrawn);
        }

        // ---------------------------------------------------------------------------------------
        // Probes and plumbing
        // ---------------------------------------------------------------------------------------

        private FurnaceBlockEntity furnace() {
            var found = h.getLevel().getBlockEntity(h.absolutePos(FURNACE));
            h.assertTrue(found instanceof FurnaceBlockEntity,
                    "The real vanilla furnace at " + FURNACE + " must still exist, found " + found);
            return (FurnaceBlockEntity) found;
        }

        private int fill(FluidHatchPartMachine hatch, FluidStack stack) {
            return hatch.tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
        }

        private void tickTurbine() {
            steamDrawn += CampaignPhenolicSupport.refill(s, turbine, turbineLevel);
            turbineLevel = turbine.importFluids.getFluidInTank(0).getAmount();
        }

        private void tick() {
            if (++phaseTicks > 20_000) {
                throw new IllegalStateException("CampaignPhenolicChemistry exceeded 20,000 ticks in phase '"
                        + phase + "': " + diag());
            }
        }

        private void waitFor(boolean condition, String message) {
            if (!condition) throw new GameTestAssertException(message + " (" + diag() + ")");
        }

        private void beginPhase(String name) {
            phase = name;
            phaseTicks = 0;
        }

        private String describeAssembler() {
            var logic = assembler.getRecipeLogic();
            GTRecipe last = logic.getLastRecipe();
            return logic.getStatus() + (last == null ? "" : " " + last.getId().getPath()) + " "
                    + logic.getProgress() + "/" + logic.getMaxProgress() + " turbineSteam="
                    + turbine.importFluids.getFluidInTank(0).getAmount() + " mB";
        }

        private String diag() {
            return "phase=" + phase + ", ticks=" + phaseTicks
                    + ", reactor=[" + CampaignPhenolicSupport.describe(reactor) + "]"
                    + ", source=[" + CampaignPhenolicSupport.describeSource(source) + "]"
                    + ", itemIns=" + itemIns.size() + ", itemOuts=" + itemOuts.size()
                    + ", fluidIns=" + fluidIns.size() + ", fluidOuts=" + fluidOuts.size()
                    + ", catalyst=" + itemAmount(itemIns.get(0), CampaignPhenolicSupport.silverDustId())
                    + ", assembler=[" + describeAssembler() + "]"
                    + ", bank[rawTar=" + s.fluidCount(CampaignPhenolicSupport.rawCoalTarId())
                    + ", methanol=" + s.fluidCount(CampaignPhenolicSupport.methanolId())
                    + ", formaldehyde=" + s.fluidCount(CampaignPhenolicSupport.formaldehydeId())
                    + ", hydrogen=" + s.fluidCount(CampaignPhenolicSupport.hydrogenId())
                    + ", resin=" + s.fluidCount(CampaignPhenolicSupport.phenolicResinId())
                    + ", board=" + s.count(CampaignPhenolicSupport.phenolicBoardId())
                    + ", substrate=" + s.count(CampaignPhenolicSupport.substrateId())
                    + ", sealedWood=" + s.count(CampaignPhenolicSupport.sealedWoodPlateId())
                    + ", silver=" + s.count(CampaignPhenolicSupport.silverDustId())
                    + ", steam=" + s.fluidCount(CampaignPhenolicSupport.STEAM) + " mB]";
        }

        // ---------------------------------------------------------------------------------------
        // Recipe laws of the loaded phenolic epoch
        // ---------------------------------------------------------------------------------------

        private static void assertRecipes(GameTestHelper h) {
            CoalTestRig.assertLaw(h, new CoalTestRig.RecipeLaw(
                            "heat_chemical/phenolic/formaldehyde", 100, 20L, 573,
                            List.of(CoalTestRig.item(TagPrefix.dust, GTMaterials.Silver, CATALYST_SILVER)),
                            List.of(),
                            List.of(CoalTestRig.fluid(GTMaterials.Methanol, METHANOL_MB)),
                            List.of(CoalTestRig.fluid(GTMaterials.Formaldehyde, FORMALDEHYDE_MB),
                                    CoalTestRig.fluid(GTMaterials.Hydrogen, HYDROGEN_MB))),
                    CoalTestRig.recipe(h, "heat_chemical/phenolic/formaldehyde"));

            CoalTestRig.assertLaw(h, new CoalTestRig.RecipeLaw(
                            "heat_chemical/phenolic/resin", 300, 25L, 623,
                            List.of(),
                            List.of(),
                            List.of(CoalTestRig.fluid(CoalChemistryMaterials.RAW_COAL_TAR, RAW_TAR_MB),
                                    CoalTestRig.fluid(GTMaterials.Formaldehyde, FORMALDEHYDE_MB)),
                            List.of(CoalTestRig.fluid(PhenolicTrial.PHENOLIC_RESIN, RESIN_MB))),
                    CoalTestRig.recipe(h, "heat_chemical/phenolic/resin"));

            CoalTestRig.assertLaw(h, new CoalTestRig.RecipeLaw(
                            "heat_chemical/phenolic/board", 200, 30L, 648,
                            List.of(new CoalTestRig.ItemSpec(SteamItems.IMPREGNATED_SUBSTRATE.get(), 1)),
                            List.of(new CoalTestRig.ItemSpec(GTItems.PHENOLIC_BOARD.get(), 1)),
                            List.of(CoalTestRig.fluid(PhenolicTrial.PHENOLIC_RESIN, RESIN_MB)),
                            List.of()),
                    CoalTestRig.recipe(h, "heat_chemical/phenolic/board"));

            GTRecipe substrate = CoalTestRig.recipe(h, "assembler/phenolic/impregnated_substrate");
            h.assertTrue(substrate.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                    "assembler/phenolic/impregnated_substrate must be an assembler recipe, found "
                            + substrate.getType());
            h.assertTrue(substrate.duration == 100 && substrate.getInputEUt().getTotalEU() == 30,
                    "The substrate recipe must run 100 ticks at 30 EU/t, found " + substrate.duration
                            + "t at " + substrate.getInputEUt().getTotalEU() + " EU/t");
            h.assertTrue(CoalTestRig.inputItem(substrate, GTItems.COATED_BOARD.get()) == 1,
                    "The substrate recipe must consume one coated board, found "
                            + CoalTestRig.inputItem(substrate, GTItems.COATED_BOARD.get()));
            h.assertTrue(CoalTestRig.inputItem(substrate,
                            ChemicalHelper.get(TagPrefix.foil, GTMaterials.Copper).getItem()) == COPPER_FOIL,
                    "The substrate recipe must consume " + COPPER_FOIL + " copper foil");
            h.assertTrue(CoalTestRig.inputItem(substrate,
                            ChemicalHelper.get(TagPrefix.ingot, GTMaterials.RedAlloy).getItem())
                            == RED_ALLOY_INGOTS,
                    "The substrate recipe must consume " + RED_ALLOY_INGOTS + " red-alloy ingots");
            h.assertTrue(CoalTestRig.inputItem(substrate,
                            ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Tin).getItem()) == TIN_INGOTS,
                    "The substrate recipe must consume " + TIN_INGOTS + " tin ingots");
            h.assertTrue(CoalTestRig.outputItem(substrate, SteamItems.IMPREGNATED_SUBSTRATE.get()) == 2,
                    "The substrate recipe must output two impregnated substrates, found "
                            + CoalTestRig.outputItem(substrate, SteamItems.IMPREGNATED_SUBSTRATE.get()));
        }
    }
}
