package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.HeatDistillationTowerMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.SteamLavaFurnaceMachine;
import dev.stellarquantum.steam.SteamMachines;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UtilityBlocks;
import dev.stellarquantum.steam.heat.HeatBank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * The isolated phenolic campaign's real coal dry distillation: one hot, formed heat distillation
 * tower runs the native {@code heat_distillation/coal_dry_distillation} batch of eight coal into
 * two coke plus 4000 mB each of raw coal gas, raw coal tar and creosote.
 *
 * <p><b>Where this stage runs.</b> It is appended directly after {@link CampaignHeat#appendLv}
 * (which earns the four LV circuits the tower controller consumes) and before any aluminium-era
 * construction. It reserves the previously unused campaign corner {@code x=28..35 / y=2..8 /
 * z=25..32}: the tower's 3x6x3 shell at {@code (28,3,25)} and the lava donor's 3x3x3 at
 * {@code (33,3,30)}. Every cell of that reserved volume is asserted empty before the stage starts,
 * so no earlier campaign machine or fuel source can interfere.</p>
 *
 * <p><b>Heat is causal.</b> No HU or temperature is ever injected. The LV heat stage spends the
 * legacy lava budget while the phenolic trial keeps its own extra natural lava for downstream
 * stages, so the bank is not empty here: this stage captures the real pre-donor balance and proves
 * its own 1000 mB as a delta. It first crafts and runs a real steam lava furnace (one cobblestone
 * plus the exact 7200 mB steam its converted 1800-tick recipe consumes) to add that 1000 mB of real
 * lava. A crafted ordinary lead lava combustor is then fuelled from the bank, preheated to at least
 * 573 K on its own burn, and only afterwards is the crafted LV heat input hatch installed in the
 * tower's bottom centre. That is the same preheat-before-connect order {@link CampaignHeat}
 * documents and proves.</p>
 *
 * <p><b>Stock, not fixtures.</b> The tower controller is the real workbench craft: it spends
 * exactly four earned LV circuits and its own two ULV electric pumps plus the two large steel
 * fluid pipes and steel casing. The heat hatch, item buses, fluid input and the four single-tank
 * fluid outputs are all crafted through the loaded workbench and paid from {@link CampaignStock};
 * the seven ULV tower ports are ordinary hull+chest/glass/tool crafts that spend no vacuum tube,
 * while the one LV heat hatch spends exactly one earned vacuum tube and this stage never
 * hand-crafts a tube. Three body layers plus the roof provide the four distinct vertical layers,
 * one output per layer: the coal batch's three fractions fill three and leave the fourth hatch
 * empty for the later wood vinegar fractionation. Every casing, tank wall, firebox and the source
 * itself is a real {@link CampaignStock#make} result; no placed NBT blueprint or block fixture
 * supplies them.</p>
 *
 * <p><b>Ledger.</b> The stage checks the ordinary lead source's real temperature and the pooled LV
 * hatch temperature, captures the recipe identity while the batch is actually working (GTM clears
 * {@code lastRecipe} when the machine idles), asserts exactly eight coal left the shared bank,
 * drains the two coke and all three fluid fractions out of the real exports into the bank, and then
 * asserts the produced fluid and coke ledgers close. The steam lava furnace's steam and cobblestone
 * ledgers are checked at the same time.</p>
 *
 * <p><b>Reported assumptions.</b> The stock at this checkpoint must carry at least the one earned
 * vacuum tube the LV heat hatch spends; the seven ULV tower ports resolve through the regular
 * hull+chest/glass/tool crafts and spend none. The workbench chain must still resolve the stock's
 * wrought-iron/lead/bronze components, the GT iron frame, the steel steam furnace and the
 * tank-wall recipe from the campaign's earned rubber plates. Only raw stock is consumed; nothing
 * is added to {@link CampaignStock}.</p>
 */
public final class CampaignDryDistillation {

    private static final int LV = GTValues.LV;
    private static final int ULV = GTValues.ULV;

    /** Reserved campaign corner: the tower controller is (29, 4, 25); the source is (29, 2, 26). */
    private static final BlockPos TOWER = new BlockPos(28, 3, 25);
    /** The lava donor's controller; its 3x3x3 shell occupies x=32..34 / y=2..4 / z=30..32. */
    private static final BlockPos LAVA_FURNACE = new BlockPos(33, 3, 30);

    /** Three repeatable body layers plus the closed roof give four one-tank fraction outputs. */
    private static final int BODY_LAYERS = 3;
    private static final int FLUID_OUTPUTS = BODY_LAYERS + 1;
    /** Structure cells: floor fireboxes, controller-layer casings, body plus roof tank walls. */
    private static final int STEEL_FIREBOXES = 8;
    private static final int STEEL_CASINGS = 4;
    private static final int TANK_WALLS = BODY_LAYERS * 7 + 8;
    /** The shipped 3x3x3 steam lava furnace layout: seven fireboxes, one steam hatch, 14 casings. */
    private static final int BRONZE_FIREBOXES = 7;
    private static final int BRONZE_CASINGS = 14;

    private static final int COAL = 8;
    /** The native coal dry distillation emits raw coal gas, raw coal tar and creosote. */
    private static final int COAL_FLUID_FRACTIONS = 3;
    private static final int LAVA_MB = 1_000;
    /** The test-verified one-cobblestone batch consumes exactly 7200 mB of steam. */
    private static final int STEAM_CHARGE = 16_000;
    private static final int STEAM_COST = 7_200;
    private static final int ONE_COBBLESTONE = 1;
    /** The tower's ULV ports: item in, item out, fluid in and one fraction output per layer. */
    private static final int TOWER_ULV_PORTS = FLUID_OUTPUTS + 3;
    /**
     * Only the LV heat hatch withdraws one earned vacuum tube; the seven ULV tower ports are
     * CircuitReplacementTrial's regular hull+chest/glass/tool crafts and spend none.
     */
    private static final int TUBES_NEEDED = 1;
    private static final int TOWER_LV_CIRCUITS = 4;
    private static final int RUBBER_PLATES_PER_WALL = 4;

    private static final int PREHEAT_TIMEOUT_TICKS = 4_000;
    private static final int BATCH_TIMEOUT_TICKS = 4_000;
    private static final int FORMATION_TIMEOUT_TICKS = 4_000;

    private static final ResourceLocation COAL_RECIPE =
            CoalTestRig.id("heat_distillation/coal_dry_distillation");

    private CampaignDryDistillation() {}

    public static void append(GameTestSequence q, CampaignStock s) {
        Rig rig = new Rig(s);
        Steps c = new Steps(q, s.h);
        c.exec(rig::reserveZone);
        c.exec(rig::craft);
        c.exec(rig::buildLavaFurnace);
        c.waitFor("the crafted steam lava furnace to form", rig::lavaFurnaceFormed,
                FORMATION_TIMEOUT_TICKS);
        c.exec(rig::startSteamBatch);
        c.waitFor("the real lava donor to produce 1000 mB lava", rig::steamBatchDone, 4_000);
        c.exec(rig::bankSteamBatch);
        c.exec(rig::buildTower);
        c.exec(rig::fuelTower);
        c.waitFor("the ordinary lead lava source to pass 573 K on its own burn", rig::sourceHot,
                PREHEAT_TIMEOUT_TICKS);
        c.exec(rig::connectHeatHatch);
        c.waitFor("the tower to form and pool the real LV heat", rig::towerHot,
                FORMATION_TIMEOUT_TICKS);
        c.waitFor("the real coal dry distillation batch", rig::batchDone, BATCH_TIMEOUT_TICKS);
        c.exec(rig::bankTowerBatch);
        c.exec(rig::finish);
    }

    private static BlockPos towerCell(int x, int y, int z) {
        return TOWER.offset(x, y, z);
    }

    private static BlockPos furnaceCell(int x, int y, int z) {
        return LAVA_FURNACE.offset(x, y, z);
    }

    /** Real machines looked up on demand; the stock ledgers and all builders live here. */
    private static final class Rig {

        private final CampaignStock s;
        private final GameTestHelper h;

        private ItemStack towerController, lvHeatHatch, towerFluidIn;
        private ItemStack towerItemIn, towerItemOut, towerFluidOut;
        private ItemStack steelFirebox, steelCasing, tankWall;
        private ItemStack lavaController, lavaSteamHatch, lavaSteamIn, lavaSteamOut, lavaFluidOut;
        private ItemStack bronzeFirebox, bronzeCasing;
        private ItemStack lavaSource;

        private int tubesBefore, lvBefore;
        private int coalBefore, cokeBefore, cobbleBefore, steamBefore;
        /** Real bank lava captured before the donor's own 1000 mB is deposited; it may be nonzero. */
        private int lavaBefore;
        private int tarBefore, gasBefore, creosoteBefore;

        private String appliedId;
        private int appliedDuration = -1;
        private long appliedHeat = -1;
        private int appliedParallels = -1;

        private Rig(CampaignStock s) {
            this.s = s;
            this.h = s.h;
        }

        // ---------------------------------------------------------------------------------------
        // Reserved space
        // ---------------------------------------------------------------------------------------

        /** Proves the free corner is untouched before any block or machine is placed there. */
        private void reserveZone() {
            for (int x = 28; x <= 35; x++) {
                for (int y = 2; y <= 8; y++) {
                    for (int z = 25; z <= 32; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        h.assertTrue(h.getBlockState(pos).isAir(),
                                "The dry distillation stage reserved x=28..35 / y=2..8 / z=25..32 "
                                        + "but " + pos + " already holds " + h.getBlockState(pos));
                    }
                }
            }
        }

        // ---------------------------------------------------------------------------------------
        // Workbench crafting, paid from the finite bank
        // ---------------------------------------------------------------------------------------

        private void craft() {
            ItemStack coalGem = ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coal);
            h.assertFalse(coalGem.isEmpty(), "GTM must register the coal gem the dry distillation eats");
            h.assertTrue(coalGem.is(Items.COAL),
                    "The coal dry distillation input must be the campaign stock's minecraft:coal, "
                            + "resolved " + coalGem);
            h.assertFalse(ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coke).isEmpty(),
                    "GTM must register the coke gem the dry distillation produces");
            h.assertTrue(s.count(itemId(GTItems.ELECTRONIC_CIRCUIT_MV.get())) == 0,
                    "No MV electronic circuit may exist at the dry distillation craft");

            tubesBefore = s.count(tubeId());
            lvBefore = s.count(lvCircuitId());
            h.assertTrue(tubesBefore >= TUBES_NEEDED,
                    "The LV heat hatch needs " + TUBES_NEEDED + " earned vacuum tube; the "
                            + TOWER_ULV_PORTS + " ULV tower ports are ordinary "
                            + "hull+chest/glass/tool crafts that spend none, found " + tubesBefore
                            + "; CampaignPressure must bank it and this stage never hand-crafts "
                            + "a tube");
            h.assertTrue(lvBefore >= TOWER_LV_CIRCUITS,
                    "The tower controller needs " + TOWER_LV_CIRCUITS + " earned LV circuits, found "
                            + lvBefore);

            // The controller's own workbench grid is CBC/FMF/CBC: four LV circuits, two large steel
            // fluid pipes, two ULV electric pumps and one steel solid casing.
            towerController = craft(ThermalMachines.HEAT_DISTILLATION_TOWER.asStack(), 1,
                    "heat distillation tower controller");
            h.assertTrue(s.count(lvCircuitId()) == lvBefore - TOWER_LV_CIRCUITS,
                    "The real tower controller must spend exactly " + TOWER_LV_CIRCUITS
                            + " earned LV circuits, " + lvBefore + " -> "
                            + s.count(lvCircuitId()));
            h.assertTrue(s.count(itemId(GTItems.ELECTRONIC_CIRCUIT_MV.get())) == 0,
                    "The tower controller craft must not create an MV circuit");

            // The only valid pre-aluminium heat tier is LV (capacity 2048 HU, ceiling 673 K).
            lvHeatHatch = craft(ThermalMachines.HEAT_INPUT_HATCH[LV].asStack(), 1,
                    "LV heat input hatch");
            towerItemIn = craft(GTMachines.ITEM_IMPORT_BUS[ULV].asStack(), 1, "ULV tower item input");
            towerItemOut = craft(GTMachines.ITEM_EXPORT_BUS[ULV].asStack(), 1, "ULV tower item output");
            towerFluidIn = craft(GTMachines.FLUID_IMPORT_HATCH[ULV].asStack(), 1,
                    "ULV tower fluid input");
            towerFluidOut = craft(GTMachines.FLUID_EXPORT_HATCH[ULV].asStack(), FLUID_OUTPUTS,
                    "ULV tower fraction outputs");

            // Structure blocks, bought exactly by count.
            int rubberBefore = s.count(rubberPlateId());
            tankWall = craft(itemId(UtilityBlocks.TANK_WALL.get().asItem()), TANK_WALLS,
                    "tank walls");
            h.assertTrue(s.count(rubberPlateId()) == rubberBefore
                            - TANK_WALLS * RUBBER_PLATES_PER_WALL,
                    "The " + TANK_WALLS + " tank walls must spend "
                            + (TANK_WALLS * RUBBER_PLATES_PER_WALL) + " earned rubber plates, "
                            + rubberBefore + " -> " + s.count(rubberPlateId()));
            steelCasing = craft(itemId(GTBlocks.CASING_STEEL_SOLID.get().asItem()), STEEL_CASINGS,
                    "steel solid casings");
            steelFirebox = craft(itemId(GTBlocks.FIREBOX_STEEL.get().asItem()), STEEL_FIREBOXES,
                    "steel fireboxes");

            // Only the LV heat hatch spends a tube; the seven ULV tower ports are regular
            // hull+chest/glass/tool crafts that consume none.
            h.assertTrue(s.count(tubeId()) == tubesBefore - TUBES_NEEDED,
                    "Only the LV heat hatch must spend exactly " + TUBES_NEEDED
                            + " earned vacuum tube; the " + TOWER_ULV_PORTS
                            + " ULV tower ports spend none, " + tubesBefore + " -> "
                            + s.count(tubeId()));

            // The lava donor: a real steam lava furnace. Its controller consumes four ULV pistons,
            // two ULV motors, one steel steam furnace and two bronze plated brick casings; the
            // 3x3x3 shell needs seven bronze fireboxes and fourteen casings. Its single fluid output
            // is the attainable regular ULV export hatch: the same hull+glass+tool craft the trial
            // loads for every ULV port, with one tank that comfortably holds the 1000 mB batch, and
            // it spends no earned tube either.
            lavaController = craft(SteamMachines.STEAM_LAVA_FURNACE.asStack(), 1,
                    "steam lava furnace controller");
            lavaSteamHatch = craft("gtceu:steam_input_hatch", 1, "steam input hatch");
            lavaSteamIn = craft("gtceu:steam_input_bus", 1, "steam item input bus");
            lavaSteamOut = craft("gtceu:steam_output_bus", 1, "steam item output bus");
            lavaFluidOut = craft(GTMachines.FLUID_EXPORT_HATCH[ULV].asStack(), 1,
                    "ULV steam lava output hatch");
            bronzeFirebox = craft(itemId(GTBlocks.FIREBOX_BRONZE.get().asItem()), BRONZE_FIREBOXES,
                    "bronze fireboxes");
            bronzeCasing = craft(itemId(GTBlocks.CASING_BRONZE_BRICKS.get().asItem()),
                    BRONZE_CASINGS, "bronze plated brick casings");

            // The ordinary lead lava combustor: lead/copper plates, a wrench and the bronze
            // small boiler from the 1.9 source recipe; it is the same proven craft CampaignHeat uses.
            lavaSource = craft(ThermalMachines.LAVA_COMBUSTOR[0].asStack(), 1,
                    "ordinary lead lava combustor");

            GTCEu.LOGGER.info("CampaignDryDistillation crafted its real tower and lava donor, "
                            + "earned tubes {} -> {}, earned LV circuits {} -> {}",
                    tubesBefore, s.count(tubeId()), lvBefore, s.count(lvCircuitId()));
        }

        // ---------------------------------------------------------------------------------------
        // Steam lava donor
        // ---------------------------------------------------------------------------------------

        private void buildLavaFurnace() {
            place(LAVA_FURNACE, lavaController, Direction.NORTH);
            place(furnaceCell(-1, -1, 0), lavaSteamHatch, Direction.NORTH);
            place(furnaceCell(-1, 0, 0), lavaSteamIn, Direction.NORTH);
            place(furnaceCell(1, 0, 0), lavaSteamOut, Direction.NORTH);
            place(furnaceCell(1, 0, 2), lavaFluidOut, Direction.SOUTH);
            h.assertTrue(steamFluidOut().getTier() == ULV
                            && steamFluidOut().tank.getTankCapacity(0) >= LAVA_MB,
                    "The lava donor must physically install the bought regular ULV export hatch "
                            + "with a tank of at least " + LAVA_MB + " mB, found tier "
                            + steamFluidOut().getTier() + " with "
                            + steamFluidOut().tank.getTankCapacity(0) + " mB");
            placeAll(bronzeFirebox, List.of(
                    furnaceCell(-1, -1, 1), furnaceCell(-1, -1, 2), furnaceCell(0, -1, 0),
                    furnaceCell(0, -1, 2),
                    furnaceCell(1, -1, 0), furnaceCell(1, -1, 1), furnaceCell(1, -1, 2)),
                    Direction.NORTH, "bronze firebox");
            placeAll(bronzeCasing, List.of(
                    furnaceCell(0, -1, 1),
                    furnaceCell(-1, 0, 1), furnaceCell(-1, 0, 2), furnaceCell(0, 0, 2),
                    furnaceCell(1, 0, 1),
                    furnaceCell(-1, 1, 0), furnaceCell(0, 1, 0), furnaceCell(1, 1, 0),
                    furnaceCell(-1, 1, 1), furnaceCell(0, 1, 1), furnaceCell(1, 1, 1),
                    furnaceCell(-1, 1, 2), furnaceCell(0, 1, 2), furnaceCell(1, 1, 2)),
                    Direction.NORTH, "bronze plated brick casing");
            // The shipped bottom rows are XXX / XCX / XXX: the steam hatch rides one X cell and the
            // bottom back-centre cell is the seventh firebox; a missing one leaves the shell open.
            h.assertTrue(h.getBlockState(furnaceCell(0, -1, 2)).is(GTBlocks.FIREBOX_BRONZE.get()),
                    "The lava donor must place seven bronze fireboxes; the bottom back-centre cell "
                            + "must be the seventh, found " + h.getBlockState(furnaceCell(0, -1, 2)));
            // The sole "any" cell is the controller layer's centre, already air in the reserved
            // corner; it is cleared explicitly so a stray block cannot leak in.
            h.setBlock(furnaceCell(0, 0, 1), Blocks.AIR.defaultBlockState());
        }

        private boolean lavaFurnaceFormed() {
            h.assertTrue(lavaFurnace().isFormed(),
                    "Waiting for the crafted steam lava furnace; " + describeLavaFurnace());
            return true;
        }

        private void startSteamBatch() {
            h.assertTrue(lavaFurnace().isFormed(), "The lava donor must be formed before charging");
            cobbleBefore = s.count("minecraft:cobblestone");
            steamBefore = s.fluidCount(steamId());

            FluidStack steam = s.takeFluid(steamId(), STEAM_CHARGE);
            h.assertTrue(steam.getAmount() == STEAM_CHARGE,
                    "The bank must supply " + STEAM_CHARGE + " mB steam, got " + steam);
            h.assertTrue(steamHatch().tank.fill(steam, FluidAction.EXECUTE) == STEAM_CHARGE,
                    "The steam hatch must accept " + STEAM_CHARGE + " mB steam");

            ItemStack cobble = s.take("minecraft:cobblestone", ONE_COBBLESTONE);
            h.assertTrue(cobble.is(Items.COBBLESTONE) && cobble.getCount() == ONE_COBBLESTONE,
                    "The bank must supply one cobblestone, got " + cobble);
            h.assertTrue(steamItemIn().getInventory().insertItem(0, cobble, false).isEmpty(),
                    "The steam item input must accept the cobblestone");
        }

        private boolean steamBatchDone() {
            captureLavaFurnaceState();
            h.assertTrue(steamFluidOut().tank.getFluidInTank(0).getAmount() == LAVA_MB,
                    "Waiting for exactly " + LAVA_MB + " mB of real lava; " + describeLavaFurnace());
            h.assertTrue(!lavaFurnace().getRecipeLogic().isWorking()
                            && !lavaFurnace().hasPendingOutput(),
                    "Waiting for the lava donor to finish and flush; " + describeLavaFurnace());
            return true;
        }

        private void captureLavaFurnaceState() {
            SteamLavaFurnaceMachine machine = lavaFurnace();
            GTRecipe last = machine.getRecipeLogic().getLastRecipe();
            if (last == null) return;
            int parallels = last.parallels;
            int duration = machine.getRecipeLogic().getDuration();
            long eut = last.getInputEUt().getTotalEU();
            h.assertTrue(parallels == 1 && duration == 1_800 && eut == 2,
                    "The lava donor must run one 1800-tick, 2 EU/t converted cobblestone batch, "
                            + "applied " + parallels + " / " + duration + " / " + eut);
        }

        private void bankSteamBatch() {
            // The bank is not empty: the phenolic trial keeps its own extra natural lava for the
            // downstream thermal stages, while CampaignHeat spends only the legacy budget. Capture
            // the real pre-donor balance before the withdraw/deposit so the donor's own 1000 mB is
            // proved as a delta and the pre-existing bank is never edited.
            lavaBefore = s.fluidCount(fluidId(lavaFluid()));
            FluidStack lava = steamFluidOut().tank.drainInternal(LAVA_MB, FluidAction.EXECUTE);
            h.assertTrue(lava.getAmount() == LAVA_MB && lava.getFluid() == lavaFluid(),
                    "The lava donor must drain its exact " + LAVA_MB + " mB of lava, got " + lava);
            s.putFluid(lava);
            h.assertTrue(s.fluidCount(fluidId(lavaFluid())) == lavaBefore + LAVA_MB,
                    "The bank must grow by exactly the drained " + LAVA_MB + " mB of lava, not "
                            + "replace it: " + lavaBefore + " -> "
                            + s.fluidCount(fluidId(lavaFluid())) + " mB");

            int leftover = steamHatch().tank.getFluidInTank(0).getAmount();
            FluidStack unusedSteam = steamHatch().tank.drainInternal(leftover, FluidAction.EXECUTE);
            s.putFluid(unusedSteam);
            h.assertTrue(s.fluidCount(steamId()) == steamBefore - STEAM_COST,
                    "The real lava batch must consume exactly " + STEAM_COST + " mB steam, "
                            + steamBefore + " -> " + s.fluidCount(steamId()));

            h.assertTrue(HeatTestRig.totalCount(steamItemIn().getInventory()) == 0,
                    "The lava donor must consume its one cobblestone");
            h.assertTrue(s.count("minecraft:cobblestone") == cobbleBefore - ONE_COBBLESTONE,
                    "The cobblestone ledger must close, " + cobbleBefore + " -> "
                            + s.count("minecraft:cobblestone"));
            h.assertTrue(steamFluidOut().tank.getFluidInTank(0).isEmpty(),
                    "The lava donor's fluid output must be empty after draining");
        }

        // ---------------------------------------------------------------------------------------
        // Tower construction and real heat
        // ---------------------------------------------------------------------------------------

        private void buildTower() {
            // Steel firebox floor; the bottom-centre cell stays air until the hot source is ready.
            for (int x = 0; x <= 2; x++) {
                for (int z = 0; z <= 2; z++) {
                    if (x == 1 && z == 1) continue;
                    place(towerCell(x, 0, z), steelFirebox, Direction.NORTH);
                }
            }
            place(towerCell(0, 1, 0), towerItemIn, Direction.NORTH);
            place(towerCell(2, 1, 0), towerItemOut, Direction.NORTH);
            place(towerCell(0, 1, 1), towerFluidIn, Direction.WEST);
            place(towerCell(1, 1, 0), towerController, Direction.NORTH);
            placeAll(steelCasing, List.of(
                    towerCell(0, 1, 2), towerCell(1, 1, 2), towerCell(2, 1, 1),
                    towerCell(2, 1, 2)), Direction.NORTH, "steel solid casing");
            h.setBlock(towerCell(1, 1, 1), Blocks.AIR.defaultBlockState());

            // Repeatable body layers, each with one single-tank fraction output on its west edge.
            int fluidOuts = 0;
            for (int layer = 0; layer < BODY_LAYERS; layer++) {
                int y = 2 + layer;
                for (int x = 0; x <= 2; x++) {
                    for (int z = 0; z <= 2; z++) {
                        if (x == 1 && z == 1) continue;
                        if (x == 0 && z == 1) {
                            place(towerCell(x, y, z), towerFluidOut, Direction.WEST);
                            fluidOuts++;
                        } else {
                            place(towerCell(x, y, z), tankWall, Direction.NORTH);
                        }
                    }
                }
            }
            // Closed roof; its west edge carries the fourth fraction output.
            for (int x = 0; x <= 2; x++) {
                for (int z = 0; z <= 2; z++) {
                    if (x == 0 && z == 1) {
                        place(towerCell(x, 2 + BODY_LAYERS, z), towerFluidOut, Direction.WEST);
                        fluidOuts++;
                    } else {
                        place(towerCell(x, 2 + BODY_LAYERS, z), tankWall, Direction.NORTH);
                    }
                }
            }
            h.assertTrue(fluidOuts == FLUID_OUTPUTS,
                    "The tower must expose exactly " + FLUID_OUTPUTS + " fraction outputs, placed "
                            + fluidOuts);
            assertEmpty(tankWall, "tank wall");
            assertEmpty(steelCasing, "steel solid casing");
            assertEmpty(steelFirebox, "steel firebox");
            assertEmpty(towerFluidOut, "tower fluid output hatch");

            // The paired sources join at a pipe below the open heat-hatch position.
            place(towerCell(1, -2, 1), lavaSource, Direction.NORTH);
            assertEmpty(lavaSource, "ordinary lead lava source");
            HeatSourceProfile profile = source().getProfile();
            h.assertTrue(profile.kind() == HeatSourceProfile.Kind.LAVA && !profile.dense()
                            && profile.maxTemperature() == HeatHatchMachine.MAX_TEMPERATURE,
                    "The tower must be preheated by the ordinary lead lava source, found " + profile);
        }

        private void fuelTower() {
            FluidStack lava = s.takeFluid(fluidId(lavaFluid()), LAVA_MB);
            h.assertTrue(lava.getAmount() == LAVA_MB,
                    "The bank must supply the drained " + LAVA_MB + " mB lava, got " + lava);
            h.assertTrue(source().fuelTank.fillInternal(lava, FluidAction.EXECUTE) == LAVA_MB,
                    "The ordinary lead lava source rejected the " + LAVA_MB + " mB lava");
            h.assertTrue(s.fluidCount(fluidId(lavaFluid())) == lavaBefore,
                    "The tower fuel must spend exactly the donor's " + LAVA_MB + " mB lava and "
                            + "leave the pre-donor bank untouched at " + lavaBefore + " mB, found "
                            + s.fluidCount(fluidId(lavaFluid())));

            CampaignHeatSupply.install(s, towerCell(1, -2, 1));
            coalBefore = s.count(coalId());
            ItemStack coal = s.take(coalId(), COAL);
            h.assertTrue(coal.getCount() == COAL && coal.is(ChemicalHelper.get(TagPrefix.gem,
                            GTMaterials.Coal).getItem()),
                    "The bank must supply " + COAL + " coal, got " + coal);
            load(towerItemIn(), coal);
            GTCEu.LOGGER.info("CampaignDryDistillation fuelled its tower source below the still-open "
                    + "heat port; source {}", describeSource());
        }

        private boolean sourceHot() {
            CampaignHeatSupply.assertWarm(s, towerCell(1, -2, 1), 573);
            h.assertTrue(source().getHeatContainer().getTemperature() >= 573
                            && source().getHeatContainer().getHeatStored() > 0,
                    "Waiting for the ordinary lead lava source to heat itself to 573 K; "
                            + describeSource());
            return true;
        }

        private void connectHeatHatch() {
            place(towerCell(1, 0, 1), lvHeatHatch, Direction.UP);
            assertEmpty(lvHeatHatch, "LV heat input hatch");
        }

        private boolean towerHot() {
            HeatDistillationTowerMachine machine = tower();
            h.assertTrue(machine.isFormed(), "Waiting for the formed tower; " + describeTower());
            HeatBank bank = machine.getHeatBank();
            h.assertTrue(bank.getContainers().size() == 1,
                    "The tower must pool exactly one real heat hatch, found "
                            + bank.getContainers().size());
            h.assertTrue(machine.getHeatCapacity() == HeatHatchMachine.capacityForTier(LV),
                    "The tower bank must be the real LV hatch capacity, found "
                            + machine.getHeatCapacity());
            h.assertTrue(bank.getTemperature() >= 573 && bank.getHeatStored() > 0,
                    "Waiting for the tower bank to pool real heat above 573 K; " + describeTower());
            HeatHatchMachine hatch = CoalTestRig.machine(h, towerCell(1, 0, 1),
                    HeatHatchMachine.class, "tower heat hatch");
            h.assertTrue(hatch.getTier() == LV && !hatch.isExport,
                    "The tower heat part must be the crafted LV input hatch");
            return true;
        }

        // ---------------------------------------------------------------------------------------
        // The real batch
        // ---------------------------------------------------------------------------------------

        private boolean batchDone() {
            captureTowerRecipe();
            h.assertTrue(appliedId != null,
                    "Waiting for the tower to apply the coal dry distillation; " + describeTower());
            h.assertTrue(!tower().getRecipeLogic().isWorking(),
                    "Waiting for the tower batch to finish; " + describeTower());
            h.assertTrue(HeatTestRig.totalCount(towerItemIn().getInventory()) == 0,
                    "The tower batch must consume all eight coal; " + describeTower());
            h.assertTrue(cokeCount() == 2,
                    "The tower batch must output exactly two coke, found " + cokeCount() + "; "
                            + describeTower());
            h.assertTrue(towerFluidAmount(rawCoalGas()) == 4_000
                            && towerFluidAmount(rawCoalTar()) == 4_000
                            && towerFluidAmount(creosote()) == 4_000,
                    "The tower batch must output 4000 mB of each fraction; " + describeTower());
            int filledOutputs = filledFluidOutputs();
            h.assertTrue(filledOutputs == COAL_FLUID_FRACTIONS,
                    "The coal batch must fill exactly " + COAL_FLUID_FRACTIONS + " of the "
                            + FLUID_OUTPUTS + " fraction hatches and leave the rest empty, filled "
                            + filledOutputs + "; " + describeTower());
            h.assertTrue(tower().getHeatBank().getTemperature() >= 573,
                    "The bank must stay above 573 K for the whole batch; " + describeTower());
            CampaignHeatSupply.assertWarm(s, towerCell(1, -2, 1), 573);
            h.assertTrue(source().getHeatContainer().getTemperature() >= 573,
                    "The lava source must stay above 573 K for the whole batch; " + describeSource());
            return true;
        }

        private void captureTowerRecipe() {
            GTRecipe last = tower().getRecipeLogic().getLastRecipe();
            if (last == null || !COAL_RECIPE.equals(last.getId())) return;
            appliedId = last.getId().toString();
            appliedDuration = last.duration;
            appliedHeat = HeatTestRig.heatInputOf(last);
            appliedParallels = last.parallels;
        }

        private void bankTowerBatch() {
            h.assertTrue(COAL_RECIPE.toString().equals(appliedId),
                    "The applied recipe must be the real " + COAL_RECIPE + ", got " + appliedId);
            h.assertTrue(appliedDuration == 1_000,
                    "The dry distillation must run 1000 ticks at the 673 K bank, got "
                            + appliedDuration);
            h.assertTrue(appliedHeat == 15,
                    "The dry distillation must consume 15 HU/t, got " + appliedHeat);
            h.assertTrue(appliedParallels == 1,
                    "The tower keeps its one-batch parallel limit, got " + appliedParallels);

            // Deposit the two real coke before draining the fractions.
            ItemStack coke = HeatTestRig.takeOutput(towerItemOut().getInventory(),
                    cokeItem(), 2);
            h.assertTrue(coke.getCount() == 2, "The tower did not release two coke");
            s.put(coke);
            h.assertTrue(s.count(cokeId()) == cokeBefore + 2,
                    "The cockpit coke ledger must close, " + cokeBefore + " -> " + s.count(cokeId()));

            // Drain every real fraction hatch into the shared bank. The hatch's getFluidInTank
            // hands back the live internal stack, so the expectation is copied before the drain:
            // drainInternal shrinks that same stack to zero, and comparing against it would read
            // 0 mB rather than the sampled 4000 mB. The copy keeps the expectation immutable, so
            // the equality check below still compares registry fluid identity and exact amount.
            for (int index = 0; index < towerFluidOuts().size(); index++) {
                FluidHatchPartMachine hatch = towerFluidOuts().get(index);
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank).copy();
                    if (stored.isEmpty()) continue;
                    String expectedId = fluidId(stored.getFluid());
                    int expectedMb = stored.getAmount();
                    FluidStack drained = hatch.tank.drainInternal(expectedMb, FluidAction.EXECUTE);
                    h.assertTrue(drained.getAmount() == expectedMb
                                    && drained.getFluid() == stored.getFluid(),
                            "The fraction hatch " + index + " tank " + tank + " must drain exactly "
                                    + expectedId + " x " + expectedMb + " mB sampled before the "
                                    + "drain, got " + describeFluid(drained));
                    s.putFluid(drained);
                }
            }
            h.assertTrue(s.fluidCount(fluidId(rawCoalGas())) == gasBefore + 4_000,
                    "The raw coal gas ledger must close, " + gasBefore + " -> "
                            + s.fluidCount(fluidId(rawCoalGas())));
            h.assertTrue(s.fluidCount(fluidId(rawCoalTar())) == tarBefore + 4_000,
                    "The raw coal tar ledger must close, " + tarBefore + " -> "
                            + s.fluidCount(fluidId(rawCoalTar())));
            h.assertTrue(s.fluidCount(fluidId(creosote())) == creosoteBefore + 4_000,
                    "The creosote ledger must close, " + creosoteBefore + " -> "
                            + s.fluidCount(fluidId(creosote())));

            h.assertTrue(s.count(coalId()) == coalBefore - COAL,
                    "The tower must spend exactly " + COAL + " coal, " + coalBefore + " -> "
                            + s.count(coalId()));
            h.assertTrue(HeatTestRig.totalCount(towerItemOut().getInventory()) == 0,
                    "The tower item output must be empty after depositing the coke");
            for (FluidHatchPartMachine hatch : towerFluidOuts()) {
                h.assertTrue(hatch.tank.getFluidInTank(0).isEmpty(),
                        "All " + FLUID_OUTPUTS + " tower fraction hatches must be empty after "
                                + "depositing");
            }
            h.assertTrue(towerFluidIn().tank.getFluidInTank(0).isEmpty(),
                    "The tower fluid input must stay empty for the item-only dry distillation");
            h.assertTrue(tower().isFormed(), "The tower must stay formed after the batch");
            CampaignHeatSupply.assertWarm(s, towerCell(1, -2, 1), 573);
            h.assertTrue(source().getHeatContainer().getTemperature() >= 573,
                    "The real source must still be hot after the batch; " + describeSource());
        }

        private void finish() {
            GTCEu.LOGGER.info("CampaignDryDistillation completed the real {} batch: 8 coal -> "
                            + "2 coke, 4000 mB raw coal gas, 4000 mB raw coal tar and 4000 mB "
                            + "creosote; tube ledger {} -> {}, LV ledger {} -> {}",
                    appliedId, tubesBefore, s.count(tubeId()), lvBefore, s.count(lvCircuitId()));
        }

        // ---------------------------------------------------------------------------------------
        // Cached production ids
        // ---------------------------------------------------------------------------------------

        private String tubeId() {
            return itemId(GTItems.VACUUM_TUBE.get());
        }

        private String lvCircuitId() {
            return itemId(GTItems.ELECTRONIC_CIRCUIT_LV.get());
        }

        private String rubberPlateId() {
            return itemId(ChemicalHelper.get(TagPrefix.plate, GTMaterials.Rubber).getItem());
        }

        private Item coalIdItem() {
            return ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coal).getItem();
        }

        private String coalId() {
            return itemId(coalIdItem());
        }

        private Item cokeItem() {
            return ChemicalHelper.get(TagPrefix.gem, GTMaterials.Coke).getItem();
        }

        private String cokeId() {
            return itemId(cokeItem());
        }

        private Fluid rawCoalGas() {
            return CoalChemistryMaterials.RAW_COAL_GAS.getFluid(1).getFluid();
        }

        private Fluid rawCoalTar() {
            return CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1).getFluid();
        }

        private Fluid creosote() {
            return GTMaterials.Creosote.getFluid(1).getFluid();
        }

        private Fluid lavaFluid() {
            return GTMaterials.Lava.getFluid(1).getFluid();
        }

        private String steamId() {
            return fluidId(GTMaterials.Steam.getFluid(1).getFluid());
        }

        // ---------------------------------------------------------------------------------------
        // Real machine probes
        // ---------------------------------------------------------------------------------------

        private HeatDistillationTowerMachine tower() {
            return CoalTestRig.machine(h, towerCell(1, 1, 0), HeatDistillationTowerMachine.class,
                    "heat distillation tower");
        }

        private LavaCombustorMachine source() {
            return CoalTestRig.machine(h, towerCell(1, -2, 1), LavaCombustorMachine.class,
                    "ordinary lead lava source");
        }

        private SteamLavaFurnaceMachine lavaFurnace() {
            return CoalTestRig.machine(h, LAVA_FURNACE, SteamLavaFurnaceMachine.class,
                    "steam lava furnace");
        }

        private FluidHatchPartMachine steamHatch() {
            return CoalTestRig.fluidHatch(h, furnaceCell(-1, -1, 0));
        }

        private ItemBusPartMachine steamItemIn() {
            return CoalTestRig.itemBus(h, furnaceCell(-1, 0, 0));
        }

        private FluidHatchPartMachine steamFluidOut() {
            return CoalTestRig.fluidHatch(h, furnaceCell(1, 0, 2));
        }

        private ItemBusPartMachine towerItemIn() {
            return CoalTestRig.itemBus(h, towerCell(0, 1, 0));
        }

        private ItemBusPartMachine towerItemOut() {
            return CoalTestRig.itemBus(h, towerCell(2, 1, 0));
        }

        private FluidHatchPartMachine towerFluidIn() {
            return CoalTestRig.fluidHatch(h, towerCell(0, 1, 1));
        }

        private List<FluidHatchPartMachine> towerFluidOuts() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>(FLUID_OUTPUTS);
            for (int layer = 0; layer < FLUID_OUTPUTS; layer++) {
                hatches.add(CoalTestRig.fluidHatch(h, towerCell(0, 2 + layer, 1)));
            }
            return hatches;
        }

        private int towerFluidAmount(Fluid fluid) {
            int total = 0;
            for (FluidHatchPartMachine hatch : towerFluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (!stored.isEmpty() && stored.getFluid() == fluid) total += stored.getAmount();
                }
            }
            return total;
        }

        /** Counts the single-tank fraction hatches actually holding a fluid at batch completion. */
        private int filledFluidOutputs() {
            int filled = 0;
            for (FluidHatchPartMachine hatch : towerFluidOuts()) {
                if (!hatch.tank.getFluidInTank(0).isEmpty()) filled++;
            }
            return filled;
        }

        private int cokeCount() {
            return HeatTestRig.count(towerItemOut().getInventory(), cokeItem());
        }

        // ---------------------------------------------------------------------------------------
        // Placement and diagnostics
        // ---------------------------------------------------------------------------------------

        private void placeAll(ItemStack stack, List<BlockPos> positions, Direction facing,
                              String label) {
            int before = stack.getCount();
            for (BlockPos pos : positions) place(pos, stack, facing);
            h.assertTrue(stack.getCount() == before - positions.size(),
                    "Placing " + positions.size() + " " + label + " left " + stack);
        }

        private void place(BlockPos pos, ItemStack stack, Direction facing) {
            h.assertTrue(stack != null && !stack.isEmpty(), "Missing crafted part at " + pos);
            Block block = Block.byItem(stack.getItem());
            h.assertTrue(block != Blocks.AIR, stack + " is not a placeable block");
            h.setBlock(pos, CoalTestRig.facing(block, facing));
            stack.shrink(1);
        }

        private void assertEmpty(ItemStack stack, String label) {
            h.assertTrue(stack.isEmpty(),
                    "The crafted " + label + " stock must be spent exactly, " + stack.getCount()
                            + " left");
        }

        private void load(ItemBusPartMachine bus, ItemStack stack) {
            ItemStack remaining = stack.copy();
            var inventory = bus.getInventory();
            for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
                remaining = inventory.insertItem(slot, remaining, false);
            }
            h.assertTrue(remaining.isEmpty(),
                    "The item input must accept " + stack + ", remainder " + remaining);
        }

        private ItemStack craft(ItemStack wanted, int count, String label) {
            return craft(itemId(wanted.getItem()), count, label);
        }

        private ItemStack craft(String id, int count, String label) {
            ItemStack stack = s.make(id, count);
            h.assertTrue(stack != null && stack.getCount() == count && id.equals(stackId(stack)),
                    "CampaignStock.make(" + id + ", " + count + ") for " + label + " returned "
                            + stack);
            return stack;
        }

        private String describeSource() {
            LavaCombustorMachine machine = source();
            HeatContainerView view = new HeatContainerView(machine.getHeatContainer());
            return "T=" + view.temperature + " K HU=" + view.heat + "/" + view.capacity
                    + " burning=" + machine.isBurning() + " fuel="
                    + machine.fuelTank.getFluidInTank(0).getAmount() + " mB";
        }

        private String describeTower() {
            HeatDistillationTowerMachine machine = tower();
            var logic = machine.getRecipeLogic();
            HeatBank bank = machine.getHeatBank();
            return "formed=" + machine.isFormed() + " err=" + machine.getMultiblockState().error
                    + " bankHU=" + bank.getHeatStored() + "/" + bank.getHeatCapacity()
                    + " bankT=" + bank.getTemperature() + "K logic=" + logic.getStatus()
                    + " progress=" + logic.getProgress() + "/" + logic.getDuration();
        }

        private String describeLavaFurnace() {
            SteamLavaFurnaceMachine machine = lavaFurnace();
            return "formed=" + machine.isFormed() + " err=" + machine.getMultiblockState().error
                    + " facing=" + machine.getFrontFacing()
                    + " backCentre=" + h.getBlockState(furnaceCell(0, -1, 2))
                    + " logic=" + machine.getRecipeLogic().getStatus()
                    + " lava=" + steamFluidOut().tank.getFluidInTank(0).getAmount()
                    + " mB steam=" + steamHatch().tank.getFluidInTank(0).getAmount() + " mB";
        }

        private String itemId(Item item) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
            h.assertTrue(key != null, "Unregistered campaign item " + item);
            return key.toString();
        }

        private String stackId(ItemStack stack) {
            return itemId(stack.getItem());
        }

        private String fluidId(Fluid fluid) {
            ResourceLocation key = BuiltInRegistries.FLUID.getKey(fluid);
            h.assertTrue(key != null, "Unregistered campaign fluid " + fluid);
            return key.toString();
        }

        /** Diagnostic view: registry fluid id and mB, empty-safe so a failed drain still reports. */
        private String describeFluid(FluidStack stack) {
            if (stack == null || stack.isEmpty()) return "empty";
            ResourceLocation key = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
            return (key != null ? key.toString() : String.valueOf(stack.getFluid()))
                    + " x " + stack.getAmount() + " mB";
        }

        /** Small value view so diagnostics never retain a mutable container. */
        private record HeatContainerView(int temperature, long heat, long capacity) {
            private HeatContainerView(dev.stellarquantum.steam.heat.HeatContainer container) {
                this(container.getTemperature(), container.getHeatStored(), container.getHeatCapacity());
            }
        }
    }

    /** Sequence helper; every wait is bounded so a stuck stage reports instead of burning the test. */
    private static final class Steps {
        private final GameTestSequence q;
        private final GameTestHelper h;

        private Steps(GameTestSequence q, GameTestHelper h) {
            this.q = q;
            this.h = h;
        }

        private void exec(Runnable step) {
            // Vanilla records a failed action but continues its queue within that same tick.
            // Waiting for the next tick preserves the first failure and its diagnostics.
            q.thenExecute(step).thenIdle(1);
        }

        private void waitFor(String label, Runnable check, int timeoutTicks) {
            long[] start = new long[1];
            String[] timeout = new String[1];
            q.thenExecute(() -> start[0] = h.getTick());
            q.thenWaitUntil(() -> {
                try {
                    check.run();
                } catch (GameTestAssertException pending) {
                    if (h.getTick() - start[0] < timeoutTicks) throw pending;
                    timeout[0] = pending.getMessage();
                }
            });
            exec(() -> h.assertTrue(timeout[0] == null, label + ": " + timeout[0]));
        }
    }
}
