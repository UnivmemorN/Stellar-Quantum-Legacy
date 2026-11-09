package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Aluminium coil endpoints for the single circuit campaign: 42 naturally ground sapphire gems from
 * a real low-pressure steam forge hammer, then 14 real aluminium plates from a real LV bender.
 *
 * <p>{@link #appendSapphires} crafts {@code gtceu:lp_steam_forge_hammer} through the loaded
 * workbench recipes, places it at {@code (44,4,8)}, loads 42 natural {@code gtceu:raw_sapphire}
 * into the real external item import slot and feeds the real steam slot only from the campaign
 * bank. Every gem is drained from the real export handler. The gem item is resolved with
 * {@code ChemicalHelper.get(TagPrefix.gem, GTMaterials.Sapphire)} so no item id is guessed.</p>
 *
 * <p>{@link #appendPlates} crafts a real {@code gtceu:lp_steam_compressor} through the loaded
 * workbench recipes, places it at {@code (44,4,5)} and hands its real item slot nine earned
 * aluminium nuggets at a time while feeding its real steam slot only from the campaign bank. The
 * compressor runs the loaded native {@code gtceu:compressor/compress_aluminium_nugget_to_ingot}
 * recipe with its own recipe-manager duration and EU cost, and the 14 real ingots are drained into
 * the bank. The stage then places a real LV bender at {@code (46,4,8)} and a real LV steam turbine
 * at {@code (46,4,9)} whose output face sits directly on the bender, configures the bender with the
 * player-usable integrated circuit 1 and runs it 14 times, draining the 14 plates from the real
 * export handler. Steam comes only from the finite bank.</p>
 *
 * <p>Neither method writes a recipe progress, a power amount or a fabricated product. Both start
 * from a zero product count and close their bank ledgers, so a failure keeps a real diagnosis:
 * machine state, bank state and drawn steam.</p>
 */
public final class CampaignAluminiumEndpoints {

    private static final String STEAM_ID = "gtceu:steam";
    private static final String RAW_SAPPHIRE_ID = "gtceu:raw_sapphire";
    private static final String FORGE_HAMMER_ID = "gtceu:lp_steam_forge_hammer";
    private static final String STEAM_COMPRESSOR_ID = "gtceu:lp_steam_compressor";

    private static final int SAPPHIRE_GEMS = 42;
    private static final int ALUMINIUM_INGOTS = 14;
    private static final int NUGGETS_PER_INGOT = 9;
    private static final int ALUMINIUM_NUGGETS = ALUMINIUM_INGOTS * NUGGETS_PER_INGOT;

    /**
     * Bounded waits; the probe fixture allows 30,000 ticks for the whole aluminium route. The
     * native 300 t compressor recipe runs 600 t in an LP steam machine and every ingot pays its
     * own restart, so the compressor budget is {@code 14 * (600 + 20)} plus margin = 10,000.
     */
    private static final int SAPPHIRE_DEADLINE_TICKS = 10_000;
    private static final int COMPRESSOR_RECIPE_TICKS = 600;
    private static final int COMPRESSOR_RESTART_TICKS = 20;
    private static final int COMPRESSOR_DEADLINE_TICKS =
            ALUMINIUM_INGOTS * (COMPRESSOR_RECIPE_TICKS + COMPRESSOR_RESTART_TICKS) + 1_320;
    private static final int PLATE_DEADLINE_TICKS = 6_000;

    private static final BlockPos SAPPHIRE_HAMMER = new BlockPos(44, 4, 8);
    private static final BlockPos INGOT_COMPRESSOR = new BlockPos(44, 4, 5);
    private static final BlockPos PLATE_BENDER = new BlockPos(46, 4, 8);
    private static final BlockPos PLATE_TURBINE = new BlockPos(46, 4, 9);

    private CampaignAluminiumEndpoints() {}

    /** Appends the real sapphire forge-hammer stage; on return the bank holds 42 sapphire gems. */
    public static void appendSapphires(GameTestSequence q, CampaignStock s) {
        SapphireStage[] stage = new SapphireStage[1];
        q.thenExecute(() -> {
            try {
                stage[0] = SapphireStage.build(s);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignAluminiumEndpoints could not start the sapphire hammer",
                        failure);
                throw new IllegalStateException(
                        "CampaignAluminiumEndpoints sapphire setup: " + failure.getMessage(),
                        failure);
            }
        })
                .thenWaitUntil(() -> stage[0].waitGems())
                .thenExecute(() -> stage[0].finish());
    }

    /** Appends the real steam-compression and LV-bender stages; on return the bank holds 14 plates. */
    public static void appendPlates(GameTestSequence q, CampaignStock s) {
        PlateStage[] stage = new PlateStage[1];
        q.thenExecute(() -> {
            try {
                stage[0] = PlateStage.build(s);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignAluminiumEndpoints could not start the plate stage",
                        failure);
                throw new IllegalStateException(
                        "CampaignAluminiumEndpoints plate setup: " + failure.getMessage(), failure);
            }
        })
                .thenWaitUntil(() -> stage[0].waitIngots())
                .thenExecute(() -> {
                    // The earned 14 ingots are transferred and the LV plate rig is built in this
                    // step. GameTestSequence only records GameTestAssertExceptions thrown here;
                    // every later step still runs in the same tick, so an unrecorded failure would
                    // be masked by the next step. Record the real failure and fail the test with
                    // it before the sequence can reach the plate wait.
                    try {
                        stage[0].transferIngots();
                    } catch (RuntimeException failure) {
                        stage[0].recordRigFailure(failure);
                        GTCEu.LOGGER.error("CampaignAluminiumEndpoints could not hand the "
                                + ALUMINIUM_INGOTS + " earned " + stage[0].ingotId()
                                + " to the LV plate rig or build it; the real failure follows: "
                                + stage[0].diagnose(), failure);
                        if (failure instanceof GameTestAssertException assertFailure) {
                            throw assertFailure;
                        }
                        throw new GameTestAssertException(
                                "CampaignAluminiumEndpoints transferIngots failed: " + failure);
                    }
                })
                .thenWaitUntil(() -> stage[0].waitPlates())
                .thenExecute(() -> stage[0].finishPlates());
    }

    // ---------------------------------------------------------------------------------------------
    // Sapphire forge hammer: real steam slot, real external item slot, real export extraction
    // ---------------------------------------------------------------------------------------------

    private static final class SapphireStage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final SimpleSteamMachine hammer;
        private final String gemId;
        private final int rawBefore;
        private final int steamBefore;

        private int ticks;
        private int steamDrawn;

        private SapphireStage(CampaignStock s, SimpleSteamMachine hammer, String gemId,
                int rawBefore, int steamBefore) {
            this.s = s;
            this.h = s.h;
            this.hammer = hammer;
            this.gemId = gemId;
            this.rawBefore = rawBefore;
            this.steamBefore = steamBefore;
        }

        private static SapphireStage build(CampaignStock s) {
            GameTestHelper h = s.h;
            String gemId = itemId(ChemicalHelper.get(TagPrefix.gem, GTMaterials.Sapphire));
            int rawBefore = s.count(RAW_SAPPHIRE_ID);
            int steamBefore = s.fluidCount(STEAM_ID);

            h.assertTrue(s.count(gemId) == 0,
                    "The sapphire endpoint must start with zero " + gemId + ", found "
                            + s.count(gemId));
            h.assertTrue(rawBefore >= SAPPHIRE_GEMS,
                    "The finite bank must hold " + SAPPHIRE_GEMS + " natural " + RAW_SAPPHIRE_ID
                            + ", found " + rawBefore);
            h.assertTrue(steamBefore > 0,
                    "The bank must hold steam before the forge hammer runs, found " + steamBefore
                            + " mB");

            ItemStack crafted = craft(s, FORGE_HAMMER_ID, 1);
            place(s, SAPPHIRE_HAMMER, crafted, FORGE_HAMMER_ID);
            MetaMachine machine = MetaMachine.getMachine(h.getLevel(),
                    h.absolutePos(SAPPHIRE_HAMMER));
            h.assertTrue(machine instanceof SimpleSteamMachine,
                    FORGE_HAMMER_ID + " must place a real GTM SimpleSteamMachine, found "
                            + machine);
            SimpleSteamMachine hammer = (SimpleSteamMachine) machine;
            h.assertTrue(hammer.importItems.getSlots() > 0,
                    "The real steam forge hammer must expose an external item import slot");
            h.assertTrue(hammer.steamTank.getTankCapacity(0) > 0,
                    "The real steam forge hammer must expose a real steam slot");

            ItemStack raw = s.take(RAW_SAPPHIRE_ID, SAPPHIRE_GEMS);
            h.assertTrue(raw != null && raw.getCount() == SAPPHIRE_GEMS
                            && RAW_SAPPHIRE_ID.equals(itemId(raw.getItem())),
                    "The bank must supply " + SAPPHIRE_GEMS + " natural raw sapphire, found "
                            + raw);
            h.assertTrue(hammer.importItems.insertItem(0, raw, false).isEmpty(),
                    "The real steam forge hammer rejected the " + SAPPHIRE_GEMS
                            + " natural raw sapphire");
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints placed the real LP steam forge hammer at "
                    + "{} with {} natural raw sapphire", SAPPHIRE_HAMMER, SAPPHIRE_GEMS);
            return new SapphireStage(s, hammer, gemId, rawBefore, steamBefore);
        }

        private void waitGems() {
            if (++ticks > SAPPHIRE_DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignAluminiumEndpoints exceeded "
                        + SAPPHIRE_DEADLINE_TICKS + " ticks forging sapphire: " + diagnose());
            }
            steamDrawn += refillSteam(s, hammer.steamTank);
            int made = count(hammer.exportItems, gemId);
            h.assertTrue(made >= SAPPHIRE_GEMS,
                    "Waiting for " + SAPPHIRE_GEMS + " " + gemId
                            + " from the real steam forge hammer, found " + made + " ("
                            + diagnose() + ")");
        }

        private void finish() {
            int collected = collect(s, hammer.exportItems, gemId);
            h.assertTrue(collected == SAPPHIRE_GEMS,
                    "The real steam forge hammer must emit exactly " + SAPPHIRE_GEMS + " " + gemId
                            + ", drained " + collected + " (" + diagnose() + ")");
            h.assertTrue(s.count(gemId) == SAPPHIRE_GEMS,
                    "The bank must hold exactly " + SAPPHIRE_GEMS + " earned " + gemId
                            + ", found " + s.count(gemId));
            h.assertTrue(hammer.importItems.getStackInSlot(0).isEmpty(),
                    "The forge hammer must consume every natural raw sapphire, found "
                            + hammer.importItems.getStackInSlot(0));
            h.assertTrue(s.count(RAW_SAPPHIRE_ID) == rawBefore - SAPPHIRE_GEMS,
                    "The raw sapphire ledger must close: " + rawBefore + " -> "
                            + s.count(RAW_SAPPHIRE_ID));
            GTRecipe last = hammer.getRecipeLogic().getLastRecipe();
            h.assertTrue(last != null,
                    "The real steam forge hammer must run a loaded recipe, last was null ("
                            + diagnose() + ")");
            h.assertTrue(outputs(last, gemId),
                    "The forge hammer must run a loaded recipe that outputs " + gemId
                            + ", last was " + last.getId());
            h.assertTrue(steamDrawn > 0 && steamBefore - s.fluidCount(STEAM_ID) == steamDrawn,
                    "The sapphire steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(STEAM_ID) + " with " + steamDrawn + " mB drawn");
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints forged {} real {} from {} natural raw "
                    + "sapphire using {} mB of banked steam", SAPPHIRE_GEMS, gemId, SAPPHIRE_GEMS,
                    steamDrawn);
        }

        private String diagnose() {
            return "ticks=" + ticks
                    + ", hammer=" + describe(hammer)
                    + ", hammerSteam=" + fluidAmount(hammer.steamTank, STEAM_ID) + " mB"
                    + ", hammerExports=" + count(hammer.exportItems, gemId)
                    + ", hammerInput=" + hammer.importItems.getStackInSlot(0)
                    + ", bank[rawSapphire=" + s.count(RAW_SAPPHIRE_ID)
                    + ", gems=" + s.count(gemId) + ", steam=" + s.fluidCount(STEAM_ID) + " mB]";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Ingot compression and plate bending: real steam compressor, then real LV turbine + bender
    // ---------------------------------------------------------------------------------------------

    private static final class PlateStage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final SimpleSteamMachine compressor;
        private final String nuggetId;
        private final String ingotId;
        private final String plateId;
        private final int nuggetsBefore;
        private final int steamBefore;

        private SimpleTieredMachine bender;
        private SimpleGeneratorMachine turbine;
        private int benderSteamBefore;
        /** The real failure that stopped the ingot transfer / LV rig build, for later steps. */
        private RuntimeException rigFailure;

        private int compressorTicks;
        private int compressorSteamDrawn;
        private int fedNuggets;
        private int ingotsCollected;

        private int plateTicks;
        private int turbineSteamDrawn;

        private PlateStage(CampaignStock s, SimpleSteamMachine compressor, String nuggetId,
                String ingotId, String plateId, int nuggetsBefore, int steamBefore) {
            this.s = s;
            this.h = s.h;
            this.compressor = compressor;
            this.nuggetId = nuggetId;
            this.ingotId = ingotId;
            this.plateId = plateId;
            this.nuggetsBefore = nuggetsBefore;
            this.steamBefore = steamBefore;
        }

        private String ingotId() {
            return ingotId;
        }

        private void recordRigFailure(RuntimeException failure) {
            if (rigFailure == null) this.rigFailure = failure;
        }

        /**
         * Refuses to run a later plate step after the ingot transfer/LV rig build failed, and
         * reports the recorded real failure instead of letting a null bender/turbine turn it into
         * an unrelated NullPointerException.
         */
        private void requirePlateRig(String action) {
            if (rigFailure != null) {
                throw new GameTestAssertException("CampaignAluminiumEndpoints cannot " + action
                        + ": the ingot transfer / LV rig setup already failed with " + rigFailure
                        + " (" + diagnose() + ")");
            }
            h.assertTrue(bender != null && turbine != null,
                    "CampaignAluminiumEndpoints cannot " + action
                            + ": the LV plate rig is incomplete, bender=" + bender
                            + ", turbine=" + turbine + " (" + diagnose() + ")");
        }

        private static PlateStage build(CampaignStock s) {
            GameTestHelper h = s.h;
            String nuggetId = itemId(ChemicalHelper.get(TagPrefix.nugget, GTMaterials.Aluminium));
            String ingotId = itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Aluminium));
            String plateId = itemId(ChemicalHelper.get(TagPrefix.plate, GTMaterials.Aluminium));

            h.assertTrue(s.count(plateId) == 0,
                    "The plate endpoint must start with zero " + plateId + ", found "
                            + s.count(plateId));
            h.assertTrue(s.count(ingotId) == 0,
                    "The plate endpoint must start from the EBF's aluminium nuggets, found "
                            + s.count(ingotId) + " pre-made " + ingotId);
            int nuggetsBefore = s.count(nuggetId);
            h.assertTrue(nuggetsBefore >= ALUMINIUM_NUGGETS,
                    "The bank must hold " + ALUMINIUM_NUGGETS + " " + nuggetId + ", found "
                            + nuggetsBefore);
            int steamBefore = s.fluidCount(STEAM_ID);
            h.assertTrue(steamBefore > 0,
                    "The bank must hold steam before the steam compressor runs, found " + steamBefore
                            + " mB");

            // The real LP steam compressor folds nine aluminium nuggets into one ingot per run of
            // the loaded native gtceu:compressor/compress_aluminium_nugget_to_ingot recipe. Its
            // duration and EU cost stay whatever the real recipe manager supplies.
            ItemStack crafted = craft(s, STEAM_COMPRESSOR_ID, 1);
            place(s, INGOT_COMPRESSOR, crafted, STEAM_COMPRESSOR_ID);
            MetaMachine machine = MetaMachine.getMachine(h.getLevel(),
                    h.absolutePos(INGOT_COMPRESSOR));
            h.assertTrue(machine instanceof SimpleSteamMachine,
                    STEAM_COMPRESSOR_ID + " must place a real GTM SimpleSteamMachine, found "
                            + machine);
            SimpleSteamMachine compressor = (SimpleSteamMachine) machine;
            h.assertTrue(compressor.importItems.getSlots() > 0,
                    "The real steam compressor must expose an external item import slot");
            h.assertTrue(compressor.steamTank.getTankCapacity(0) > 0,
                    "The real steam compressor must expose a real steam slot");
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints placed the real LP steam compressor at {} "
                    + "for {} aluminium nuggets", INGOT_COMPRESSOR, ALUMINIUM_NUGGETS);
            return new PlateStage(s, compressor, nuggetId, ingotId, plateId, nuggetsBefore,
                    steamBefore);
        }

        private void waitIngots() {
            if (++compressorTicks > COMPRESSOR_DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignAluminiumEndpoints exceeded "
                        + COMPRESSOR_DEADLINE_TICKS + " ticks compressing aluminium: "
                        + diagnose());
            }
            compressorSteamDrawn += refillSteam(s, compressor.steamTank);
            ingotsCollected += collect(s, compressor.exportItems, ingotId);
            if (ingotsCollected < ALUMINIUM_INGOTS) feedNuggets();
            h.assertTrue(ingotsCollected >= ALUMINIUM_INGOTS,
                    "Waiting for " + ALUMINIUM_INGOTS + " " + ingotId
                            + " from the real steam compressor, found " + ingotsCollected + " ("
                            + diagnose() + ")");
        }

        /** Hands the compressor the next real nine-nugget batch, charged to the campaign bank. */
        private void feedNuggets() {
            if (fedNuggets >= ALUMINIUM_NUGGETS) return;
            if (!compressor.importItems.getStackInSlot(0).isEmpty()) return;
            ItemStack batch = s.take(nuggetId, NUGGETS_PER_INGOT);
            h.assertTrue(batch != null && batch.getCount() == NUGGETS_PER_INGOT
                            && nuggetId.equals(itemId(batch.getItem())),
                    "The bank must supply " + NUGGETS_PER_INGOT + " " + nuggetId
                            + " for the compressor, found " + batch);
            ItemStack leftover = compressor.importItems.insertItem(0, batch, false);
            h.assertTrue(leftover.isEmpty(),
                    "The real steam compressor rejected its " + NUGGETS_PER_INGOT
                            + " aluminium nuggets, left " + leftover);
            fedNuggets += NUGGETS_PER_INGOT;
        }

        private void transferIngots() {
            h.assertTrue(ingotsCollected == ALUMINIUM_INGOTS,
                    "The real steam compressor must emit exactly " + ALUMINIUM_INGOTS + " "
                            + ingotId + ", drained " + ingotsCollected + " (" + diagnose() + ")");
            h.assertTrue(fedNuggets == ALUMINIUM_NUGGETS,
                    "The steam compressor must consume exactly " + ALUMINIUM_NUGGETS
                            + " aluminium nuggets, fed " + fedNuggets);
            h.assertTrue(compressor.importItems.getStackInSlot(0).isEmpty(),
                    "The steam compressor must consume every aluminium nugget, found "
                            + compressor.importItems.getStackInSlot(0));
            h.assertTrue(s.count(ingotId) == ALUMINIUM_INGOTS,
                    "The bank must hold exactly " + ALUMINIUM_INGOTS + " earned aluminium ingots, "
                            + "found " + s.count(ingotId));
            h.assertTrue(s.count(nuggetId) == nuggetsBefore - ALUMINIUM_NUGGETS,
                    "The aluminium nugget ledger must close: " + nuggetsBefore + " -> "
                            + s.count(nuggetId));
            GTRecipe last = compressor.getRecipeLogic().getLastRecipe();
            h.assertTrue(last != null,
                    "The real steam compressor must run a loaded recipe, last was null ("
                            + diagnose() + ")");
            h.assertTrue(outputs(last, ingotId),
                    "The steam compressor must run a loaded recipe that outputs " + ingotId
                            + ", last was " + last.getId());
            h.assertTrue(compressorSteamDrawn > 0
                            && steamBefore - s.fluidCount(STEAM_ID) == compressorSteamDrawn,
                    "The ingot steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(STEAM_ID) + " with " + compressorSteamDrawn + " mB drawn");
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints compressed {} real {} from {} aluminium "
                    + "nuggets using {} mB of banked steam", ALUMINIUM_INGOTS, ingotId,
                    ALUMINIUM_NUGGETS, compressorSteamDrawn);

            // Feed the earned ingots to the existing real LV bender, powered by a real LV turbine.
            ItemStack ingots = s.take(ingotId, ALUMINIUM_INGOTS);
            h.assertTrue(ingots != null && ingots.getCount() == ALUMINIUM_INGOTS
                            && ingotId.equals(itemId(ingots.getItem())),
                    "The bank must supply " + ALUMINIUM_INGOTS + " " + ingotId
                            + " to the bender, found " + ingots);
            h.assertTrue(s.count(ingotId) == 0,
                    "The aluminium ingot ledger must close, found " + s.count(ingotId));

            bender = placeProcessor(s, PLATE_BENDER, machineId(GTMachines.BENDER[GTValues.LV]));
            turbine = placeGenerator(s, PLATE_TURBINE,
                    machineId(GTMachines.STEAM_TURBINE[GTValues.LV]));

            h.assertTrue(bender.energyContainer.getInputVoltage() == 32
                            && turbine.energyContainer.getOutputVoltage() == 32,
                    "The plate rig must run at real LV 32 V, found bender="
                            + bender.energyContainer.getInputVoltage() + ", turbine="
                            + turbine.energyContainer.getOutputVoltage());

            // The turbine's real front face sits directly on the bender's input face.
            turbine.setFrontFacing(Direction.NORTH);
            h.assertTrue(turbine.getFrontFacing() == Direction.NORTH,
                    "The LV steam turbine must face the LV bender (NORTH), found "
                            + turbine.getFrontFacing());
            h.assertTrue(turbine.getPos().relative(Direction.NORTH).equals(bender.getPos()),
                    "The LV steam turbine at " + turbine.getPos()
                            + " must sit directly on the NORTH face of the LV bender at "
                            + bender.getPos());
            h.assertTrue(turbine.energyContainer.outputsEnergy(Direction.NORTH)
                            && bender.energyContainer.inputsEnergy(Direction.SOUTH),
                    "The turbine and the LV bender must exchange GTM energy directly on "
                            + Direction.NORTH);

            bender.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
            h.assertTrue(ItemStack.isSameItemSameTags(
                            bender.getCircuitInventory().getStackInSlot(0),
                            IntCircuitBehaviour.stack(1)),
                    "The LV bender must be configured with the player-usable integrated circuit 1, "
                            + "found " + bender.getCircuitInventory().getStackInSlot(0));

            h.assertTrue(bender.importItems.insertItem(0, ingots, false).isEmpty(),
                    "The real LV bender rejected its " + ALUMINIUM_INGOTS
                            + " aluminium ingots");
            h.assertTrue(bender.importItems.getStackInSlot(0).getCount() == ALUMINIUM_INGOTS,
                    "The LV bender must hold " + ALUMINIUM_INGOTS + " aluminium ingots, found "
                            + bender.importItems.getStackInSlot(0));
            benderSteamBefore = s.fluidCount(STEAM_ID);
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints fed {} real ingots to the LV bender at {}",
                    ALUMINIUM_INGOTS, PLATE_BENDER);
        }

        private void waitPlates() {
            // Never let a failed transfer surface as a bare NPE here: the transfer step records
            // the real failure and this step reports it verbatim instead.
            requirePlateRig("bend plates");
            if (++plateTicks > PLATE_DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignAluminiumEndpoints exceeded "
                        + PLATE_DEADLINE_TICKS + " ticks bending plates: " + diagnose());
            }
            turbineSteamDrawn += refillSteam(s, turbine.importFluids);
            int made = count(bender.exportItems, plateId);
            h.assertTrue(made >= ALUMINIUM_INGOTS,
                    "Waiting for " + ALUMINIUM_INGOTS + " " + plateId
                            + " from the real LV bender, found " + made + " (" + diagnose() + ")");
        }

        private void finishPlates() {
            requirePlateRig("finish plates");
            int collected = collect(s, bender.exportItems, plateId);
            h.assertTrue(collected == ALUMINIUM_INGOTS,
                    "The real LV bender must emit exactly " + ALUMINIUM_INGOTS + " " + plateId
                            + ", drained " + collected + " (" + diagnose() + ")");
            h.assertTrue(s.count(plateId) == ALUMINIUM_INGOTS,
                    "The bank must hold exactly " + ALUMINIUM_INGOTS + " earned " + plateId
                            + ", found " + s.count(plateId));
            h.assertTrue(bender.importItems.getStackInSlot(0).isEmpty(),
                    "The bender must consume all " + ALUMINIUM_INGOTS + " aluminium ingots, found "
                            + bender.importItems.getStackInSlot(0));
            h.assertTrue(s.count(ingotId) == 0,
                    "The aluminium ingot ledger must close, found " + s.count(ingotId));
            h.assertTrue(ItemStack.isSameItemSameTags(
                            bender.getCircuitInventory().getStackInSlot(0),
                            IntCircuitBehaviour.stack(1)),
                    "The bender program must stay on integrated circuit 1, found "
                            + bender.getCircuitInventory().getStackInSlot(0));
            GTRecipe last = bender.getRecipeLogic().getLastRecipe();
            h.assertTrue(last != null,
                    "The real LV bender must run a loaded recipe, last was null (" + diagnose()
                            + ")");
            h.assertTrue(outputs(last, plateId),
                    "The LV bender must run a loaded recipe that outputs " + plateId
                            + ", last was " + last.getId());
            h.assertTrue(turbineSteamDrawn > 0
                            && benderSteamBefore - s.fluidCount(STEAM_ID) == turbineSteamDrawn,
                    "The plate steam ledger must close: " + benderSteamBefore + " -> "
                            + s.fluidCount(STEAM_ID) + " with " + turbineSteamDrawn + " mB drawn");
            GTCEu.LOGGER.info("CampaignAluminiumEndpoints bent {} real {} from {} real ingots "
                    + "using {} mB of banked steam", ALUMINIUM_INGOTS, plateId, ALUMINIUM_INGOTS,
                    turbineSteamDrawn);
        }

        private String diagnose() {
            return "ticks=" + compressorTicks + "/" + plateTicks
                    + ", compressor=" + describe(compressor)
                    + ", compressed[fed=" + fedNuggets + ", ingots=" + ingotsCollected
                    + ", exports=" + count(compressor.exportItems, ingotId)
                    + ", input=" + compressor.importItems.getStackInSlot(0)
                    + ", steam=" + fluidAmount(compressor.steamTank, STEAM_ID) + " mB]"
                    + ", bender=" + (bender == null ? "not placed" : describe(bender))
                    + ", benderExports=" + (bender == null ? 0 : count(bender.exportItems, plateId))
                    + ", benderInput=" + (bender == null ? "n/a"
                            : bender.importItems.getStackInSlot(0))
                    + ", circuit=" + (bender == null ? "n/a"
                            : bender.getCircuitInventory().getStackInSlot(0))
                    + ", turbineSteam=" + (turbine == null ? "n/a"
                            : fluidAmount(turbine.importFluids, STEAM_ID) + " mB")
                    + ", bank[nuggets=" + s.count(nuggetId)
                    + ", ingots=" + s.count(ingotId)
                    + ", plates=" + s.count(plateId) + ", steam=" + s.fluidCount(STEAM_ID)
                    + " mB]";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rig plumbing, real-plumbing failure and diagnostics
    // ---------------------------------------------------------------------------------------------

    private static SimpleGeneratorMachine placeGenerator(CampaignStock s, BlockPos pos,
            String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleGeneratorMachine,
                id + " must place a simple generator, found " + machine);
        return (SimpleGeneratorMachine) machine;
    }

    private static SimpleTieredMachine placeProcessor(CampaignStock s, BlockPos pos, String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleTieredMachine,
                id + " must place a single-block processor, found " + machine);
        return (SimpleTieredMachine) machine;
    }

    private static void place(CampaignStock s, BlockPos pos, ItemStack crafted, String id) {
        s.h.assertTrue(s.h.getBlockState(pos).isAir(),
                "The aluminium endpoint rig needs empty space at " + pos + ", found "
                        + s.h.getBlockState(pos));
        Block block = Block.byItem(crafted.getItem());
        s.h.assertTrue(block != Blocks.AIR, "Crafted " + id + " has no placeable block form");
        s.h.setBlock(pos, block);
    }

    private static ItemStack craft(CampaignStock s, String id, int count) {
        ItemStack crafted = s.make(id, count);
        s.h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == count,
                "CampaignStock.make(" + id + ", " + count + ") returned " + crafted);
        return crafted;
    }

    /** Fills the real steam tank with exactly the steam the campaign bank can still supply. */
    private static int refillSteam(CampaignStock s, IFluidHandler tank) {
        int capacity = tank.getTankCapacity(0);
        require(capacity > 0, "The real steam machine must expose a positive tank");
        int space = capacity - tank.getFluidInTank(0).getAmount();
        int available = s.fluidCount(STEAM_ID);
        if (space <= 0 || available <= 0) return 0;
        int accepted = tank.fill(GTMaterials.Steam.getFluid(Math.min(space, available)),
                FluidAction.SIMULATE);
        if (accepted <= 0) return 0;
        FluidStack steam = s.takeFluid(STEAM_ID, accepted);
        require(steam != null && steam.getAmount() == accepted,
                "The bank returned " + steam + " for " + accepted + " mB of steam");
        int filled = tank.fill(steam, FluidAction.EXECUTE);
        require(filled == accepted,
                "The real steam machine rejected " + accepted + " mB of steam, accepted " + filled);
        return filled;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static int count(IItemHandler handler, String id) {
        int total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) total += stack.getCount();
        }
        return total;
    }

    private static int collect(CampaignStock s, IItemHandler handler, String id) {
        int total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
            ItemStack extracted = handler.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                total += extracted.getCount();
                s.put(extracted);
            }
        }
        return total;
    }

    /** True when the applied real recipe really emits the item, whatever its recipe id is named. */
    private static boolean outputs(GTRecipe recipe, String id) {
        for (var output : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(output.content).getItems()) {
                if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) return true;
            }
        }
        return false;
    }

    private static int fluidAmount(IFluidHandler tank, String id) {
        int total = 0;
        for (int i = 0; i < tank.getTanks(); i++) {
            FluidStack stack = tank.getFluidInTank(i);
            if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private static String describe(SimpleSteamMachine machine) {
        var logic = machine.getRecipeLogic();
        GTRecipe last = logic.getLastRecipe();
        return logic.getStatus() + (last == null ? "" : " " + last.getId().getPath()) + " "
                + logic.getProgress() + "/" + logic.getMaxProgress();
    }

    private static String describe(SimpleTieredMachine machine) {
        var logic = machine.getRecipeLogic();
        GTRecipe last = logic.getLastRecipe();
        return logic.getStatus() + (last == null ? "" : " " + last.getId().getPath()) + " "
                + logic.getProgress() + "/" + logic.getMaxProgress();
    }

    private static String machineId(MachineDefinition definition) {
        return itemId(definition.asStack());
    }

    private static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("Empty item has no id");
        }
        return itemId(stack.getItem());
    }

    private static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) throw new IllegalStateException("Unregistered item " + item);
        return key.toString();
    }

    private static String fluidId(net.minecraft.world.level.material.Fluid fluid) {
        ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fluid);
        if (key == null) throw new IllegalStateException("Unregistered fluid " + fluid);
        return key.toString();
    }
}
