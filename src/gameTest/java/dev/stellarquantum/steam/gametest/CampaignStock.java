package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.item.IGTTool;
import com.gregtechceu.gtceu.api.recipe.StrictShapedRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;

import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeHugeFluid;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeLargeFluid;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeNormalFluid;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeSmallFluid;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.pipeTinyFluid;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rawOre;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rod;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rodLong;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.screw;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtDouble;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * Carries finite steam-era supplies and the physical products of successive campaign stages.
 * The workbench resolver matches loaded crafting recipes, assembles the result in its matched grid,
 * and returns actual container and damaged-tool remainders. Failed attempts roll back the inventory.
 */
final class CampaignStock extends CampaignFluids {

    // ---------------------------------------------------------------------------------------------
    // Finite starting stock
    // ---------------------------------------------------------------------------------------------

    /** Finite deliberate steam budget for the entire campaign (all stages draw from this). */
    private static final int STEAM_MB = 40_000_000;
    /**
     * Water and lava available at the start of the campaign. The base budget is measured against
     * the two primary ordinary lead lava sources of the LV heat stage receive
     * LAVA_MB, and the real bronze vacuum-chamber glue batches of CampaignPressure spend exactly
     * WATER_MB (one 1000 mB water charge per glue batch against the same number of tube batches).
     */
    private static final int WATER_MB = 64_000;
    private static final int LAVA_MB = 16_000;
    /** Three supplementary ordinary lead sources are each physically filled from this budget. */
    private static final int EXTRA_PAIR_LAVA_MB = 3 * 8000;
    /**
     * The phenolic route adds its own natural budget: four more ordinary lead lava charges for the
     * real dry-distillation tower and its two extra thermal stages, and water for the sapling
     * biomass/wood-vinegar/methanol route. It never borrows from the legacy budgets.
     */
    private static final int PHENOLIC_EXTRA_WATER_MB = 32_000;
    private static final int PHENOLIC_EXTRA_LAVA_MB = 32_000;

    private static final int STICKY_RESIN = 2_048;
    private static final int COAL = 2_048;
    private static final int SULFUR_DUST = 1024;
    /*
     * Phenolic-only sulfur shortfall of the extra CampaignSteam workshop batches. The baseline
     * 240 real batches already draw 960 of the 1024 raw sulfur and leave exactly 64, so only the
     * extra batches' demand above that leftover is credited. Raw sticky resin and the finite steam
     * budget already absorb the extra batches; no resin or steam is added here.
     */
    private static final int PHENOLIC_EXTRA_SULFUR_DUST = Math.max(0,
            CampaignSteam.PHENOLIC_EXTRA_BATCHES * CampaignSteam.SULFUR
                    - (SULFUR_DUST - CampaignSteam.BATCHES * CampaignSteam.SULFUR));
    private static final int SPHALERITE_DUST = 1_024;
    private static final int REALGAR_DUST = 16;
    private static final int GLASS_DUST = 320;
    private static final int WHEAT_SEEDS = 2_048;
    private static final int PUMPKIN_SEEDS = 2_048;
    /**
     * Labelled bounded natural fixtures of the phenolic wood route only. The sapling biomass
     * brewing entry is tag-bound (any sapling): one sapling plus 100 mB water yields 100 mB
     * biomass, so seven 2000 mB dry-distillation batches need 140 saplings. Five mined calcite
     * dust roast into two quicklime in the real coke oven for the calcimine wash.
     */
    private static final int FARM_SAPLINGS = 256;
    private static final int CALCITE_DUST = 32;
    /** Raw, unprocessed sapphire ore for the EBF; gems are ground/processed by the campaign. */
    private static final int RAW_SAPPHIRE_STOCK = 128;

    /** Per-form workshop stock sizes; every requested material form must be registered. */
    private static final int INGOT_STOCK = 256;
    private static final int PLATE_STOCK = 256;
    private static final int ROD_STOCK = 256;
    private static final int LONG_ROD_STOCK = 128;
    private static final int BOLT_STOCK = 256;
    private static final int SCREW_STOCK = 256;
    private static final int RING_STOCK = 128;
    private static final int FOIL_STOCK = 128;
    /**
     * The 48 basic circuit boards spend 192 copper foil (four each) and hand-craft the shortfall
     * from copper plates, which leaves the base workshop foil stock empty. The phenolic
     * impregnated-substrate batch takes eight more foil from the bank afterwards, so this mode
     * credit makes the 48-board run end with a real foil balance. It is an ordinary metal form,
     * never a finished board.
     */
    private static final int PHENOLIC_EXTRA_COPPER_FOIL = 96;
    /**
     * Phenolic-only raw steel ingot budget of the extra EBF/ore-rig/first-MV machines. The measured
     * exact downstream shortfall is 152 ingots; three whole stacks (192) cover it and leave 40 after
     * the last first-MV steel plate, while the 128 additional plates from the 64 paid rubber batches
     * leave 38. Raw ingot stock only, never a plate.
     */
    private static final int PHENOLIC_EXTRA_STEEL_INGOTS = 192;
    private static final int SINGLE_WIRE_STOCK = 256;
    private static final int DOUBLE_WIRE_STOCK = 128;
    private static final int FINE_WIRE_STOCK = 256;

    /** GT's standard hand-tool ids are {@code <material>_<toolType>}; any absent one fails loud. */
    private static final String[] HAND_TOOLS = {
            "hammer", "crowbar", "wrench", "screwdriver", "file", "saw", "wire_cutter", "knife"
    };
    private static final int HAND_TOOL_COPIES = 4;

    // ---------------------------------------------------------------------------------------------
    // Bounded workbench planner
    // ---------------------------------------------------------------------------------------------

    private static final int MAX_RECIPE_DEPTH = 32;
    private static final int MAX_RECIPE_STEPS = 8_192;
    private static final int MAX_CRAFT_OPERATIONS = 1_024;
    /** At most this many loaded recipes are ever tried for one target item. */
    private static final int MAX_RECIPES_PER_ITEM = 6;
    /** At most this many representative item stacks are ever tried for one ingredient. */
    private static final int MAX_INGREDIENT_CANDIDATES = 16;

    final GameTestHelper h;

    private final List<ItemStack> bank = new ArrayList<>();
    /** Lazily built, bounded index of the loaded workbench recipes keyed by their output item. */
    private Map<Item, List<RecipeEntry>> recipeIndex;
    private final Map<Item, List<CraftingRecipe>> recipeCache = new HashMap<>();

    private int recipeSteps;
    private boolean provisioned;
    private ItemStack coagulatorPlates = ItemStack.EMPTY;

    /** The four treated plates are reserved for the vat while other workbenches spend generic wood. */
    void issueCoagulatorPlates() {
        h.assertTrue(coagulatorPlates.getCount() == 4, "The vat must receive its four reserved plates once");
        put(coagulatorPlates);
        coagulatorPlates = ItemStack.EMPTY;
    }

    CampaignStock(GameTestHelper h) {
        this.h = h;
    }

    // ---------------------------------------------------------------------------------------------
    // Public bank API
    // ---------------------------------------------------------------------------------------------

    /**
     * Withdraws exactly {@code count} matching items as one evidence stack. Fails, without
     * consuming anything, when the bank cannot form that exact stack.
     */
    ItemStack take(String id, int count) {
        if (count <= 0) h.fail("CampaignStock.take needs a positive count, got " + count);
        Item item = requireItem(id);
        if (count > item.getMaxStackSize()) {
            h.fail("CampaignStock.take(" + id + ", " + count + ") exceeds the item stack size "
                    + item.getMaxStackSize());
        }
        List<ItemStack> before = snapshot();
        ItemStack result = takeUpTo(item, count);
        if (result.getCount() != count) {
            restore(before);
            h.fail("Campaign bank holds only " + countItem(item) + " x " + itemName(item)
                    + "; cannot take " + count);
        }
        return result;
    }

    /** Counts every banked stack of the item, regardless of its NBT damage. */
    int count(String id) {
        return countItem(requireItem(id));
    }

    /** Deposits a real machine/processing result, merging into existing stacks when possible. */
    void put(ItemStack actual) {
        if (actual == null || actual.isEmpty()) return;
        ItemStack remaining = actual.copy();
        while (!remaining.isEmpty()) {
            int chunk = Math.min(remaining.getCount(), remaining.getMaxStackSize());
            ItemStack piece = remaining.copyWithCount(chunk);
            merge(piece);
            remaining.shrink(chunk);
        }
    }

    /**
     * Makes exactly {@code count} of the item through loaded workbench recipes, recursively and
     * transactionally. Banked copies are used before crafting; any excess recipe output goes back
     * into the bank.
     */
    ItemStack make(String id, int count) {
        if (count <= 0) h.fail("CampaignStock.make needs a positive count, got " + count);
        Item target = requireItem(id);
        if (count > target.getMaxStackSize()) {
            h.fail("CampaignStock.make(" + id + ", " + count + ") exceeds the item stack size "
                    + target.getMaxStackSize());
        }

        List<ItemStack> before = snapshot();
        int previousSteps = recipeSteps;
        recipeSteps = 0;
        try {
            ItemStack result = takeUpTo(target, count);
            if (result.getCount() < count) {
                ItemStack crafted = craftItem(target, count - result.getCount(), new HashSet<>());
                if (result.isEmpty()) result = crafted;
                else result.grow(crafted.getCount());
            }
            if (result.getCount() != count) {
                throw new CraftFailure("made " + result.getCount() + " instead of " + count);
            }
            return result;
        } catch (CraftFailure failure) {
            restore(before);
            h.fail("Campaign bank cannot make " + count + " x " + itemName(target) + ": "
                    + failure.getMessage());
            return ItemStack.EMPTY;
        } finally {
            recipeSteps = previousSteps;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Finite steam-era provisioning
    // ---------------------------------------------------------------------------------------------

    /**
     * Replaces the item bank with the finite initial steam-era whitelist and credits the finite
     * fluid budget. Called once at tick zero, before any stage; a second call is a programming
     * error because the fluid ledger cannot be un-credited.
     */
    void provisionSteamSupplies() {
        if (provisioned) {
            throw new IllegalStateException("CampaignStock.provisionSteamSupplies must run once");
        }
        provisioned = true;
        bank.clear();

        // Raw metals. Only the forms that GTM actually generates for the material are requested;
        // supply(prefix, material, ...) throws when a requested form is not registered.
        metal(GTMaterials.Iron, ingot, plate, rod, rodLong, bolt, screw, wireGtSingle);
        metal(GTMaterials.WroughtIron, ingot, plate, rod, rodLong, bolt, screw, ring, foil);
        metal(GTMaterials.Steel, ingot, plate, rod, rodLong, bolt, screw, foil, wireFine,
                wireGtSingle);
        pipes(GTMaterials.Steel);
        metal(GTMaterials.Copper, ingot, plate, rod, ring, foil, wireFine, wireGtSingle);
        // 48 boards spend 192 copper foil (hand-crafting the shortfall from plates); the
        // phenolic substrate batch then takes eight more from the bank after the boards.
        supply(foil, GTMaterials.Copper, PHENOLIC_EXTRA_COPPER_FOIL);
        // 92 paid steel ingots already exist; 152 more cover the full downstream bill.
        supply(ingot, GTMaterials.Steel, PHENOLIC_EXTRA_STEEL_INGOTS);
        pipes(GTMaterials.Copper);
        metal(GTMaterials.Bronze, ingot, plate, rod, rodLong, bolt, screw, foil);
        pipes(GTMaterials.Bronze);
        // Cupronickel is a steam-era copper+nickel alloy. Bare single wires are stocked in full
        // and the double wire the EBF heating coil needs can be handcrafted from two of them, so
        // whichever bare form this GTM build generates is credited.
        metal(GTMaterials.Cupronickel, ingot, plate, rod);
        supplyIfGenerated(wireGtSingle, GTMaterials.Cupronickel, SINGLE_WIRE_STOCK);
        supplyIfGenerated(wireGtDouble, GTMaterials.Cupronickel, DOUBLE_WIRE_STOCK);
        metal(GTMaterials.Tin, ingot, plate, rod, rodLong, bolt, screw, foil, wireFine,
                wireGtSingle);
        metal(GTMaterials.RedAlloy, ingot, plate, rod, bolt, screw, foil, wireFine, wireGtSingle);
        metal(GTMaterials.Lead, ingot, plate, rod, rodLong, bolt, screw, foil, wireFine,
                wireGtSingle);
        pipes(GTMaterials.Lead);
        metal(GTMaterials.Gold, ingot, plate, rod, rodLong, bolt, screw, ring, foil, wireFine,
                wireGtSingle);
        pipes(GTMaterials.Gold);
        // Silver single wire is the plausible steam-era conductor used by the good-board recipe.
        metal(GTMaterials.Silver, ingot, plate, rod, rodLong, bolt, screw, ring, foil, wireFine,
                wireGtSingle);
        // Invar and nickel are natural steel-era workshop materials (the iron/nickel family).
        // Invar's core ingot/plate/rod forms are required; its fastener and foil forms are
        // credited only where this GTM build generates them.
        metal(GTMaterials.Invar, ingot, plate, rod);
        supplyIfGenerated(rodLong, GTMaterials.Invar, LONG_ROD_STOCK);
        supplyIfGenerated(bolt, GTMaterials.Invar, BOLT_STOCK);
        supplyIfGenerated(screw, GTMaterials.Invar, SCREW_STOCK);
        supplyIfGenerated(ring, GTMaterials.Invar, RING_STOCK);
        supplyIfGenerated(foil, GTMaterials.Invar, FOIL_STOCK);
        metal(GTMaterials.Nickel, ingot, plate, wireGtSingle);
        // Solid steam-era tin alloy (tin + iron). Never a pre-molten fluid allocation.
        metal(GTMaterials.TinAlloy, ingot, plate, rod, rodLong, bolt, screw);
        pipes(GTMaterials.TinAlloy);
        // Magnetised iron for ULV electric motors (forge:rods/magnetic_iron).
        metal(GTMaterials.IronMagnetic, ingot, rod);

        // Raw, unprocessed sapphire ore for the EBF. The blue sapphire gem itself is never seeded:
        // the campaign must grind and process this raw ore into the gems it later needs.
        supply(rawOre, GTMaterials.Sapphire, RAW_SAPPHIRE_STOCK);

        // Naturally ground minerals and organic raw stock. Gallium and arsenic dust are absent:
        // CampaignOres must earn them from sphalerite electrolysis and realgar decomposition.
        supply(GTItems.STICKY_RESIN.asStack(STICKY_RESIN));
        supply(dust, GTMaterials.Sulfur,
                SULFUR_DUST + PHENOLIC_EXTRA_SULFUR_DUST);
        // Raw powdered salts and workshop wood for the two coagulation recipes and its controller.
        supply(dust, GTMaterials.Trona, CampaignSteam.batches() * CampaignSteam.RESIN);
        supply(dust, GTMaterials.Salt, CampaignSteam.batches() * CampaignSteam.SALT);
        coagulatorPlates = ChemicalHelper.get(plate, GTMaterials.TreatedWood, 4);
        supply(pipeLargeFluid, GTMaterials.TreatedWood, 1);
        supply(TagPrefix.rotor, GTMaterials.Steel, 1);
        supply("minecraft:diamond_ore", 2);
        supply(dust, GTMaterials.Sphalerite, SPHALERITE_DUST);
        supply(dust, GTMaterials.Realgar, REALGAR_DUST);
        supply(dust, GTMaterials.Coal, 128);
        supply(dust, GTMaterials.Charcoal, 128);
        supply(dust, GTMaterials.Carbon, 128);
        supply(dust, GTMaterials.Wood, 256);
        supply(dust, GTMaterials.Glass, GLASS_DUST);
        supply(dust, GTMaterials.Quartzite, 128);
        supply(plate, GTMaterials.Wood, 128);
        supply(rod, GTMaterials.Wood, 64);

        // Vanilla workshop materials: wood, bricks, glass, chests, stone, fuel and paper. The
        // farm seeds are the finite source for the steam-extracted seed oil.
        supply("minecraft:oak_log", 128);
        supply("minecraft:oak_planks", 128);
        supply("minecraft:bricks", 128);
        supply("minecraft:glass", 128);
        supply("minecraft:chest", 128);
        supply("minecraft:crafting_table", 64);
        supply("minecraft:furnace", 64);
        supply("minecraft:anvil", 16);
        supply("minecraft:cobblestone", 128);
        supply("minecraft:bucket", 64);
        supply("minecraft:white_wool", 128);
        supply("minecraft:paper", 128);
        supply("minecraft:coal", COAL);
        supply("minecraft:charcoal", 512);
        supply("minecraft:redstone", 256);
        supply("minecraft:wheat_seeds", WHEAT_SEEDS);
        supply("minecraft:pumpkin_seeds", PUMPKIN_SEEDS);

        // The wood route consumes farmed saplings and mined calcite.
        supply("minecraft:oak_sapling", FARM_SAPLINGS);
        supply(dust, GTMaterials.Calcite, CALCITE_DUST);

        // Real GT workshop tools in iron, wrought iron and steel. GT damages a tool per crafting
        // action and returns the damaged stack as a remainder, so `make` banks honest wear.
        // The crowbars cover the GTQT-Core ULV trial port.
        tools("iron");
        tools("wrought_iron");
        tools("steel");

        // Reusable casting molds are workshop tooling, not produced goods.
        supply(GTItems.SHAPE_MOLD_PLATE.asStack(8));
        supply(GTItems.SHAPE_MOLD_INGOT.asStack(4));
        supply(GTItems.SHAPE_MOLD_NUGGET.asStack(4));
        supply(GTItems.SHAPE_MOLD_BALL.asStack(4));
        supply(GTItems.SHAPE_MOLD_CYLINDER.asStack(4));
        supply(GTItems.SHAPE_MOLD_GEAR.asStack(4));
        supply(GTItems.SHAPE_MOLD_GEAR_SMALL.asStack(4));
        supply(GTItems.SHAPE_MOLD_ROTOR.asStack(4));
        supply(GTItems.SHAPE_MOLD_BLOCK.asStack(4));
        supply(GTItems.SHAPE_MOLD_ANVIL.asStack(4));
        supply(GTItems.SHAPE_MOLD_BOTTLE.asStack(4));

        // Finite fluids. Seed oil, glue, glass and molten tin alloy are deliberately not credited:
        // those are produced or extracted by the campaign from the ingredients above. The phenolic
        // route consumes extra natural water and lava.
        int waterMb = WATER_MB + CampaignSteam.batches() * CampaignSteam.WATER + PHENOLIC_EXTRA_WATER_MB;
        int lavaMb = LAVA_MB + PHENOLIC_EXTRA_LAVA_MB + EXTRA_PAIR_LAVA_MB;
        putFluid(GTMaterials.Steam.getFluid(STEAM_MB));
        putFluid(new FluidStack(Fluids.WATER, waterMb));
        putFluid(new FluidStack(Fluids.LAVA, lavaMb));

        verifyProvisioning(waterMb, lavaMb);
        GTCEu.LOGGER.info("Campaign stock provisioned: {} stacks / {} items, steam={} mB, "
                        + "water={} mB, lava={} mB", bank.size(), totalItems(),
                fluidCount("gtceu:steam"), fluidCount("minecraft:water"),
                fluidCount("minecraft:lava"));
    }

    /**
     * Self-audit of the deliberate starting contract: required finite floors are present and the
     * stages' earned products are absent. Every id here is a registered item or fluid, so an
     * unknown id fails loud rather than silently passing.
     */
    private void verifyProvisioning(int waterMb, int lavaMb) {
        requireItems("gtceu:sticky_resin", STICKY_RESIN, "sticky resin");
        requireItems("gtceu:sulfur_dust",
                SULFUR_DUST + PHENOLIC_EXTRA_SULFUR_DUST, "sulfur dust");
        requireItems("gtceu:sphalerite_dust", SPHALERITE_DUST, "natural sphalerite dust");
        requireItems("gtceu:realgar_dust", REALGAR_DUST, "natural realgar dust");
        requireItems("gtceu:glass_dust", GLASS_DUST, "glass dust");
        requireItems("gtceu:silver_single_wire", 1, "silver single wire");
        requireItems("gtceu:raw_sapphire", RAW_SAPPHIRE_STOCK, "raw unprocessed sapphire ore");
        requireItems("gtceu:bronze_foil", 128, "bronze foil for the steam EBF");
        requireItems("gtceu:copper_foil",
                FOIL_STOCK + PHENOLIC_EXTRA_COPPER_FOIL, "copper foil");
        requireItems("gtceu:tin_alloy_ingot", 24, "solid tin alloy ingots");
        requireItems("gtceu:nickel_single_wire", 64, "nickel single wire");
        requireItems("gtceu:invar_ingot", 64, "invar workshop stock");
        requireItems("gtceu:steel_ingot",
                INGOT_STOCK + PHENOLIC_EXTRA_STEEL_INGOTS, "steel ingots");
        int cupronickelSingles = stockOf(wireGtSingle, GTMaterials.Cupronickel);
        int cupronickelDoubles = stockOf(wireGtDouble, GTMaterials.Cupronickel);
        h.assertTrue(cupronickelSingles >= 128 || cupronickelDoubles >= 128,
                "The steam EBF coil wire must be at least 128 cupronickel double wires or 128 "
                        + "bare single cupronickel wires, found " + cupronickelDoubles
                        + " doubles / " + cupronickelSingles + " singles");
        requireItems("minecraft:wheat_seeds", WHEAT_SEEDS, "farm wheat seeds");
        requireItems("minecraft:pumpkin_seeds", PUMPKIN_SEEDS, "farm pumpkin seeds");
        requireItems("minecraft:oak_sapling", FARM_SAPLINGS, "bounded farm saplings");
        requireItems("gtceu:calcite_dust", CALCITE_DUST, "naturally mined calcite");
        h.assertTrue(fluidCount("gtceu:steam") == STEAM_MB,
                "The finite steam credit must be exactly " + STEAM_MB + " mB, found "
                        + fluidCount("gtceu:steam"));
        // The actual initialization decides the floor: the legacy profile keeps 64000/16000, the
        // phenolic profile adds exactly its own natural water/lava budget on top.
        h.assertTrue(fluidCount("minecraft:water") == waterMb
                        && fluidCount("minecraft:lava") == lavaMb,
                "The finite raw-earth water/lava credit changed: water="
                        + fluidCount("minecraft:water") + " (expected " + waterMb + ") lava="
                        + fluidCount("minecraft:lava") + " (expected " + lavaMb + ")");

        for (Material material : List.of(GTMaterials.Lead, GTMaterials.Copper, GTMaterials.Bronze,
                GTMaterials.Steel, GTMaterials.Invar, GTMaterials.Chromium, GTMaterials.Titanium)) {
            String densePlate = itemName(ChemicalHelper.get(TagPrefix.plateDense, material).getItem());
            requireAbsent(densePlate, "the steam workshop starts without MV-bent dense plates");
        }
        requireAbsent("stellar_quantum_steam:lava_combustor_lead", "ordinary lead sources must be crafted");
        requireAbsent("stellar_quantum_steam:copper_heat_conductor_single", "copper heat pipes must be crafted");
        requireAbsent("gtceu:glass_tube", "CampaignGlass physically produces the glass tubes");
        requireAbsent("gtceu:silver_dust", "the phenolic catalyst dust is earned by maceration");
        requireAbsent("gtceu:gallium_dust", "CampaignOres earns gallium from sphalerite");
        requireAbsent("gtceu:arsenic_dust", "CampaignOres earns arsenic from realgar");
        requireAbsent("gtceu:sapphire", "the blue sapphire gem is ground from raw sapphire ore");
        requireEmptyFluid("gtceu:seed_oil", "CampaignIndustry extracts it from farm seeds");
        requireEmptyFluid("gtceu:glue", "CampaignSteam produces it from raw rubber");
        requireEmptyFluid("gtceu:tin_alloy", "tin alloy is stocked solid, never pre-molten");
    }

    private void requireItems(String id, int minimum, String what) {
        int held = count(id);
        h.assertTrue(held >= minimum, "The finite " + what + " allocation must be at least "
                + minimum + " x " + id + ", found " + held);
    }

    private void requireAbsent(String id, String why) {
        h.assertTrue(count(id) == 0, "The campaign stock must not preload " + id + ": " + why);
    }

    private void requireEmptyFluid(String id, String why) {
        h.assertTrue(fluidCount(id) == 0, "The campaign stock must not preload " + id + ": " + why);
    }

    /** Supplies the registered forms of one metal with the fixed per-form workshop sizes. */
    private void metal(Material material, TagPrefix... forms) {
        for (TagPrefix form : forms) {
            supply(form, material, countFor(form));
        }
    }

    private static int countFor(TagPrefix form) {
        if (form == ingot) return INGOT_STOCK;
        if (form == plate) return PLATE_STOCK;
        if (form == rod) return ROD_STOCK;
        if (form == rodLong) return LONG_ROD_STOCK;
        if (form == bolt) return BOLT_STOCK;
        if (form == screw) return SCREW_STOCK;
        if (form == ring) return RING_STOCK;
        if (form == foil) return FOIL_STOCK;
        if (form == wireGtSingle) return SINGLE_WIRE_STOCK;
        if (form == wireGtDouble) return DOUBLE_WIRE_STOCK;
        if (form == wireFine) return FINE_WIRE_STOCK;
        throw new IllegalArgumentException("No campaign stock size for material form " + form);
    }

    /** Supplies all five registered fluid-pipe sizes for a pipe-capable material. */
    private void pipes(Material material) {
        supply(pipeTinyFluid, material, 64);
        supply(pipeSmallFluid, material, 64);
        supply(pipeNormalFluid, material, 64);
        supply(pipeLargeFluid, material, 32);
        supply(pipeHugeFluid, material, 16);
    }

    private void tools(String material) {
        for (String tool : HAND_TOOLS) {
            supply("gtceu:" + material + "_" + tool, HAND_TOOL_COPIES);
        }
    }

    /** Credits a registered material form; an unregistered form is a hard provisioning error. */
    private void supply(TagPrefix prefix, Material material, int count) {
        if (material == null) {
            throw new IllegalArgumentException("Campaign stock requested a null material");
        }
        if (count <= 0) {
            throw new IllegalArgumentException("Campaign stock needs a positive count for "
                    + prefix + " x " + material.getName());
        }
        ItemStack stack = ChemicalHelper.get(prefix, material, count);
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("Campaign stock form is not registered: " + prefix
                    + " x " + material.getName() + " (expected item "
                    + prefix.idPattern().formatted(material.getName()) + ")");
        }
        put(stack);
    }

    private void supply(ItemStack stack) {
        put(stack);
    }

    private void supply(String id, int count) {
        if (count <= 0) {
            throw new IllegalArgumentException("Campaign stock needs a positive count for " + id);
        }
        Item item = requireItem(id);
        int remaining = count;
        while (remaining > 0) {
            int chunk = Math.min(remaining, item.getMaxStackSize());
            put(new ItemStack(item, chunk));
            remaining -= chunk;
        }
    }

    /**
     * Stocks an optional material form. A form this GTM build does not generate for the material
     * is skipped (and logged) instead of failing provisioning; required forms still go through
     * {@link #supply(TagPrefix, Material, int)} and fail loud.
     */
    private void supplyIfGenerated(TagPrefix prefix, Material material, int count) {
        ItemStack stack = ChemicalHelper.get(prefix, material, count);
        if (stack.isEmpty()) {
            GTCEu.LOGGER.info("Campaign stock skips optional unregistered form {} x {}",
                    prefix, material == null ? "null" : material.getName());
            return;
        }
        put(stack);
    }

    /** Counts a material form in the bank, treating an unregistered form as zero stock. */
    private int stockOf(TagPrefix prefix, Material material) {
        ItemStack stack = ChemicalHelper.get(prefix, material, 1);
        return stack.isEmpty() ? 0 : countItem(stack.getItem());
    }

    private int totalItems() {
        int total = 0;
        for (ItemStack stack : bank) total += stack.getCount();
        return total;
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe index, bounded candidate search and transactional crafting
    // ---------------------------------------------------------------------------------------------

    private ItemStack craftItem(Item target, int count, Set<Item> path) {
        if (count <= 0) return ItemStack.EMPTY;
        if (count > target.getMaxStackSize()) {
            throw new CraftFailure("requested " + count + " x " + itemName(target)
                    + " exceeds the stack size");
        }
        if (path.size() >= MAX_RECIPE_DEPTH) {
            throw new AbortCraft("recipe chain exceeded " + MAX_RECIPE_DEPTH + " levels at "
                    + itemName(target));
        }
        if (!path.add(target)) {
            throw new CraftFailure("cyclic workbench recipe at " + itemName(target));
        }
        try {
            ItemStack result = takeUpTo(target, count);
            int operations = 0;
            while (result.getCount() < count) {
                if (++operations > MAX_CRAFT_OPERATIONS) {
                    throw new AbortCraft("too many recipe operations while making " + itemName(target));
                }
                step();
                ItemStack crafted = craftOnce(target, path);
                if (crafted.isEmpty()) {
                    throw new CraftFailure("loaded recipes produced no " + itemName(target));
                }
                if (result.isEmpty()) result = crafted.copy();
                else result.grow(crafted.getCount());
            }
            if (result.getCount() > count) {
                put(result.split(result.getCount() - count));
            }
            return result;
        } finally {
            path.remove(target);
        }
    }

    private ItemStack craftOnce(Item target, Set<Item> path) {
        List<CraftingRecipe> recipes = recipesFor(target);
        if (recipes.isEmpty()) {
            throw new CraftFailure("no loaded workbench recipe outputs " + itemName(target));
        }
        for (CraftingRecipe recipe : recipes) {
            List<ItemStack> before = snapshot();
            try {
                ItemStack result = attempt(recipe, target, path);
                if (result != null && !result.isEmpty()) return result;
            } catch (AbortCraft abort) {
                throw abort;
            } catch (CraftFailure ignored) {
                // Try the next loaded recipe; the bank is rolled back below.
            }
            restore(before);
        }
        throw new CraftFailure("no loaded recipe alternative is craftable for " + itemName(target));
    }

    private ItemStack attempt(CraftingRecipe recipe, Item target, Set<Item> path) {
        if (recipe instanceof ShapedRecipe shaped) {
            int gridWidth = 3;
            int gridHeight = 3;
            // GTM's strict-size recipes (for example the 2x2 small-dust disassembly) are ordinary
            // ShapedRecipe subclasses whose matches() rejects any larger grid.
            if (recipe instanceof StrictShapedRecipe strict && strict.isMatchSize()) {
                gridWidth = shaped.getWidth();
                gridHeight = shaped.getHeight();
            }
            for (boolean mirror : new boolean[] { false, true }) {
                List<SlotRef> slots = slotsOf(shaped, mirror, gridWidth);
                if (slots == null) continue;
                List<ItemStack> before = snapshot();
                ItemStack result = attemptArrangement(recipe, target, slots, path,
                        grid(gridWidth, gridHeight));
                if (result != null && !result.isEmpty()) return result;
                restore(before);
            }
            return null;
        }
        List<SlotRef> slots = compactSlots(recipe);
        if (slots == null) return null;
        return attemptArrangement(recipe, target, slots, path, SteamCraftingTest.grid());
    }

    private static List<SlotRef> slotsOf(ShapedRecipe recipe, boolean mirror, int gridWidth) {
        int width = recipe.getWidth();
        int height = recipe.getHeight();
        if (width <= 0 || height <= 0 || width > gridWidth || height > 3) return null;
        NonNullList<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.size() != width * height) return null;
        List<SlotRef> slots = new ArrayList<>(width * height);
        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int placedColumn = mirror ? width - 1 - column : column;
                slots.add(new SlotRef(row * gridWidth + placedColumn, ingredients.get(row * width + column)));
            }
        }
        return slots;
    }

    private static List<SlotRef> compactSlots(CraftingRecipe recipe) {
        NonNullList<Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.size() > 9) return null;
        List<SlotRef> slots = new ArrayList<>(ingredients.size());
        for (int slot = 0; slot < ingredients.size(); slot++) {
            slots.add(new SlotRef(slot, ingredients.get(slot)));
        }
        return slots;
    }

    private static TransientCraftingContainer grid(int width, int height) {
        if (width == 3 && height == 3) return SteamCraftingTest.grid();
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        }, width, height);
    }

    private ItemStack attemptArrangement(CraftingRecipe recipe, Item target, List<SlotRef> slots,
                                         Set<Item> path, TransientCraftingContainer grid) {
        // Dynamic ingredient order: the scarcest slots are filled first, re-evaluated from the
        // current bank for every attempt. The bounded candidate lists then prune early instead of
        // exploring the abundant ingredients first.
        List<SlotRef> order = new ArrayList<>(slots);
        order.sort(Comparator
                .comparingInt((SlotRef slot) -> candidates(slot.ingredient()).size())
                .thenComparingInt(SlotRef::index));
        if (!fillSlots(order, 0, path, grid)) return null;
        if (!recipe.matches(grid, h.getLevel())) return null;

        var found = h.getLevel().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel());
        if (found.isEmpty() || !found.orElseThrow().getId().equals(recipe.getId())) return null;

        ItemStack output = recipe.assemble(grid, h.getLevel().registryAccess());
        if (!matchesCraftTarget(output,target)) return null;
        if (output.getCount() > target.getMaxStackSize()) return null;

        // Real remainders, computed before the grid is consumed. GT tools return a damaged copy
        // from getCraftingRemainingItem (ToolHelper.damageItemWhenCrafting), so the tool wear is
        // genuine; vanilla container items keep their own remainder. Both are banked again.
        NonNullList<ItemStack> remainders = recipe.getRemainingItems(grid);
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack consumed = grid.getItem(slot);
            if (!consumed.isEmpty()) consumed.shrink(1);
        }
        for (ItemStack remainder : remainders) {
            if (!remainder.isEmpty()) put(remainder);
        }
        return output.copy();
    }

    private boolean fillSlots(List<SlotRef> slots, int index, Set<Item> path,
                              TransientCraftingContainer grid) {
        if (index == slots.size()) return true;
        SlotRef slot = slots.get(index);
        Ingredient ingredient = slot.ingredient();
        if (ingredient.isEmpty()) {
            grid.setItem(slot.index(), ItemStack.EMPTY);
            return fillSlots(slots, index + 1, path, grid);
        }

        for (ItemStack candidate : candidates(ingredient)) {
            step();
            List<ItemStack> before = snapshot();
            ItemStack one = ItemStack.EMPTY;
            try {
                one = sourceOne(ingredient, candidate, path);
            } catch (AbortCraft abort) {
                throw abort;
            } catch (CraftFailure ignored) {
                // Try the next representative item of this ingredient.
            }
            if (!one.isEmpty()) {
                grid.setItem(slot.index(), one);
                if (fillSlots(slots, index + 1, path, grid)) return true;
                grid.setItem(slot.index(), ItemStack.EMPTY);
            }
            restore(before);
        }
        return false;
    }

    private ItemStack sourceOne(Ingredient ingredient, ItemStack candidate, Set<Item> path) {
        Item item = candidate.getItem();
        ItemStack banked = takeOne(ingredient, item);
        if (!banked.isEmpty()) return banked;
        if (path.contains(item)) return ItemStack.EMPTY;
        ItemStack crafted = craftItem(item, 1, path);
        if (crafted.getCount() == 1 && ingredient.test(crafted)) return crafted;
        return ItemStack.EMPTY;
    }

    private ItemStack takeOne(Ingredient ingredient, Item item) {
        for (int index = 0; index < bank.size(); index++) {
            ItemStack stack = bank.get(index);
            if (!stack.is(item) || !ingredient.test(stack)) continue;
            ItemStack one = stack.copyWithCount(1);
            stack.shrink(1);
            if (stack.isEmpty()) bank.remove(index);
            return one;
        }
        return ItemStack.EMPTY;
    }

    /**
     * Bounded candidate set for one ingredient: duplicate items are removed, banked items are
     * preferred, then GTM items, then the deterministic id order. At most
     * {@link #MAX_INGREDIENT_CANDIDATES} representatives are ever tried.
     */
    private List<ItemStack> candidates(Ingredient ingredient) {
        List<ItemStack> candidates = new ArrayList<>();
        Set<Item> seen = new HashSet<>();
        for (ItemStack stack : ingredient.getItems()) {
            if (stack.isEmpty() || !seen.add(stack.getItem())) continue;
            candidates.add(stack.copyWithCount(1));
        }
        candidates.sort(Comparator
                .comparingInt((ItemStack stack) -> countItem(stack.getItem()) > 0 ? 0 : 1)
                .thenComparingInt(stack -> itemName(stack.getItem()).startsWith("gtceu:") ? 0 : 1)
                .thenComparing(stack -> itemName(stack.getItem())));
        if (candidates.size() > MAX_INGREDIENT_CANDIDATES) {
            return new ArrayList<>(candidates.subList(0, MAX_INGREDIENT_CANDIDATES));
        }
        return candidates;
    }

    /** Scans the loaded workbench recipes exactly once into a bounded output-item index. */
    private Map<Item, List<RecipeEntry>> recipeIndex() {
        if (recipeIndex != null) return recipeIndex;
        Map<Item, List<RecipeEntry>> index = new HashMap<>();
        var registryAccess = h.getLevel().registryAccess();
        for (CraftingRecipe recipe : h.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.isSpecial()) continue;
            ItemStack result;
            try {
                result = recipe.getResultItem(registryAccess);
            } catch (RuntimeException ignored) {
                continue;
            }
            if (result.isEmpty()) continue;
            index.computeIfAbsent(result.getItem(), key -> new ArrayList<>())
                    .add(new RecipeEntry(recipe, result.copy()));
        }
        recipeIndex = index;
        return index;
    }

    private List<CraftingRecipe> recipesFor(Item target) {
        return recipeCache.computeIfAbsent(target, this::boundedRecipes);
    }

    private List<CraftingRecipe> boundedRecipes(Item target) {
        List<CraftingRecipe> matches = new ArrayList<>();
        for (RecipeEntry entry : recipeIndex().getOrDefault(target, List.of())) {
            if (!matchesCraftTarget(entry.result(), target)) continue;
            matches.add(entry.recipe());
        }
        matches.sort(Comparator.comparing(recipe -> recipe.getId().toString()));
        if (matches.size() > MAX_RECIPES_PER_ITEM) {
            matches = new ArrayList<>(matches.subList(0, MAX_RECIPES_PER_ITEM));
        }
        return List.copyOf(matches);
    }

    /**
     * GT tool recipe NBT can differ from the default NBT of a registered tool item, so for an
     * {@link IGTTool} the fixed registered item alone defines identity while the real assembled
     * NBT and the returned wear are kept. Every other item still matches by exact item and tags.
     */
    private static boolean matchesCraftTarget(ItemStack output, Item target) {
        return !output.isEmpty() && output.is(target) && (target instanceof IGTTool || ItemStack.isSameItemSameTags(output, new ItemStack(target)));
    }

    private void step() {
        if (++recipeSteps > MAX_RECIPE_STEPS) {
            throw new AbortCraft("workbench alternative search exceeded " + MAX_RECIPE_STEPS + " steps");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Bank primitives
    // ---------------------------------------------------------------------------------------------

    private ItemStack takeUpTo(Item item, int limit) {
        ItemStack result = ItemStack.EMPTY;
        int left = limit;
        for (int index = 0; index < bank.size() && left > 0; ) {
            ItemStack stack = bank.get(index);
            if (!stack.is(item)) {
                index++;
                continue;
            }
            if (!result.isEmpty() && !ItemStack.isSameItemSameTags(result, stack)) {
                index++;
                continue;
            }
            int amount = Math.min(left, stack.getCount());
            if (result.isEmpty()) result = stack.copyWithCount(amount);
            else result.grow(amount);
            stack.shrink(amount);
            if (stack.isEmpty()) bank.remove(index);
            else index++;
            left -= amount;
        }
        return result;
    }

    private void merge(ItemStack piece) {
        for (ItemStack existing : bank) {
            if (existing.getCount() >= existing.getMaxStackSize()) continue;
            if (!ItemStack.isSameItemSameTags(existing, piece)) continue;
            int amount = Math.min(piece.getCount(), existing.getMaxStackSize() - existing.getCount());
            existing.grow(amount);
            piece.shrink(amount);
            if (piece.isEmpty()) return;
        }
        if (!piece.isEmpty()) bank.add(piece.copy());
    }

    private int countItem(Item item) {
        int total = 0;
        for (ItemStack stack : bank) {
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private List<ItemStack> snapshot() {
        List<ItemStack> copy = new ArrayList<>(bank.size());
        for (ItemStack stack : bank) copy.add(stack.copy());
        return copy;
    }

    private void restore(List<ItemStack> snapshot) {
        bank.clear();
        for (ItemStack stack : snapshot) bank.add(stack.copy());
    }

    /** Resolves a real item id; an unregistered id is an immediate, loud provisioning error. */
    private static Item requireItem(String id) {
        ResourceLocation key = id(id);
        Item item = ForgeRegistries.ITEMS.getValue(key);
        if (item == null) throw new IllegalArgumentException("Unknown campaign item id: " + key);
        return item;
    }

    private static String itemName(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        return key == null ? item.toString() : key.toString();
    }

    /** Allows {@code gtceu:}, {@code stellar_quantum_steam:}, {@code minecraft:} and gtceu shorthand. */
    static ResourceLocation id(String raw) {
        if (raw == null || raw.isEmpty()) throw new IllegalArgumentException("Empty campaign id");
        String full = raw.indexOf(':') >= 0 ? raw : "gtceu:" + raw;
        return ResourceLocation.parse(full);
    }

    private record SlotRef(int index, Ingredient ingredient) {}

    private record RecipeEntry(CraftingRecipe recipe, ItemStack result) {}

    private static class CraftFailure extends RuntimeException {
        CraftFailure(String message) {
            super(message);
        }
    }

    private static final class AbortCraft extends CraftFailure {
        AbortCraft(String message) {
            super(message);
        }
    }
}
