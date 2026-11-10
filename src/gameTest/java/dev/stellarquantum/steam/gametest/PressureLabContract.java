package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.BronzePressureRecipes;
import dev.stellarquantum.steam.CircuitReplacementTrial;
import dev.stellarquantum.steam.ElectronicHeatRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rodLong;

/**
 * The bronze pressure line's zero-circuit starting contract and permanent recipe epoch.
 *
 * <p>The pressure line is active on every server; the legacy
 * {@code -PbronzePressureTrial=true} selector only chooses this isolated GameTest namespace, world
 * and pacing. Its machines are {@code BronzePressureMachines.BRONZE_STEAM_EJECTOR},
 * {@code BRONZE_VACUUM_CHAMBER} and {@code BRONZE_PRESSURE_PIPE}; the canonical recipes are the
 * vacuum chamber's {@code glue} and {@code vacuum_tube} entries plus the assembler's
 * {@code vacuum_tube_batch_copper}, {@code vacuum_tube_batch_annealed_copper} and
 * {@code vacuum_tube_core_lead} entries.</p>
 *
 * <p>The permanent epoch removes GTCEu's hand vacuum tube and the four direct lower-tier
 * finished-tube entries (two heat-processor conversions and the two red-alloy assemblers), but it
 * keeps GTCEu's native {@code assembler/vacuum_tube_plain} and every vacuum-tube core route. The
 * finished tube therefore has no workbench route at all, while the core stays craftable by the heat
 * processor, the assembler and the workbench.</p>
 */
final class PressureLabContract {

    static final String MOD_ID = GTSteamModern.MOD_ID;
    static final String PUMP_ID = MOD_ID + ":bronze_steam_ejector";
    static final String CHAMBER_ID = MOD_ID + ":bronze_vacuum_chamber";
    static final String PIPE_ID = MOD_ID + ":bronze_pressure_pipe";
    static final String CORE_ID = MOD_ID + ":vacuum_tube_component";
    static final String GLUE_ID = "gtceu:glue";
    static final String STEAM_ID = "gtceu:steam";
    static final String GLASS_TUBE_ID = "gtceu:glass_tube";
    static final String VACUUM_TUBE_ID = "gtceu:vacuum_tube";

    /** Exact provider paths: GTM prefixes GT recipes with the type path and shapes with shaped/. */
    static final String GLUE_RECIPE = "vacuum_chamber/glue";
    static final String TUBE_RECIPE = "vacuum_chamber/vacuum_tube";
    static final String LV_COPPER_RECIPE = "assembler/vacuum_tube_batch_copper";
    static final String LV_ANNEALED_RECIPE = "assembler/vacuum_tube_batch_annealed_copper";
    static final String CORE_ASSEMBLER_RECIPE = "assembler/vacuum_tube_core_lead";
    static final String CORE_HANDCRAFT_RECIPE = "shaped/vacuum_tube_core";
    static final String HEAT_CORE_RECIPE = "heat_electronic_processor/vacuum_tube_components";

    private static final ResourceLocation NATIVE_TUBE_ASSEMBLER =
            gtceu("assembler/vacuum_tube_plain");
    private static final String HEAT_COPPER_FALLBACK =
            "heat_electronic_processor/vacuum_tube_copper";
    private static final String HEAT_ANNEALED_FALLBACK =
            "heat_electronic_processor/vacuum_tube_annealed_copper";
    private static final String RED_ALLOY_TUBE = "assembler/vacuum_tube_red_alloy";
    private static final String RED_ALLOY_TUBE_ANNEALED =
            "assembler/vacuum_tube_red_alloy_annealed";

    /** The declared, pre-steam-modifier values of the production recipes. */
    static final int GLUE_DECLARED_TICKS = 600;
    static final int TUBE_DECLARED_TICKS = 200;
    static final int LV_DECLARED_TICKS = 120;
    static final int GLUE_WORK_TICKS = GLUE_DECLARED_TICKS * 2;
    static final int TUBE_WORK_TICKS = TUBE_DECLARED_TICKS * 2;
    static final int LV_WORK_TICKS = LV_DECLARED_TICKS;
    static final int PRESSURE_REQUIRED_PA = 20_000;

    private PressureLabContract() {}

    /**
     * The permanent epoch must be active, and the actual receipts must already be in the loaded
     * manager. This no longer reads the retired trial properties: a {@code false} command-line value
     * cannot disable the pressure line.
     */
    static void assertEnabled(GameTestHelper h) {
        h.assertTrue(BronzePressureRecipes.enabled(),
                "The permanent bronze pressure epoch must report enabled");
        h.assertTrue(CircuitReplacementTrial.enabled(),
                "The permanent circuit replacement epoch must report enabled");
        requiredGt(h, GLUE_RECIPE, BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
        requiredGt(h, TUBE_RECIPE, BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
    }

    /**
     * The bank starts with no finished circuit, no pressure machine, no target product and no
     * diamond. The machine parts are crafted by {@link #seedOneMinedDiamond} after this check.
     */
    static void assertZeroCircuitStart(CampaignStock stock) {
        GameTestHelper h = stock.h;
        List<Item> circuits = tagged(CustomTags.CIRCUITS_ARRAY);
        h.assertFalse(circuits.isEmpty(),
                "GTCEu's circuit item tags must be bound before the zero-circuit check");
        for (Item circuit : circuits) {
            h.assertTrue(stock.count(itemId(circuit)) == 0,
                    "The pressure lab must start with zero " + itemId(circuit));
        }
        h.assertTrue(stock.count(CORE_ID) == 0,
                "The pressure lab must start with zero " + CORE_ID);
        h.assertTrue(stock.count(VACUUM_TUBE_ID) == 0,
                "The pressure lab must start with zero " + VACUUM_TUBE_ID);
        h.assertTrue(stock.count(GLASS_TUBE_ID) == 0,
                "The pressure lab must start with zero finished glass tubes");
        h.assertTrue(stock.fluidCount(GLUE_ID) == 0,
                "The pressure lab must start with zero glue");
        h.assertTrue(stock.count("minecraft:diamond") == 0,
                "CampaignStock must not seed a diamond; the pressure fixture deposits exactly one");
        for (String machine : List.of(PUMP_ID, CHAMBER_ID, PIPE_ID)) {
            h.assertTrue(stock.count(machine) == 0,
                    "The pressure lab must start with zero " + machine);
        }
    }

    /**
     * Deposits exactly one naturally mined diamond and the workbench-made pressure-lab machine
     * parts. The diamond is the only fixture-only input: the bronze hull, steel hull, iron gear and
     * the two chamber pistons are real workbench crafts from the finite bank
     * ({@code gtceu:shaped/bronze_hull}, {@code gtceu:shaped/steel_hull},
     * {@code gtceu:shaped/gear_iron} and the vanilla piston craft).
     */
    static void seedOneMinedDiamond(CampaignStock stock) {
        GameTestHelper h = stock.h;
        h.assertTrue(stock.count("minecraft:diamond") == 0,
                "The diamond seed must run against a bank with zero diamonds");
        stock.put(new ItemStack(Items.DIAMOND, 1));
        h.assertTrue(stock.count("minecraft:diamond") == 1,
                "The pressure lab must deposit exactly one mined diamond, found "
                        + stock.count("minecraft:diamond"));

        craftFromBank(stock, "bronze hull", GTBlocks.BRONZE_HULL.asStack());
        craftFromBank(stock, "steel hull", GTBlocks.STEEL_HULL.asStack());
        craftFromBank(stock, "iron gear", ironGear(h));
        craftFromBank(stock, "chamber pistons", new ItemStack(Items.PISTON, 2));
    }

    /**
     * Canonical recipe details for the pressure epoch. The two heat finished-tube fallbacks and
     * the two red-alloy assembler finals must be gone; GTCEu's native plain-tube assembler and the
     * three legitimate core routes must remain.
     */
    static void assertRecipeEpoch(GameTestHelper h) {
        GTRecipe glue = requiredGt(h, GLUE_RECIPE, BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
        assertTiming(h, glue, GLUE_DECLARED_TICKS, 8);
        h.assertTrue(CoalTestRig.inputItem(glue, GTItems.STICKY_RESIN.get()) == 4,
                GLUE_RECIPE + " must consume four sticky resin");
        h.assertTrue(CoalTestRig.inputItem(glue,
                        ChemicalHelper.get(rodLong, GTMaterials.Iron).getItem()) == 1,
                GLUE_RECIPE + " must declare one long iron rod");
        h.assertTrue(catalystChance(glue, ChemicalHelper.get(rodLong, GTMaterials.Iron).getItem()) == 0,
                GLUE_RECIPE + " must keep the long iron rod unconsumed");
        h.assertTrue(CoalTestRig.inputFluid(glue, GTMaterials.Water.getFluid()) == 1_000,
                GLUE_RECIPE + " must consume 1000 mB water");
        h.assertTrue(CoalTestRig.outputFluid(glue, GTMaterials.Glue.getFluid()) == 200,
                GLUE_RECIPE + " must produce 200 mB glue");

        GTRecipe tube = requiredGt(h, TUBE_RECIPE, BronzePressureRecipes.VACUUM_CHAMBER_RECIPES);
        assertTiming(h, tube, TUBE_DECLARED_TICKS, 8);
        assertTubeInputs(h, tube, GTMaterials.Copper);
        h.assertTrue(CoalTestRig.inputFluid(tube, GTMaterials.Glue.getFluid()) == 200,
                TUBE_RECIPE + " must consume 200 mB glue");
        h.assertTrue(CoalTestRig.outputItem(tube, GTItems.VACUUM_TUBE.get()) == 2,
                TUBE_RECIPE + " must produce two vacuum tubes");
        h.assertTrue(Math.abs(recipePressurePa(tube) - PRESSURE_REQUIRED_PA) <= 0.5,
                TUBE_RECIPE + " recipe data pressure must be the Double 20000 Pa, found "
                        + recipePressurePa(tube));

        GTRecipe lvCopper = requiredGt(h, LV_COPPER_RECIPE, GTRecipeTypes.ASSEMBLER_RECIPES);
        assertTiming(h, lvCopper, LV_DECLARED_TICKS, 30);
        assertTubeInputs(h, lvCopper, GTMaterials.Copper);
        h.assertTrue(CoalTestRig.inputFluid(lvCopper, GTMaterials.Glue.getFluid()) == 100,
                LV_COPPER_RECIPE + " must consume 100 mB glue");
        h.assertTrue(CoalTestRig.outputItem(lvCopper, GTItems.VACUUM_TUBE.get()) == 4,
                LV_COPPER_RECIPE + " must produce four vacuum tubes");

        GTRecipe lvAnnealed = requiredGt(h, LV_ANNEALED_RECIPE, GTRecipeTypes.ASSEMBLER_RECIPES);
        assertTiming(h, lvAnnealed, LV_DECLARED_TICKS, 30);
        assertTubeInputs(h, lvAnnealed, GTMaterials.AnnealedCopper);
        h.assertTrue(CoalTestRig.inputFluid(lvAnnealed, GTMaterials.Glue.getFluid()) == 100,
                LV_ANNEALED_RECIPE + " must consume 100 mB glue");
        h.assertTrue(CoalTestRig.outputItem(lvAnnealed, GTItems.VACUUM_TUBE.get()) == 4,
                LV_ANNEALED_RECIPE + " must produce four vacuum tubes");

        GTRecipe coreAssembler = requiredGt(h, CORE_ASSEMBLER_RECIPE,
                GTRecipeTypes.ASSEMBLER_RECIPES);
        assertTiming(h, coreAssembler, 60, 7);
        h.assertTrue(CoalTestRig.inputItem(coreAssembler, GTItems.GLASS_TUBE.get()) == 1
                        && CoalTestRig.inputItem(coreAssembler,
                        ChemicalHelper.get(TagPrefix.wireFine, GTMaterials.Lead).getItem()) == 2
                        && CoalTestRig.inputItem(coreAssembler,
                        ChemicalHelper.get(TagPrefix.foil, GTMaterials.Tin).getItem()) == 1,
                CORE_ASSEMBLER_RECIPE
                        + " must consume one glass tube, two lead fine wires and one tin foil");
        h.assertTrue(CoalTestRig.outputItem(coreAssembler,
                        SteamItems.VACUUM_TUBE_COMPONENTS.get()) == 2,
                CORE_ASSEMBLER_RECIPE + " must produce two vacuum tube cores");

        Recipe<?> coreHandcraft = requiredRecipe(h, CORE_HANDCRAFT_RECIPE);
        ItemStack handcrafted = coreHandcraft.getResultItem(h.getLevel().registryAccess());
        h.assertTrue(coreHandcraft.getType() == RecipeType.CRAFTING
                        && handcrafted.is(SteamItems.VACUUM_TUBE_COMPONENTS.get())
                        && handcrafted.getCount() == 4,
                CORE_HANDCRAFT_RECIPE + " must hand-craft four vacuum tube cores, found "
                        + handcrafted);

        GTRecipe heatCore = requiredGt(h, HEAT_CORE_RECIPE,
                ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES);
        h.assertTrue(CoalTestRig.outputItem(heatCore,
                        SteamItems.VACUUM_TUBE_COMPONENTS.get()) == 1,
                HEAT_CORE_RECIPE + " must keep producing one vacuum tube core");

        GTRecipe nativeTube = requiredGt(h, NATIVE_TUBE_ASSEMBLER,
                GTRecipeTypes.ASSEMBLER_RECIPES);
        h.assertTrue(CoalTestRig.outputItem(nativeTube, GTItems.VACUUM_TUBE.get()) == 2,
                "GTCEu's native " + NATIVE_TUBE_ASSEMBLER + " must keep producing two tubes");

        assertAbsent(h, id(HEAT_COPPER_FALLBACK));
        assertAbsent(h, id(HEAT_ANNEALED_FALLBACK));
        assertAbsent(h, gtceu(RED_ALLOY_TUBE));
        assertAbsent(h, gtceu(RED_ALLOY_TUBE_ANNEALED));

        assertNoHandFinishedTube(h);
    }

    static void assertCraftedDefinition(GameTestHelper h, ItemStack crafted,
                                        MachineDefinition definition, String label) {
        h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == 1,
                label + " craft returned " + crafted);
        h.assertTrue(crafted.is(definition.asStack().getItem()),
                label + " craft returned " + crafted + " instead of the registered "
                        + definition.getId());
    }

    /** The trial must have no workbench route to the finished tube under any recipe id. */
    private static void assertNoHandFinishedTube(GameTestHelper h) {
        var registryAccess = h.getLevel().registryAccess();
        List<ResourceLocation> handTubes = new ArrayList<>();
        for (CraftingRecipe recipe : h.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.getResultItem(registryAccess).is(GTItems.VACUUM_TUBE.get())) {
                handTubes.add(recipe.getId());
            }
        }
        h.assertTrue(handTubes.isEmpty(),
                "The pressure trial must leave no workbench route to the finished vacuum tube; "
                        + "still loaded: " + handTubes);
    }

    private static void assertTubeInputs(GameTestHelper h, GTRecipe recipe, Material wire) {
        h.assertTrue(CoalTestRig.inputItem(recipe, SteamItems.VACUUM_TUBE_COMPONENTS.get()) == 1
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.ring, GTMaterials.Steel).getItem()) == 2
                        && CoalTestRig.inputItem(recipe,
                        ChemicalHelper.get(TagPrefix.wireFine, wire).getItem()) == 4,
                recipe.getId() + " must consume one core, two steel rings and four "
                        + wire.getName() + " fine wires");
    }

    private static void assertTiming(GameTestHelper h, GTRecipe recipe, int duration, long eut) {
        h.assertTrue(recipe.duration == duration && recipe.getInputEUt().getTotalEU() == eut,
                recipe.getId() + " must declare " + duration + " ticks at " + eut
                        + " EU/t, found " + recipe.duration + " at "
                        + recipe.getInputEUt().getTotalEU());
    }

    private static int catalystChance(GTRecipe recipe, Item item) {
        for (var content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                if (stack.is(item)) return content.chance;
            }
        }
        return -1;
    }

    /** The pressure recipe stores its requirement as the exact {@code pressure} NBT double in Pa. */
    static double recipePressurePa(GTRecipe recipe) {
        return recipe.data.contains(BronzePressureRecipes.PRESSURE_DATA_KEY)
                ? recipe.data.getDouble(BronzePressureRecipes.PRESSURE_DATA_KEY) : Double.NaN;
    }

    static GTRecipe requiredGt(GameTestHelper h, String path, GTRecipeType type) {
        return requiredGt(h, id(path), type);
    }

    private static GTRecipe requiredGt(GameTestHelper h, ResourceLocation id, GTRecipeType type) {
        Recipe<?> loaded = h.getLevel().getRecipeManager().byKey(id).orElse(null);
        h.assertTrue(loaded instanceof GTRecipe, "Missing recipe " + id + " on "
                + type.registryName);
        GTRecipe recipe = (GTRecipe) loaded;
        h.assertTrue(recipe.getType() == type, "Expected " + id + " on " + type.registryName
                + ", found " + recipe.getType().registryName);
        return recipe;
    }

    static Recipe<?> requiredRecipe(GameTestHelper h, String path) {
        ResourceLocation id = id(path);
        Recipe<?> loaded = h.getLevel().getRecipeManager().byKey(id).orElse(null);
        h.assertTrue(loaded != null, "Missing workbench recipe " + id);
        return loaded;
    }

    private static void assertAbsent(GameTestHelper h, ResourceLocation id) {
        h.assertTrue(h.getLevel().getRecipeManager().byKey(id).isEmpty(),
                "The pressure trial must remove the superseded route " + id);
    }

    /**
     * Crafts one machine part through the loaded workbench and leaves it in the finite bank. The
     * part itself must not be pre-seeded, so this also proves the workbench route is real.
     */
    private static void craftFromBank(CampaignStock stock, String label, ItemStack expected) {
        GameTestHelper h = stock.h;
        h.assertFalse(expected.isEmpty(), "GTM must register the " + label);
        String id = itemId(expected.getItem());
        h.assertTrue(stock.count(id) == 0,
                "The " + label + " must not be pre-seeded; seedOneMinedDiamond crafts it from the bank");
        ItemStack crafted = stock.make(id, expected.getCount());
        h.assertTrue(crafted.getCount() == expected.getCount()
                        && ItemStack.isSameItemSameTags(crafted, expected),
                "CampaignStock.make must craft " + expected.getCount() + " x " + id + " (" + label
                        + "), found " + crafted);
        stock.put(crafted);
        h.assertTrue(stock.count(id) == expected.getCount(),
                "The crafted " + label + " must stay in the finite bank, found " + stock.count(id));
    }

    private static ItemStack ironGear(GameTestHelper h) {
        ItemStack gear = ChemicalHelper.get(TagPrefix.gear, GTMaterials.Iron);
        h.assertFalse(gear.isEmpty(), "GTM must register the bronze ejector's iron gear");
        return gear;
    }

    /** The real GTCEu circuit items, resolved from its bound item tags rather than guessed ids. */
    @SafeVarargs
    private static List<Item> tagged(TagKey<Item>... tags) {
        List<Item> items = new ArrayList<>();
        for (TagKey<Item> tag : tags) {
            for (Item item : ForgeRegistries.ITEMS.tags().getTag(tag)) {
                if (!items.contains(item)) items.add(item);
            }
        }
        return items;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    private static String itemId(ItemStack stack) {
        return itemId(stack.getItem());
    }

    private static String itemId(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) throw new IllegalArgumentException("Unregistered pressure-lab item " + item);
        return id.toString();
    }
}
