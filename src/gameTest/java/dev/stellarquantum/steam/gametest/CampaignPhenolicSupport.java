package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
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
import dev.stellarquantum.steam.SteamBasicMaterials;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.IHeatConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared real-plumbing helpers of the two phenolic campaign stages.
 *
 * <p>Everything here is a thin probe over real blocks, machines, item handlers and fluid tanks:
 * no machine, temperature, energy, HU or output is ever fabricated. The only convenience methods
 * are {@link #craft(CampaignStock, String, int)} (a real workbench craft through the shared bank),
 * {@link #place} (placing the crafted block item) and {@link #refill} (moving the steam a real
 * turbine actually burned from the finite bank).</p>
 */
final class CampaignPhenolicSupport {

    /** The one finite steam ledger of the campaign. */
    static final String STEAM = "gtceu:steam";
    /** Coal dry-distillation byproduct the tower banks; the reactor source accepts it as fuel. */
    static final String CREOSOTE = "gtceu:creosote";
    static final String LAVA = "minecraft:lava";

    static final String SILVER_INGOT = "gtceu:silver_ingot";
    static final String SILVER_DUST = "gtceu:silver_dust";
    /** GT's steel mortar is the real workbench tool of the generated mortar-grind recipes. */
    static final String STEEL_MORTAR = "gtceu:steel_mortar";
    static final String COBBLESTONE = "minecraft:cobblestone";
    static final String COAL = "minecraft:coal";
    static final String FURNACE = "minecraft:furnace";
    static final String STONE = "minecraft:stone";

    /** One native steam-turbine burn, the same prime CampaignOres uses. */
    static final int STEAM_PRIME_MB = 640;

    private CampaignPhenolicSupport() {}

    // ---------------------------------------------------------------------------------------------
    // Ids resolved from the live registry objects (never a guessed item field)
    // ---------------------------------------------------------------------------------------------

    static String rawCoalTarId() {
        return fluidId(CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1).getFluid());
    }

    static String methanolId() {
        return fluidId(GTMaterials.Methanol.getFluid(1).getFluid());
    }

    static String formaldehydeId() {
        return fluidId(GTMaterials.Formaldehyde.getFluid(1).getFluid());
    }

    static String hydrogenId() {
        return fluidId(GTMaterials.Hydrogen.getFluid(1).getFluid());
    }

    static String phenolicResinId() {
        return fluidId(PhenolicTrial.PHENOLIC_RESIN.getFluid(1).getFluid());
    }

    static String glueId() {
        return fluidId(GTMaterials.Glue.getFluid(1).getFluid());
    }

    static String sealedWoodPlateId() {
        return itemId(ChemicalHelper.get(TagPrefix.plate, SteamBasicMaterials.SEALED_WOOD));
    }

    static String substrateId() {
        return itemId(SteamItems.IMPREGNATED_SUBSTRATE.asStack());
    }

    static String coatedBoardId() {
        return itemId(GTItems.COATED_BOARD.asStack());
    }

    static String phenolicBoardId() {
        return itemId(GTItems.PHENOLIC_BOARD.asStack());
    }

    static String mvCircuitId() {
        return itemId(GTItems.ELECTRONIC_CIRCUIT_MV.asStack());
    }

    static String lvCircuitId() {
        return itemId(GTItems.ELECTRONIC_CIRCUIT_LV.asStack());
    }

    static String copperFoilId() {
        return itemId(ChemicalHelper.get(TagPrefix.foil, GTMaterials.Copper));
    }

    static String redAlloyIngotId() {
        return itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.RedAlloy));
    }

    static String tinIngotId() {
        return itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Tin));
    }

    static String woodDustId() {
        return itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood));
    }

    static String silverIngotId() {
        return itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Silver));
    }

    static String silverDustId() {
        return itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Silver));
    }

    static String steelIngotId() {
        return itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Steel));
    }

    static String stickyResinId() {
        return itemId(GTItems.STICKY_RESIN.asStack());
    }

    static Item silverDustItem() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Silver).getItem();
    }

    static Item substrateItem() {
        return SteamItems.IMPREGNATED_SUBSTRATE.get();
    }

    static Item coatedBoardItem() {
        return GTItems.COATED_BOARD.get();
    }

    static Item phenolicBoardItem() {
        return GTItems.PHENOLIC_BOARD.get();
    }

    static Item mvCircuitItem() {
        return GTItems.ELECTRONIC_CIRCUIT_MV.get();
    }

    static Item woodDustItem() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood).getItem();
    }

    // ---------------------------------------------------------------------------------------------
    // Real machine placement and plumbing
    // ---------------------------------------------------------------------------------------------

    static <T extends MetaMachine> T machine(GameTestHelper h, BlockPos pos, Class<T> type, String label) {
        MetaMachine found = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
        h.assertTrue(type.isInstance(found),
                "Expected the " + label + " at " + pos + ", found " + found);
        return type.cast(found);
    }

    static ItemStack craft(CampaignStock s, String id, int count) {
        ItemStack crafted = s.make(id, count);
        s.h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == count,
                "CampaignStock.make(" + id + ", " + count + ") returned " + crafted);
        return crafted;
    }

    /**
     * Tops the bank up to at least {@code count} of an item through the real workbench, then banks
     * the crafted stack. Used for intermediates an earlier stage may have consumed on demand (for
     * example copper foil, which CampaignHeat's 48 boards exhaust).
     */
    static void ensureStock(CampaignStock s, String id, int count) {
        int held = s.count(id);
        if (held < count) {
            s.put(craft(s, id, count - held));
        }
        s.h.assertTrue(s.count(id) >= count,
                "The bank must hold " + count + " x " + id + " for the phenolic epoch, found "
                        + s.count(id));
    }

    static void place(GameTestHelper h, BlockPos pos, ItemStack crafted, Direction facing) {
        h.assertTrue(crafted != null && !crafted.isEmpty(), "Missing crafted part at " + pos);
        h.assertTrue(h.getBlockState(pos).isAir(),
                "The phenolic rig needs empty space at " + pos + ", found " + h.getBlockState(pos));
        Block block = Block.byItem(crafted.getItem());
        h.assertTrue(block != Blocks.AIR, crafted + " is not a placeable block");
        h.setBlock(pos, CoalTestRig.facing(block, facing));
    }

    /** Replaces an existing block (for example a paid heat hatch upgrade). */
    static void replace(GameTestHelper h, BlockPos pos, ItemStack crafted, Direction facing) {
        h.assertTrue(crafted != null && !crafted.isEmpty(), "Missing crafted part at " + pos);
        Block block = Block.byItem(crafted.getItem());
        h.assertTrue(block != Blocks.AIR, crafted + " is not a placeable block");
        h.setBlock(pos, CoalTestRig.facing(block, facing));
    }

    static SimpleTieredMachine placeProcessor(CampaignStock s, BlockPos pos, String id, Direction facing) {
        ItemStack crafted = craft(s, id, 1);
        place(s.h, pos, crafted, facing);
        MetaMachine found = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(found instanceof SimpleTieredMachine,
                id + " must place a single-block processor, found " + found);
        return (SimpleTieredMachine) found;
    }

    static SimpleGeneratorMachine placeGenerator(CampaignStock s, BlockPos pos, String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s.h, pos, crafted, Direction.NORTH);
        MetaMachine found = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(found instanceof SimpleGeneratorMachine,
                id + " must place a simple generator, found " + found);
        return (SimpleGeneratorMachine) found;
    }

    /** Points the real turbine rotor at the machine it powers and proves the real EU exchange. */
    static void aim(CampaignStock s, SimpleGeneratorMachine turbine, SimpleTieredMachine machine,
                    Direction facing, String label) {
        turbine.setFrontFacing(facing);
        s.h.assertTrue(turbine.getFrontFacing() == facing,
                "The LV steam turbine must face the " + label + " (" + facing + "), found "
                        + turbine.getFrontFacing());
        s.h.assertTrue(turbine.getPos().relative(facing).equals(machine.getPos()),
                "The LV steam turbine at " + turbine.getPos() + " must sit directly on the "
                        + facing + " face of " + machine.getPos());
        s.h.assertTrue(turbine.energyContainer.getOutputVoltage() == 32
                        && machine.energyContainer.getInputVoltage() == 32,
                "The " + label + " rig must run at real LV 32 V, turbine "
                        + turbine.energyContainer.getOutputVoltage() + " V, machine "
                        + machine.energyContainer.getInputVoltage() + " V");
        s.h.assertTrue(turbine.energyContainer.outputsEnergy(facing)
                        && machine.energyContainer.inputsEnergy(facing.getOpposite()),
                "The turbine and " + label + " must exchange GTM energy directly on " + facing);
    }

    /**
     * Fills the real turbine with exactly the steam it can take, withdrawing only that steam from
     * the finite bank. The first call primes one native 640 mB burn; later calls replace only the
     * steam actually burned since the previous tick.
     *
     * @return the amount of steam newly moved from the bank into the turbine
     */
    static int refill(CampaignStock s, SimpleGeneratorMachine turbine, int lastLevel) {
        int capacity = turbine.importFluids.getTankCapacity(0);
        s.h.assertTrue(capacity > 0, "The real LV steam turbine must expose a positive tank");
        int current = turbine.importFluids.getFluidInTank(0).getAmount();
        int request = lastLevel < 0
                ? Math.min(capacity - current, STEAM_PRIME_MB)
                : Math.min(capacity - current, Math.max(0, lastLevel - current));
        if (request <= 0) return 0;
        FluidStack steam = s.takeFluid(STEAM, request);
        s.h.assertTrue(steam != null && steam.getAmount() == request
                        && steam.isFluidEqual(GTMaterials.Steam.getFluid(1)),
                "The bank returned " + steam + " for " + request + " mB of steam");
        int filled = turbine.importFluids.fill(steam, FluidAction.EXECUTE);
        s.h.assertTrue(filled == request,
                "The real LV steam turbine rejected " + request + " mB, accepted " + filled);
        return filled;
    }

    // ---------------------------------------------------------------------------------------------
    // Reactor parts and heat
    // ---------------------------------------------------------------------------------------------

    static <T> List<T> parts(WorkableMultiblockMachine machine, Class<T> type, PartAbility ability) {
        List<T> parts = new ArrayList<>();
        for (var part : machine.getParts()) {
            if (type.isInstance(part) && ability.isApplicable(part.self().getDefinition().getBlock())) {
                parts.add(type.cast(part));
            }
        }
        return parts;
    }

    static int partCount(WorkableMultiblockMachine machine, PartAbility ability) {
        int count = 0;
        for (var part : machine.getParts()) {
            if (ability.isApplicable(part.self().getDefinition().getBlock())) count++;
        }
        return count;
    }

    static List<ItemBusPartMachine> itemInputs(WorkableMultiblockMachine machine) {
        return parts(machine, ItemBusPartMachine.class, PartAbility.IMPORT_ITEMS);
    }

    static List<ItemBusPartMachine> itemOutputs(WorkableMultiblockMachine machine) {
        return parts(machine, ItemBusPartMachine.class, PartAbility.EXPORT_ITEMS);
    }

    static List<FluidHatchPartMachine> fluidInputs(WorkableMultiblockMachine machine) {
        return parts(machine, FluidHatchPartMachine.class, PartAbility.IMPORT_FLUIDS);
    }

    static List<FluidHatchPartMachine> fluidOutputs(WorkableMultiblockMachine machine) {
        return parts(machine, FluidHatchPartMachine.class, PartAbility.EXPORT_FLUIDS);
    }

    static BlockPos reactorHeatHatchPos(BlockPos reactor) {
        return PrimitiveThermalRig.chemCell(reactor, 1, 0, 1);
    }

    static BlockPos reactorSourcePos(BlockPos reactor) {
        return reactorHeatHatchPos(reactor).below(2);
    }

    static HeatSourceMachine reactorSource(GameTestHelper h, BlockPos reactor) {
        return machine(h, reactorSourcePos(reactor), HeatSourceMachine.class, "reactor heat source");
    }

    static HeatHatchMachine reactorHeatHatch(GameTestHelper h, BlockPos reactor) {
        return machine(h, reactorHeatHatchPos(reactor), HeatHatchMachine.class, "reactor heat hatch");
    }

    /** The source's steady HU/t at its own maximum temperature (one generation per ten ticks). */
    static long heatSourceRate(HeatSourceProfile profile) {
        return Math.max(0L, profile.baseHeatOutput() / 2L / 10L);
    }

    static boolean heatSourceFueled(HeatSourceMachine source) {
        if (source.isBurning() || source.getFuelMaxBurnTime() > 0) return true;
        if (source instanceof CoalCombustorMachine coal) {
            return !coal.importItems.getStackInSlot(0).isEmpty();
        }
        if (source instanceof LavaCombustorMachine lava) {
            return !lava.fuelTank.getFluidInTank(0).isEmpty();
        }
        return false;
    }

    static String describeSource(HeatSourceMachine source) {
        HeatSourceProfile profile = source.getProfile();
        String fuel;
        if (source instanceof CoalCombustorMachine coal) {
            fuel = "item=" + coal.importItems.getStackInSlot(0) + " ash="
                    + coal.exportItems.getStackInSlot(0);
        } else if (source instanceof LavaCombustorMachine lava) {
            fuel = "fluid=" + lava.fuelTank.getFluidInTank(0);
        } else {
            fuel = "";
        }
        return profile + " T=" + source.getHeatContainer().getTemperature() + " K burning="
                + source.isBurning() + " burn=" + source.getFuelMaxBurnTime() + " " + fuel;
    }

    static HeatBank heatBank(WorkableMultiblockMachine machine) {
        return ((IHeatConsumer) machine).getHeatBank();
    }

    /** The first free steel-casing cell of the reactor that can host a real fluid port. */
    static BlockPos freeFluidPortCell(GameTestHelper h, BlockPos reactor, List<BlockPos> used) {
        for (int aisle = 2; aisle >= 0; aisle--) {
            for (int row = 0; row < 3; row++) {
                for (int c = 0; c < 3; c++) {
                    BlockPos pos = PrimitiveThermalRig.chemCell(reactor, c, row, aisle);
                    if (used.contains(pos)) continue;
                    if (!h.getBlockState(pos).is(GTBlocks.CASING_STEEL_SOLID.get())) continue;
                    if (MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos)) != null) continue;
                    return pos;
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Real transfer probes
    // ---------------------------------------------------------------------------------------------

    static int fluidAmount(NotifiableFluidTank tank, String id) {
        int total = 0;
        for (int i = 0; i < tank.getTanks(); i++) {
            FluidStack stack = tank.getFluidInTank(i);
            if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) total += stack.getAmount();
        }
        return total;
    }

    static int fluidAmount(List<FluidHatchPartMachine> hatches, String id) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stack = hatch.tank.getFluidInTank(tank);
                if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) total += stack.getAmount();
            }
        }
        return total;
    }

    static int itemAmount(ItemBusPartMachine bus, String id) {
        int total = 0;
        for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
            ItemStack stack = bus.getInventory().getStackInSlot(slot);
            if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) total += stack.getCount();
        }
        return total;
    }

    static int itemAmount(List<ItemBusPartMachine> buses, String id) {
        int total = 0;
        for (ItemBusPartMachine bus : buses) total += itemAmount(bus, id);
        return total;
    }

    static int itemAmount(SimpleTieredMachine machine, String id) {
        int total = 0;
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            ItemStack stack = machine.exportItems.getStackInSlot(slot);
            if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) total += stack.getCount();
        }
        return total;
    }

    /** Drains every matching stack of the item bus into the shared bank and returns its count. */
    static int drainToBank(CampaignStock s, ItemBusPartMachine bus, String id) {
        int total = 0;
        for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
            ItemStack stack = bus.getInventory().getStackInSlot(slot);
            if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
            ItemStack extracted = bus.getInventory().extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                total += extracted.getCount();
                s.put(extracted);
            }
        }
        return total;
    }

    static int drainToBank(CampaignStock s, SimpleTieredMachine machine, String id) {
        int total = 0;
        for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
            ItemStack stack = machine.exportItems.getStackInSlot(slot);
            if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
            ItemStack extracted = machine.exportItems.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                total += extracted.getCount();
                s.put(extracted);
            }
        }
        return total;
    }

    static int drainFluidToBank(CampaignStock s, List<FluidHatchPartMachine> hatches, String id) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                // getFluidInTank hands back the live internal stack, and drainInternal shrinks that
                // same stack in place. The expectation is therefore copied before the drain and
                // never read from the live stack afterwards.
                FluidStack stored = hatch.tank.getFluidInTank(tank).copy();
                if (stored.isEmpty() || !id.equals(fluidId(stored.getFluid()))) continue;
                int expectedMb = stored.getAmount();
                FluidStack drained = hatch.tank.drainInternal(stored, FluidAction.EXECUTE);
                if (drained.getAmount() != expectedMb
                        || drained.getFluid() != stored.getFluid()) {
                    throw new IllegalStateException("The " + id + " hatch " + tank
                            + " must drain the " + expectedMb + " mB sampled before the drain, "
                            + "paid " + drained.getAmount() + " mB");
                }
                total += drained.getAmount();
                s.putFluid(drained);
            }
        }
        return total;
    }

    /** Drains every real reactor port into the bank so a later stage cannot inherit residue. */
    static void clearPorts(CampaignStock s, List<ItemBusPartMachine> items,
                           List<FluidHatchPartMachine> fluids) {
        for (ItemBusPartMachine bus : items) {
            for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
                ItemStack stack = bus.getInventory().getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                ItemStack extracted = bus.getInventory().extractItem(slot, stack.getCount(), false);
                if (!extracted.isEmpty()) s.put(extracted);
            }
        }
        for (FluidHatchPartMachine hatch : fluids) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                // Same live-stack rule as drainFluidToBank: copy the expectation first, drain
                // exactly that fluid and amount, and bank only what the drain actually paid out.
                FluidStack stored = hatch.tank.getFluidInTank(tank).copy();
                if (stored.isEmpty()) continue;
                int expectedMb = stored.getAmount();
                FluidStack drained = hatch.tank.drainInternal(stored, FluidAction.EXECUTE);
                if (drained.getAmount() != expectedMb
                        || drained.getFluid() != stored.getFluid()) {
                    throw new IllegalStateException("The port hatch " + tank + " must drain the "
                            + expectedMb + " mB of " + fluidId(stored.getFluid())
                            + " sampled before the drain, paid " + drained.getAmount() + " mB");
                }
                s.putFluid(drained);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe law probes
    // ---------------------------------------------------------------------------------------------

    /**
     * Captures the recipe a machine is actually applying while its logic still reports working.
     * GTM clears {@code getLastRecipe()} the moment the logic goes idle, so a finish audit that
     * read it at the idle instant rejected physically earned outputs. Each stage polls this from
     * its per-phase tick callbacks, clears its local snapshot before loading the next phase, and an
     * observation of a different recipe id while the snapshot is held is a stale sample and fails.
     */
    static GTRecipe captureApplied(GTRecipe held, RecipeLogic logic) {
        if (!logic.isWorking()) return held;
        GTRecipe running = logic.getLastRecipe();
        if (running == null) return held;
        if (held == null) return running;
        if (!held.getId().equals(running.getId())) {
            throw new IllegalStateException("Stale recipe snapshot " + held.getId()
                    + " held while the machine is working on " + running.getId()
                    + " (namespace " + held.getId().getNamespace() + ", path "
                    + held.getId().getPath() + ")");
        }
        return held;
    }

    /**
     * Audits the {@link GTRecipe} captured while the real reactor worked. The full applied id
     * (namespace and path), its ticks, its native HU/t, its required temperature and its absence of
     * EU are all read from the captured object, never from the idle logic's cleared last recipe.
     */
    static void assertAppliedHeat(GameTestHelper h, GTRecipe applied, String path,
                                  int duration, long heatPerTick, int kelvin) {
        h.assertTrue(applied != null,
                "The real reactor must run " + path + ", no working recipe was captured");
        ResourceLocation expected = CoalTestRig.recipe(h, path).getId();
        h.assertTrue(expected.equals(applied.getId()),
                "The real reactor must apply " + expected + " (namespace " + expected.getNamespace()
                        + ", path " + expected.getPath() + "), captured " + applied.getId()
                        + " (namespace " + applied.getId().getNamespace() + ", path "
                        + applied.getId().getPath() + ")");
        h.assertTrue(applied.duration == duration,
                applied.getId() + " must take " + duration + " ticks, applied " + applied.duration);
        h.assertTrue(CoalTestRig.heatInputOf(applied) == heatPerTick,
                applied.getId() + " must declare " + heatPerTick + " HU/t, applied "
                        + CoalTestRig.heatInputOf(applied));
        var condition = CoalTestRig.temperatureCondition(applied);
        h.assertTrue(condition != null && condition.getMinKelvin() == kelvin,
                applied.getId() + " must require " + kelvin + " K, applied " + condition);
        h.assertTrue(applied.getInputEUt().isEmpty() && applied.getOutputEUt().isEmpty(),
                applied.getId() + " must be a native HU recipe without EU, applied in="
                        + applied.getInputEUt() + " out=" + applied.getOutputEUt());
    }

    static void assertAppliedAssembler(GameTestHelper h, GTRecipe applied, String path,
                                       int duration, long eut) {
        h.assertTrue(applied != null,
                "The real assembler must run " + path + ", no working recipe was captured");
        ResourceLocation expected = CoalTestRig.recipe(h, path).getId();
        h.assertTrue(expected.equals(applied.getId()),
                "The real assembler must apply " + expected + " (namespace "
                        + expected.getNamespace() + ", path " + expected.getPath() + "), captured "
                        + applied.getId() + " (namespace " + applied.getId().getNamespace()
                        + ", path " + applied.getId().getPath() + ")");
        h.assertTrue(applied.duration == duration,
                applied.getId() + " must take " + duration + " ticks, applied " + applied.duration);
        h.assertTrue(applied.getInputEUt().getTotalEU() == eut,
                applied.getId() + " must draw " + eut + " EU/t, applied "
                        + applied.getInputEUt().getTotalEU());
    }

    /** True when the recipe carries a non-consumed catalyst accepted by {@code item}. */
    static boolean hasRetainedCatalyst(GTRecipe recipe, Item item) {
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            if (content.chance != 0) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient.test(new ItemStack(item))) return true;
        }
        return false;
    }

    static String describe(WorkableMultiblockMachine machine) {
        HeatBank bank = heatBank(machine);
        return "formed=" + machine.isFormed() + " err=" + machine.getMultiblockState().error
                + " HU=" + bank.getHeatStored() + " T=" + bank.getTemperature()
                + " logic=" + machine.getRecipeLogic().getStatus() + " "
                + machine.getRecipeLogic().getProgress() + "/"
                + machine.getRecipeLogic().getDuration();
    }

    // ---------------------------------------------------------------------------------------------
    // Id helpers
    // ---------------------------------------------------------------------------------------------

    static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) throw new IllegalStateException("Empty item has no id");
        return itemId(stack.getItem());
    }

    static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) throw new IllegalStateException("Unregistered item " + item);
        return key.toString();
    }

    static String fluidId(Fluid fluid) {
        ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fluid);
        if (key == null) throw new IllegalStateException("Unregistered fluid " + fluid);
        return key.toString();
    }

    static String machineId(com.gregtechceu.gtceu.api.machine.MachineDefinition definition) {
        return itemId(definition.asStack());
    }

    // ---------------------------------------------------------------------------------------------
    // Sequence helper: every wait is bounded, and a transient wait never hides a permanent fault
    // ---------------------------------------------------------------------------------------------

    static final class Steps {

        private static final int WAIT_DEADLINE_TICKS = 20_000;

        private final GameTestHelper h;
        private final GameTestSequence q;

        Steps(GameTestSequence q, GameTestHelper h) {
            this.q = q;
            this.h = h;
        }

        void exec(Runnable step) {
            // Vanilla records a failed action but keeps running that tick's queue; an idle tick
            // keeps the first failure and its diagnostics. This mirrors CampaignHeat.
            q.thenExecute(step).thenIdle(1);
        }

        void waitFor(String label, Runnable check) {
            long[] start = new long[1];
            String[] timeout = new String[1];
            q.thenExecute(() -> start[0] = h.getTick());
            q.thenWaitUntil(() -> {
                try {
                    check.run();
                } catch (GameTestAssertException pending) {
                    if (h.getTick() - start[0] < WAIT_DEADLINE_TICKS) throw pending;
                    timeout[0] = pending.getMessage();
                }
            });
            exec(() -> h.assertTrue(timeout[0] == null, label + ": " + timeout[0]));
        }
    }
}
