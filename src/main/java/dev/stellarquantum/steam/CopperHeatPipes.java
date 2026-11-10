package dev.stellarquantum.steam;

import com.tterrag.registrate.util.entry.BlockEntry;

import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * Registration for the ten player-facing copper heat conductors.
 *
 * <p>The five ordinary sizes and their five insulated variants are kept in a stable display order
 * for the GT material-pipe creative tab. {@link #get(boolean, int)} is the canonical lookup used
 * by the independent heat-routing implementation; it resolves after Forge's block registry event,
 * like every other {@link BlockEntry} in the addon.</p>
 */
public final class CopperHeatPipes {

    /**
     * Ordered shipped tiers: the size multiplier used by {@link CopperHeatPipeBlock} and the id
     * suffix shared by the ordinary and insulated block ids.
     */
    private record Tier(int sizeMultiplier, String name) {}

    private static final List<Tier> TIERS = List.of(
            new Tier(1, "single"),
            new Tier(2, "double"),
            new Tier(4, "quadruple"),
            new Tier(8, "octal"),
            new Tier(16, "hex"));

    private static final List<BlockEntry<CopperHeatPipeBlock>> ORDINARY = registerAll(false);
    private static final List<BlockEntry<CopperHeatPipeBlock>> INSULATED = registerAll(true);

    /** Stable display order: ordinary sizes first, then the insulated variants of the same sizes. */
    public static final List<BlockEntry<CopperHeatPipeBlock>> ALL = allEntries();

    private CopperHeatPipes() {}

    /**
     * Returns the conductor for the given variant and size multiplier.
     *
     * @param insulated      whether the insulated variant is requested
     * @param sizeMultiplier one of 1, 2, 4, 8 or 16
     * @throws IllegalArgumentException when the size multiplier is not one of the five shipped sizes
     */
    public static CopperHeatPipeBlock get(boolean insulated, int sizeMultiplier) {
        int index = tierIndex(sizeMultiplier);
        return (insulated ? INSULATED : ORDINARY).get(index).get();
    }

    private static List<BlockEntry<CopperHeatPipeBlock>> registerAll(boolean insulated) {
        List<BlockEntry<CopperHeatPipeBlock>> entries = new ArrayList<>(TIERS.size());
        for (Tier tier : TIERS) {
            String id = (insulated ? "insulated_" : "") + "copper_heat_conductor_" + tier.name();
            entries.add(register(insulated, tier.sizeMultiplier(), id));
        }
        return List.copyOf(entries);
    }

    private static List<BlockEntry<CopperHeatPipeBlock>> allEntries() {
        List<BlockEntry<CopperHeatPipeBlock>> entries = new ArrayList<>(TIERS.size() * 2);
        entries.addAll(ORDINARY);
        entries.addAll(INSULATED);
        return List.copyOf(entries);
    }

    private static int tierIndex(int sizeMultiplier) {
        for (int i = 0; i < TIERS.size(); i++) {
            if (TIERS.get(i).sizeMultiplier() == sizeMultiplier) {
                return i;
            }
        }
        throw new IllegalArgumentException("Unsupported copper heat conductor size: " + sizeMultiplier);
    }

    private static BlockEntry<CopperHeatPipeBlock> register(boolean insulated, int sizeMultiplier,
                                                            String id) {
        return GTSteamModern.REGISTRATE
                .block(id, properties -> new CopperHeatPipeBlock(properties, insulated, sizeMultiplier))
                .initialProperties(() -> Blocks.COPPER_BLOCK)
                .properties(properties -> properties
                        .noOcclusion()
                        .isValidSpawn((state, level, pos, entityType) -> false))
                .item(CopperHeatPipeBlock.PipeBlockItem::new).build()
                .register();
    }

    public static void init() {
        // Load the ten block definitions before Forge fires the block registry event.
    }
}
