package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.MaintenanceHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.MufflerPartMachine;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Steam-era blast stage: one real formed electric blast furnace, 16 earned cupronickel coils, the
 * 42 real sapphire gems banked by the parent stage and four real LV steam turbines feeding two 2 A
 * hatches through bare nickel wires. Every block is bought from the shared bank, the native
 * 320-tick / 100 EU/t / 1200 K recipe is observed per gem, and the maintenance hatch is repaired
 * once through its own native button handler with six real, durability-charged tools.
 */
final class CampaignBlast {

    private static final String STEAM = "gtceu:steam";
    private static final BlockPos CONTROLLER = new BlockPos(41, 4, 12), IN_BUS = new BlockPos(42, 4, 13),
            OUT_BUS = new BlockPos(40, 4, 13), HATCH_A = new BlockPos(40, 4, 14),
            HATCH_B = new BlockPos(42, 4, 14), MAINT = new BlockPos(40, 7, 12),
            MUFFLER_POS = new BlockPos(41, 7, 13), WIRE_A = new BlockPos(40, 4, 15),
            WIRE_B = new BlockPos(42, 4, 15);
    private static final BlockPos[] TURBINES = { new BlockPos(40, 4, 16), new BlockPos(42, 4, 16),
            new BlockPos(39, 4, 15), new BlockPos(43, 4, 15) };
    private static final Direction[] TURBINE_FACES = { Direction.NORTH, Direction.NORTH,
            Direction.EAST, Direction.WEST };
    private static final int COILS = 16, CASINGS = 11, GEMS = 42, NUGGETS = 3, TICKS = 320, EUT = 100,
            TEMP = 1200, COIL_TEMP = 1800, WIRE_VOLTS = 26, WIRE_AMPS = 3, WIRE_LOSS = 6,
            DEADLINE_TICKS = 2_000;

    private CampaignBlast() {}

    static void append(GameTestSequence q, CampaignStock s) {
        CampaignBlastStone.append(q, s);
        Rig rig = new Rig(s);
        // One idle tick after each action: a failure surfaces here instead of as a NPE from uninitialised fields.
        q.thenExecute(rig::build).thenIdle(1).thenWaitUntil(rig::formed).thenExecute(rig::repairMaintenance)
                .thenIdle(1).thenWaitUntil(rig::maintained).thenWaitUntil(rig::precharged).thenExecute(rig::ready)
                .thenIdle(1);
        for (int gem = 0; gem < GEMS; gem++)
            q.thenExecute(rig::startGem).thenWaitUntil(rig::nuggetsReady).thenExecute(rig::bankNuggets).thenIdle(1);
        q.thenExecute(rig::finish);
    }

    private static final class Rig {

        private final CampaignStock s;
        private final GameTestHelper h;
        private String coilId, gemId, nuggetId;
        private CoilWorkableElectricMultiblockMachine ebf;
        private MaintenanceHatchPartMachine maintenance;
        private final EnergyHatchPartMachine[] hatches = new EnergyHatchPartMachine[2];
        private ItemBusPartMachine input, output;
        private final CableBlockEntity[] wires = new CableBlockEntity[2];
        private final SimpleGeneratorMachine[] turbines = new SimpleGeneratorMachine[4];
        private int steamAtStart, steamWithdrawn, gemsBlasted, withdrawals, phaseTicks;
        private long wireVoltsA = -1, wireVoltsB = -1, workTick = -1, finishTick = -1,
                firstStart = -1, firstFinish = -1, lastFinish = -1;
        private String phase = "";
        private GTRecipe recipe;

        Rig(CampaignStock s) {
            this.s = s;
            this.h = s.h;
        }

        void build() {
            String controllerId = itemId(GTMultiMachines.ELECTRIC_BLAST_FURNACE.asStack());
            String casingId = itemId(GTBlocks.CASING_INVAR_HEATPROOF.asStack());
            coilId = itemId(GTBlocks.COIL_CUPRONICKEL.asStack());
            String inBusId = itemId(GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack());
            String outBusId = itemId(GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack());
            String hatchId = itemId(GTMachines.ENERGY_INPUT_HATCH[GTValues.LV].asStack());
            String mufflerId = itemId(GTMachines.MUFFLER_HATCH[GTValues.LV].asStack());
            String maintId = itemId(GTMachines.MAINTENANCE_HATCH.asStack());
            String turbineId = itemId(GTMachines.STEAM_TURBINE[GTValues.LV].asStack());
            String wireId = itemId(ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Nickel));
            gemId = itemId(ChemicalHelper.get(TagPrefix.gem, GTMaterials.Sapphire));
            nuggetId = itemId(ChemicalHelper.get(TagPrefix.nugget, GTMaterials.Aluminium));
            steamAtStart = s.fluidCount(STEAM);
            h.assertTrue(s.count(coilId) == COILS && s.count(gemId) == GEMS, "The parent stage must bank "
                    + COILS + " coils and " + GEMS + " gems, found " + s.count(coilId) + " / " + s.count(gemId));

            ebf = place(CONTROLLER, controllerId, Direction.NORTH, CoilWorkableElectricMultiblockMachine.class);
            ItemStack casingStack = s.make(casingId, CASINGS), coilStack = s.take(coilId, COILS);
            int casings = 0, coils = 0;
            for (int y = 4; y <= 7; y++) for (int x = 40; x <= 42; x++) for (int z = 12; z <= 14; z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (y == 4) {
                    if ((x == 41 && z == 12) || (z == 13 && x != 41) || (z == 14 && x != 41)) continue;
                    placeBlock(p, casingStack, "heatproof casing"); casings++;
                } else if (y == 7) {
                    if (x == 41 && z == 13) place(MUFFLER_POS, mufflerId, Direction.UP, MufflerPartMachine.class);
                    else if (x != 40 || z != 12) { placeBlock(p, casingStack, "heatproof casing"); casings++; }
                } else if (x == 41 && z == 13) {
                    h.assertTrue(h.getBlockState(p).isAir(), "The EBF core at " + p + " must stay open");
                } else { placeBlock(p, coilStack, "earned cupronickel coil"); coils++; }
            }
            h.assertTrue(casings == CASINGS && coils == COILS && casingStack.isEmpty() && coilStack.isEmpty(),
                    "The shell must place " + CASINGS + " casings and " + COILS + " coils");

            input = place(IN_BUS, inBusId, Direction.NORTH, ItemBusPartMachine.class);
            output = place(OUT_BUS, outBusId, Direction.NORTH, ItemBusPartMachine.class);
            hatches[0] = place(HATCH_A, hatchId, Direction.SOUTH, EnergyHatchPartMachine.class);
            hatches[1] = place(HATCH_B, hatchId, Direction.SOUTH, EnergyHatchPartMachine.class);
            maintenance = place(MAINT, maintId, Direction.NORTH, MaintenanceHatchPartMachine.class);
            MufflerPartMachine muffler = machine(MUFFLER_POS, MufflerPartMachine.class);
            ItemStack wireStack = s.make(wireId, 2);
            placeBlock(WIRE_A, wireStack, "bare nickel wire");
            placeBlock(WIRE_B, wireStack, "bare nickel wire");
            h.assertTrue(wireStack.isEmpty(), "Both bare nickel wires must be placed");
            for (int i = 0; i < TURBINES.length; i++)
                turbines[i] = place(TURBINES[i], turbineId, TURBINE_FACES[i], SimpleGeneratorMachine.class);
            wires[0] = cable(WIRE_A);
            wires[1] = cable(WIRE_B);

            h.assertTrue(hatches[0] != hatches[1] && hatches[0].getFrontFacing() == Direction.SOUTH
                    && hatches[1].getFrontFacing() == Direction.SOUTH, "Both LV hatches must be distinct and face SOUTH");
            h.assertTrue(hatches[0].getAmperage() == 2 && hatches[1].getAmperage() == 2, "Both LV hatches must be 2 A");
            h.assertTrue(muffler.getFrontFacing() == Direction.UP && maintenance.getFrontFacing() == Direction.NORTH
                    && h.getBlockState(MUFFLER_POS.above()).isAir(), "Muffler UP, maintenance NORTH, open sky above muffler");

            wires[0].setConnection(Direction.NORTH, true, false);
            wires[0].setConnection(Direction.SOUTH, true, false);
            wires[0].setConnection(Direction.WEST, true, false);
            wires[1].setConnection(Direction.NORTH, true, false);
            wires[1].setConnection(Direction.SOUTH, true, false);
            wires[1].setConnection(Direction.EAST, true, false);
            h.assertTrue(wires[0].isConnected(Direction.NORTH) && wires[0].isConnected(Direction.SOUTH)
                    && wires[0].isConnected(Direction.WEST) && wires[1].isConnected(Direction.NORTH)
                    && wires[1].isConnected(Direction.SOUTH) && wires[1].isConnected(Direction.EAST),
                    "Wire A must connect N/S/W and wire B N/S/E");
            for (CableBlockEntity wire : wires)
                h.assertTrue(wire.getNodeData().getAmperage() == WIRE_AMPS
                        && wire.getNodeData().getLossPerBlock() == WIRE_LOSS, "Nickel wire must be 3 A / 6 V");
            // All four turbines are freshly purchased, so their input tanks start with zero steam.
            int initialRetained = retainedSteam();
            h.assertTrue(initialRetained == 0, "Freshly purchased turbines must start with 0 mB of steam, found "
                    + initialRetained + " mB");
            assertEmptyExports();
            GTCEu.LOGGER.info("CampaignBlast built: native EBF at {}, {} earned coils, 2 LV 2 A hatches SOUTH, "
                    + "muffler UP, maintenance NORTH, ULV buses, nickel wires {}, {}", CONTROLLER, COILS,
                    MUFFLER_POS, WIRE_A, WIRE_B);
        }

        void formed() {
            wait("formation", ebf.isFormed(), "the natural EBF pattern at " + CONTROLLER);
        }

        void repairMaintenance() {
            h.assertTrue(ebf.isFormed(), "The EBF must form before maintenance");
            h.assertTrue(maintenance.getMaintenanceProblems() == IMaintenanceMachine.ALL_PROBLEMS,
                    "A fresh hatch must have all six problems, found " + maintenance.getMaintenanceProblems());
            // Forge's GameTest mock ServerPlayer is creative and the native handler short-circuits
            // creative players; this real FakePlayer is a non-creative ServerPlayer.
            FakePlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "blast-repair"));
            player.setGameMode(GameType.SURVIVAL);
            h.assertFalse(player.isCreative(), "The native repair needs a non-creative ServerPlayer");

            GTToolType[] types = { GTToolType.WRENCH, GTToolType.SCREWDRIVER, GTToolType.SOFT_MALLET,
                    GTToolType.HARD_HAMMER, GTToolType.WIRE_CUTTER, GTToolType.CROWBAR };
            String rubberMallet = toolId(GTToolType.SOFT_MALLET, GTMaterials.Rubber);
            String[] ids = { toolId(GTToolType.WRENCH, GTMaterials.Steel),
                    toolId(GTToolType.SCREWDRIVER, GTMaterials.Steel),
                    s.count(rubberMallet) > 0 ? rubberMallet : toolId(GTToolType.SOFT_MALLET, GTMaterials.Wood),
                    toolId(GTToolType.HARD_HAMMER, GTMaterials.Steel),
                    toolId(GTToolType.WIRE_CUTTER, GTMaterials.Steel),
                    toolId(GTToolType.CROWBAR, GTMaterials.Steel) };
            int[] before = new int[types.length];
            for (int i = 0; i < types.length; i++) {
                ItemStack tool = s.make(ids[i], 1);
                h.assertTrue(tool.getCount() == 1 && ToolHelper.is(tool, types[i]),
                        "The bank must supply a real " + types[i].name + ", found " + tool);
                before[i] = tool.getDamageValue();
                player.getInventory().setItem(i, tool);
            }
            try {
                Method button = MaintenanceHatchPartMachine.class
                        .getDeclaredMethod("fixMaintenanceProblems", Player.class);
                button.setAccessible(true);
                button.invoke(maintenance, player);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not invoke the native fixMaintenanceProblems(Player) "
                        + "button handler: " + failure, failure);
            }
            for (int i = 0; i < types.length; i++) {
                ItemStack worn = player.getInventory().getItem(i);
                int after = worn.isEmpty() ? -1 : worn.getDamageValue();
                h.assertTrue(ToolHelper.is(worn, types[i]) && worn.getDamageValue() > before[i],
                        "The native handler must wear down the " + types[i].name + " natively, damage "
                                + before[i] + " -> " + (worn.isEmpty() ? "empty" : worn.getDamageValue()));
                GTCEu.LOGGER.info("CampaignBlast native wear on {}: damage {} -> {} (delta {})", types[i].name,
                        before[i], after, after - before[i]);
                player.getInventory().setItem(i, ItemStack.EMPTY);
                s.put(worn);
            }
            h.assertTrue(maintenance.getMaintenanceProblems() == IMaintenanceMachine.NO_PROBLEMS
                    && !maintenance.isTaped(), "The native handler must fix all six problems without tape");
            GTCEu.LOGGER.info("CampaignBlast repaired the hatch once through the native "
                    + "fixMaintenanceProblems(Player) button handler: six real tools each took native wear");
        }

        void maintained() {
            wait("maintenance", !maintenance.hasMaintenanceProblems(), "the native maintenance repair");
        }

        void precharged() {
            wait("precharge", hatches[0].energyContainer.getEnergyStored() > 0
                    && hatches[1].energyContainer.getEnergyStored() > 0, "both LV hatches to precharge");
        }

        void ready() {
            h.assertTrue(ebf.isFormed() && !maintenance.hasMaintenanceProblems(), "The EBF must be formed and maintained");
            h.assertTrue(ebf.getMaxVoltage() >= 128 && ebf.getCoilType().getCoilTemperature() == COIL_TEMP
                    && wireVoltsA == WIRE_VOLTS && wireVoltsB == WIRE_VOLTS && 4 * WIRE_VOLTS >= EUT,
                    "The physical rig must be 128 V / " + COIL_TEMP + " K / " + WIRE_VOLTS + " V per wire, found "
                            + ebf.getMaxVoltage() + " V / " + ebf.getCoilType().getCoilTemperature() + " K / "
                            + wireVoltsA + " / " + wireVoltsB + " V");
            h.assertTrue(count(input.getInventory(), gemId) == 0, "The input bus must be empty before the first gem");
            GTCEu.LOGGER.info("CampaignBlast ready: usable={} V, coils={} K, hatches={} A/{} V, wire A={} V, "
                    + "wire B={} V = {} EU/t usable", ebf.getMaxVoltage(), ebf.getCoilType().getCoilTemperature(),
                    hatches[0].getAmperage(), hatches[0].energyContainer.getInputVoltage(), wireVoltsA, wireVoltsB,
                    4 * WIRE_VOLTS);
        }

        void startGem() {
            h.assertTrue(count(input.getInventory(), gemId) == 0, "A sapphire is still in the input bus: "
                    + summarize(input.getInventory()));
            ItemStack gem = s.take(gemId, 1);
            h.assertTrue(gem.getCount() == 1 && gemId.equals(itemId(gem)),
                    "The bank must hand over one real sapphire gem, found " + gem);
            h.assertTrue(input.getInventory().insertItem(0, gem, false).isEmpty(), "The input bus rejected the sapphire");
            workTick = -1;
            finishTick = -1;
            recipe = null;
            h.assertTrue(count(input.getInventory(), gemId) == 1, "Exactly one sapphire must be inserted, bus="
                    + summarize(input.getInventory()));
        }

        void nuggetsReady() {
            tick("gem " + (gemsBlasted + 1));
            if (workTick < 0 && ebf.getRecipeLogic().isWorking()) {
                workTick = h.getLevel().getGameTime();
                recipe = ebf.getRecipeLogic().getLastOriginRecipe() != null
                        ? ebf.getRecipeLogic().getLastOriginRecipe() : ebf.getRecipeLogic().getLastRecipe();
                if (firstStart < 0) firstStart = workTick;
            }
            if (count(output.getInventory(), nuggetId) >= NUGGETS) finishTick = h.getLevel().getGameTime();
            h.assertTrue(finishTick >= 0, "Waiting for " + NUGGETS + " aluminium nuggets from gem "
                    + (gemsBlasted + 1) + "/" + GEMS + ": " + diagnose());
        }

        void bankNuggets() {
            h.assertTrue(workTick >= 0 && recipe != null,
                    "The native blast never started for gem " + (gemsBlasted + 1) + ": " + diagnose());
            h.assertTrue(recipe.getType() == GTRecipeTypes.BLAST_RECIPES
                    && "electric_blast_furnace/aluminium_from_sapphire_gem".equals(recipe.getId().getPath()),
                    "Unexpected blast recipe " + recipe.getId());
            long measured = finishTick - workTick;
            h.assertTrue(recipe.duration == TICKS && recipe.getInputEUt().getTotalEU() == EUT
                    && recipe.data.getInt("ebf_temp") == TEMP, "The native blast must be 320 t / 100 EU/t / "
                    + "1200 K, found " + recipe.duration + " t / " + recipe.getInputEUt().getTotalEU()
                    + " EU/t / " + recipe.data.getInt("ebf_temp") + " K");
            h.assertTrue(Math.abs(measured - TICKS) <= 1, "Measured run " + measured + " ticks, expected " + TICKS);
            h.assertTrue(count(output.getInventory(), nuggetId) == NUGGETS
                    && otherThan(output.getInventory(), nuggetId) == 0, "The output bus must hold exactly 3 "
                    + "nuggets and nothing else: " + summarize(output.getInventory()));
            int slot = slot(output.getInventory(), nuggetId);
            h.assertTrue(slot >= 0, "No aluminium nugget slot in the output bus");
            ItemStack nuggets = output.getInventory().extractItem(slot, NUGGETS, false);
            h.assertTrue(nuggets.getCount() == NUGGETS && nuggetId.equals(itemId(nuggets)),
                    "One output withdrawal must yield 3 nuggets, got " + nuggets);
            s.put(nuggets);
            withdrawals++;
            gemsBlasted++;
            lastFinish = finishTick;
            if (firstFinish < 0) firstFinish = finishTick;
            h.assertTrue(count(input.getInventory(), gemId) == 0 && count(output.getInventory(), nuggetId) == 0,
                    "No sapphire or nugget may stay in the EBF: " + summarize(input.getInventory()) + " / "
                            + summarize(output.getInventory()));
            h.assertTrue(s.count(nuggetId) == gemsBlasted * NUGGETS, "After " + gemsBlasted + " gems the bank "
                    + "must hold " + gemsBlasted * NUGGETS + " nuggets, found " + s.count(nuggetId));
            GTCEu.LOGGER.info("CampaignBlast gem {}/{}: start={}, finish={}, measured={} t, {} t/{} EU/t/{} K; "
                    + "one withdrawal of 3; wireA={} V, wireB={} V; hatches={}/{} EU; turbines={}; "
                    + "leftover in turbine tanks={} mB, bank={} mB", gemsBlasted, GEMS, workTick, finishTick,
                    measured, recipe.duration, recipe.getInputEUt().getTotalEU(),
                    recipe.data.getInt("ebf_temp"), wireVoltsA, wireVoltsB,
                    hatches[0].energyContainer.getEnergyStored(), hatches[1].energyContainer.getEnergyStored(),
                    turbineState(), retainedSteam(), s.fluidCount(STEAM));
        }

        void finish() {
            h.assertTrue(gemsBlasted == GEMS && withdrawals == GEMS, "Only " + gemsBlasted + " gems / "
                    + withdrawals + " withdrawals, expected " + GEMS);
            h.assertTrue(s.count(gemId) == 0, "All 42 sapphires must be consumed, found " + s.count(gemId));
            h.assertTrue(s.count(nuggetId) == GEMS * NUGGETS, "The bank must hold exactly " + GEMS * NUGGETS
                    + " nuggets, found " + s.count(nuggetId));
            h.assertTrue(s.count(coilId) == 0, "No earned coil may be left, found " + s.count(coilId));
            h.assertTrue(count(input.getInventory(), gemId) == 0 && count(output.getInventory(), nuggetId) == 0,
                    "No sapphire or nugget may remain in the EBF");
            h.assertTrue(ebf.isFormed() && !maintenance.hasMaintenanceProblems(), "The EBF must stay formed and maintained");
            // Do not drain the turbines at teardown: any steam still in their real input tanks is a
            // retained fuel inventory, never a bank transfer. Count it exactly, tank by tank.
            assertEmptyExports();
            int retained = retainedSteam();
            int bankSteam = s.fluidCount(STEAM);
            int consumed = steamWithdrawn - retained;
            long hatchEnergy = hatches[0].energyContainer.getEnergyStored()
                    + hatches[1].energyContainer.getEnergyStored();
            h.assertTrue(steamAtStart >= 0 && steamWithdrawn >= 0 && retained >= 0 && bankSteam >= 0
                    && consumed > 0, "The steam ledger must be nonnegative with a positive burned amount: "
                            + "start=" + steamAtStart + ", withdrawn=" + steamWithdrawn + ", retained="
                            + retained + ", burned=" + consumed + ", bank=" + bankSteam);
            h.assertTrue(bankSteam == steamAtStart - steamWithdrawn, "The bank must lose exactly the "
                    + "withdrawn steam: start=" + steamAtStart + ", withdrawn=" + steamWithdrawn + ", bank="
                    + bankSteam);
            h.assertTrue(steamAtStart == bankSteam + steamWithdrawn, "The pre/post budget must close exactly: "
                    + "before=" + steamAtStart + ", after=" + bankSteam + ", withdrawn=" + steamWithdrawn);
            h.assertTrue(steamWithdrawn == consumed + retained, "The withdrawal must split exactly into "
                    + "burned or converted plus retained in the turbine tanks: " + steamWithdrawn + " != "
                    + consumed + " + " + retained);
            GTCEu.LOGGER.info("CampaignBlast final: {} gems -> {} real nuggets in {} single output withdrawals; "
                    + "first start={}, first finish={}, last finish={}; {} K coils, usable {} V, 2 LV 2 A hatches, "
                    + "4 turbines x {} V = {} EU/t; maintenance repaired natively; steam ledger: withdrawn={} mB / "
                    + "retained in turbine tanks={} mB / burned or converted={} mB; budget before={} mB, after={} mB; "
                    + "turbines={}; electrical energy left in hatches={} EU (not credited)", GEMS, s.count(nuggetId),
                    withdrawals, firstStart, firstFinish, lastFinish, ebf.getCoilType().getCoilTemperature(),
                    ebf.getMaxVoltage(), WIRE_VOLTS, 4 * WIRE_VOLTS, steamWithdrawn, retained, consumed,
                    steamAtStart, bankSteam, turbineState(), hatchEnergy);
        }

        private void wait(String name, boolean reached, String what) {
            tick(name);
            h.assertTrue(reached, "Waiting for " + what + ": " + diagnose());
        }

        /** One real wait tick: bounded top-up from the finite ledger, then record wire voltage. */
        private void tick(String name) {
            if (!name.equals(phase)) {
                phase = name;
                phaseTicks = 0;
            }
            if (++phaseTicks > DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignBlast exceeded " + DEADLINE_TICKS + " ticks in " + name
                        + ": " + diagnose());
            }
            wireVoltsA = Math.max(wireVoltsA, wires[0].getCurrentMaxVoltage());
            wireVoltsB = Math.max(wireVoltsB, wires[1].getCurrentMaxVoltage());
            for (SimpleGeneratorMachine turbine : turbines) fill(turbine.importFluids);
        }

        private void fill(NotifiableFluidTank tank) {
            int room = 0;
            for (int i = 0; i < tank.getTanks(); i++)
                room += tank.getTankCapacity(i) - tank.getFluidInTank(i).getAmount();
            int amount = Math.min(room, s.fluidCount(STEAM));
            if (amount <= 0) return;
            FluidStack steam = s.takeFluid(STEAM, amount);
            int inserted = tank.fill(steam, FluidAction.EXECUTE);
            if (inserted < amount) {
                // Real leftover: return the refused part unchanged. Only the inserted part counts
                // as withdrawn, so the final bank ledger closes exactly.
                s.putFluid(new FluidStack(steam.getFluid(), amount - inserted));
            }
            steamWithdrawn += inserted;
        }

        /**
         * Counts retained steam across every real input tank. {@code getTanks()} is the authority:
         * zero-capacity tanks are traversed too, so no tank is skipped or assumed to exist.
         */
        private int retainedSteam() {
            int retained = 0;
            for (int t = 0; t < turbines.length; t++) {
                NotifiableFluidTank input = turbines[t].importFluids;
                for (int i = 0; i < input.getTanks(); i++) {
                    FluidStack stack = input.getFluidInTank(i);
                    if (stack.isEmpty()) continue;
                    h.assertTrue(STEAM.equals(fluidId(stack)), "Turbine " + t + " input tank " + i
                            + " may hold only steam, found " + stack);
                    retained += stack.getAmount();
                }
            }
            return retained;
        }

        /** The steam turbine's native export singleton voids coproducts, so it must stay empty. */
        private void assertEmptyExports() {
            for (int t = 0; t < turbines.length; t++) {
                NotifiableFluidTank export = turbines[t].exportFluids;
                for (int i = 0; i < export.getTanks(); i++) {
                    FluidStack stack = export.getFluidInTank(i);
                    h.assertTrue(stack.isEmpty(), "Turbine " + t + " export tank " + i
                            + " must stay empty because the native singleton voids coproducts, found " + stack);
                }
            }
        }

        private String diagnose() {
            return "phase=" + phase + ", gems=" + gemsBlasted + "/" + GEMS + ", input="
                    + summarize(input.getInventory()) + ", output=" + summarize(output.getInventory())
                    + ", formed=" + ebf.isFormed() + ", problems=" + maintenance.getMaintenanceProblems()
                    + ", hatches=" + hatches[0].energyContainer.getEnergyStored() + "/"
                    + hatches[1].energyContainer.getEnergyStored() + " EU, turbines=" + turbineState()
                    + ", wires=" + wireVoltsA + "/" + wireVoltsB + " V, bank gems=" + s.count(gemId)
                    + ", nuggets=" + s.count(nuggetId);
        }

        private String turbineState() {
            StringBuilder builder = new StringBuilder();
            for (SimpleGeneratorMachine turbine : turbines) {
                FluidStack steam = turbine.importFluids.getFluidInTank(0);
                builder.append('[').append(steam.isEmpty() ? 0 : steam.getAmount()).append('/')
                        .append(turbine.importFluids.getTankCapacity(0)).append(" mB]");
            }
            return builder.toString();
        }

        private <T extends MetaMachine> T place(BlockPos pos, String id, Direction facing, Class<T> type) {
            h.assertTrue(h.getBlockState(pos).isAir(), "The blast rig needs empty space at " + pos);
            ItemStack stack = s.make(id, 1);
            h.assertTrue(stack.getCount() == 1 && id.equals(itemId(stack)), "make(" + id + ") returned " + stack);
            Block block = Block.byItem(stack.getItem());
            h.assertTrue(block != Blocks.AIR, id + " has no placeable block form");
            h.setBlock(pos, CoalTestRig.facing(block, facing));
            MetaMachine machine = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
            h.assertTrue(type.isInstance(machine), "Placing " + id + " at " + pos + " produced " + machine);
            return type.cast(machine);
        }

        private void placeBlock(BlockPos pos, ItemStack blocks, String what) {
            h.assertTrue(!blocks.isEmpty(), "No " + what + " left to place at " + pos);
            h.assertTrue(h.getBlockState(pos).isAir(), "The blast rig needs empty space at " + pos);
            Block block = Block.byItem(blocks.getItem());
            h.assertTrue(block != Blocks.AIR, what + " has no placeable block form");
            h.setBlock(pos, block.defaultBlockState());
            blocks.shrink(1);
        }

        private <T extends MetaMachine> T machine(BlockPos pos, Class<T> type) {
            MetaMachine machine = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
            h.assertTrue(machine != null && type.isInstance(machine), "Expected " + type.getSimpleName()
                    + " at " + pos + ", found " + machine);
            return type.cast(machine);
        }

        private CableBlockEntity cable(BlockPos pos) {
            h.assertTrue(h.getLevel().getBlockEntity(h.absolutePos(pos)) instanceof CableBlockEntity, "No cable at " + pos);
            return (CableBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(pos));
        }

        private String toolId(GTToolType type, Material material) {
            ItemStack stack = ToolHelper.get(type, material);
            h.assertTrue(!stack.isEmpty(), "GTM must register the " + material.getName() + " " + type.name);
            return itemId(stack);
        }

        private static int count(NotifiableItemStackHandler handler, String id) {
            int total = 0;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (matches(stack, id)) total += stack.getCount();
            }
            return total;
        }

        private static int otherThan(NotifiableItemStackHandler handler, String id) {
            int total = 0;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty() && !matches(stack, id)) total += stack.getCount();
            }
            return total;
        }

        private static int slot(NotifiableItemStackHandler handler, String id) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (matches(handler.getStackInSlot(slot), id)) return slot;
            }
            return -1;
        }

        private static String summarize(NotifiableItemStackHandler handler) {
            StringBuilder builder = new StringBuilder();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (!stack.isEmpty()) builder.append(slot).append('=').append(stack).append(' ');
            }
            return builder.isEmpty() ? "empty" : builder.toString().trim();
        }

        private static boolean matches(ItemStack stack, String id) {
            return !stack.isEmpty() && id.equals(itemId(stack));
        }

        private static String itemId(ItemStack stack) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return key == null ? null : key.toString();
        }

        private static String fluidId(FluidStack stack) {
            ResourceLocation key = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
            return key == null ? null : key.toString();
        }
    }
}
