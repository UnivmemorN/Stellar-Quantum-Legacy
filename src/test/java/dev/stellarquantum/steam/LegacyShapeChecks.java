package dev.stellarquantum.steam;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline source-fidelity gate for the legacy 15x16x15 heat fluid drill.
 *
 * <p>This harness never launches Minecraft, never bootstraps Forge and never touches a GT class.
 * It only reads NBT tags with {@link NbtIo} and text with {@link Files}, so it runs on the plain
 * test runtime classpath through the {@code checkLegacyShapes} Gradle task.</p>
 *
 * <p>Two independent surfaces are canonicalized the same way: the shipped production
 * {@code heat_fluid_drill.nbt} and the Java {@code DRILL_AISLES} field source text. Aisle 0 is
 * physical z=14 and aisle 14 is physical z=0; rows run bottom-to-top (y 0..15) and each row is
 * appended with exactly one LF. The 3840-byte canonical text must hash to the SHA-256 computed
 * independently from the pinned author ccbb source, so both machine-code shape drift and NBT
 * drift fail before the game starts.</p>
 *
 * <p>The NBT surface is additionally checked for dimensions, absence of fixture block NBT,
 * unique in-bounds positions and the three physical ports: controller {@code (7,7,0)} facing
 * north, LV heat input {@code (5,7,8)} facing west, LV fluid output {@code (9,7,8)} facing
 * east.</p>
 */
public final class LegacyShapeChecks {

    /** SHA-256 of the canonical 3840-byte author ccbb drill shape (240 rows, LF-terminated). */
    private static final String GOLDEN_SHA256 =
            "5419da9e1329c76629c1983e71d72f270b290a805e47a2d6933f063f677d0935";

    private static final int WIDTH = 15;
    private static final int HEIGHT = 16;
    private static final int DEPTH = 15;
    private static final int ROWS = DEPTH * HEIGHT;
    private static final int CANONICAL_BYTES = ROWS * (WIDTH + 1);

    private static final Path NBT_PATH = Path.of(
            "src/main/resources/data/stellar_quantum_steam/structures/heat_fluid_drill.nbt");
    private static final Path JAVA_PATH = Path.of(
            "src/main/java/dev/stellarquantum/steam/HeatFluidDrillMachine.java");

    private static final String CONTROLLER = "stellar_quantum_steam:heat_fluid_drill";
    private static final String HEAT_HATCH = "stellar_quantum_steam:lv_heat_input_hatch";
    private static final String FLUID_OUTPUT = "gtceu:lv_output_hatch";

    private static final int CONTROLLER_X = 7;
    private static final int CONTROLLER_Y = 7;
    private static final int CONTROLLER_Z = 0;
    private static final int HEAT_X = 5;
    private static final int HEAT_Y = 7;
    private static final int HEAT_Z = 8;
    private static final int OUTPUT_X = 9;
    private static final int OUTPUT_Y = 7;
    private static final int OUTPUT_Z = 8;

    private static final Pattern QUOTED_ROW = Pattern.compile("\"([^\"]*)\"");

    private LegacyShapeChecks() {}

    public static void main(String[] args) throws Exception {
        String nbtShape = readNbtShape();
        verifySurface(nbtShape, "production NBT");

        String javaShape = readJavaShape();
        verifySurface(javaShape, "HeatFluidDrillMachine DRILL_AISLES");

        System.out.println("LegacyShapeChecks PASS: 2 surfaces match golden sha256=" + GOLDEN_SHA256);
    }

    // ------------------------------------------------------------------
    // Production NBT surface
    // ------------------------------------------------------------------

    private static String readNbtShape() throws Exception {
        CompoundTag root;
        try (InputStream input = Files.newInputStream(NBT_PATH)) {
            root = NbtIo.readCompressed(input);
        }

        ListTag sizeTag = root.getList("size", Tag.TAG_INT);
        assertEquals("size tag length", 3, sizeTag.size());
        int width = sizeTag.getInt(0);
        int height = sizeTag.getInt(1);
        int depth = sizeTag.getInt(2);
        assertEquals("blueprint width", WIDTH, width);
        assertEquals("blueprint height", HEIGHT, height);
        assertEquals("blueprint depth", DEPTH, depth);

        ListTag paletteTag = root.getList("palette", Tag.TAG_COMPOUND);
        assertTrue("palette must not be empty", paletteTag.size() > 0);
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int index = 0; index < paletteTag.size(); index++) {
            CompoundTag entry = paletteTag.getCompound(index);
            String name = entry.getString("Name");
            // Reject unknown states even when they are not referenced by a block entry.
            symbol(name);
            String facing = "";
            if (entry.contains("Properties", Tag.TAG_COMPOUND)) {
                facing = entry.getCompound("Properties").getString("facing");
            }
            palette.add(new BlockState(name, facing));
        }

        ListTag blocksTag = root.getList("blocks", Tag.TAG_COMPOUND);
        char[][][] cells = new char[WIDTH][HEIGHT][DEPTH];
        for (char[][] plane : cells) {
            for (char[] column : plane) {
                java.util.Arrays.fill(column, ' ');
            }
        }

        Map<Integer, BlockState> byPosition = new HashMap<>();
        Set<Integer> positions = new HashSet<>();
        for (int index = 0; index < blocksTag.size(); index++) {
            CompoundTag block = blocksTag.getCompound(index);
            assertTrue("block entry " + index + " must not carry fixture NBT",
                    !block.contains("nbt"));

            ListTag posTag = block.getList("pos", Tag.TAG_INT);
            assertEquals("block " + index + " pos tag length", 3, posTag.size());
            int x = posTag.getInt(0);
            int y = posTag.getInt(1);
            int z = posTag.getInt(2);
            assertTrue("block " + index + " pos in bounds: " + x + "," + y + "," + z,
                    x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT && z >= 0 && z < DEPTH);

            int stateIndex = block.getInt("state");
            assertTrue("block " + index + " palette index in range: " + stateIndex,
                    stateIndex >= 0 && stateIndex < palette.size());

            int key = positionKey(x, y, z);
            assertTrue("block " + index + " pos is unique: " + x + "," + y + "," + z,
                    positions.add(key));

            BlockState state = palette.get(stateIndex);
            byPosition.put(key, state);
            cells[x][y][z] = symbol(state.name());
        }

        // Physical ports of the shipped north-facing blueprint.
        assertPort(byPosition, CONTROLLER_X, CONTROLLER_Y, CONTROLLER_Z,
                CONTROLLER, "north", "controller");
        assertPort(byPosition, HEAT_X, HEAT_Y, HEAT_Z,
                HEAT_HATCH, "west", "LV heat input hatch");
        assertPort(byPosition, OUTPUT_X, OUTPUT_Y, OUTPUT_Z,
                FLUID_OUTPUT, "east", "LV fluid output hatch");

        return canonical(cells);
    }

    // ------------------------------------------------------------------
    // Java DRILL_AISLES source surface
    // ------------------------------------------------------------------

    private static String readJavaShape() throws Exception {
        String text = Files.readString(JAVA_PATH, StandardCharsets.UTF_8);
        int start = text.indexOf("DRILL_AISLES = {");
        assertTrue("DRILL_AISLES field assignment found", start >= 0);
        int end = text.indexOf("};", start);
        assertTrue("DRILL_AISLES closing brace-semicolon found", end > start);
        String section = text.substring(start, end);

        Matcher matcher = QUOTED_ROW.matcher(section);
        List<String> rows = new ArrayList<>(ROWS);
        while (matcher.find()) {
            rows.add(matcher.group(1));
        }

        assertEquals("DRILL_AISLES row count", ROWS, rows.size());
        for (int index = 0; index < rows.size(); index++) {
            String row = rows.get(index);
            assertEquals("DRILL_AISLES row " + index + " width", WIDTH, row.length());
        }
        return String.join("\n", rows) + "\n";
    }

    // ------------------------------------------------------------------
    // Canonicalization and assertions
    // ------------------------------------------------------------------

    private static String canonical(char[][][] cells) {
        StringBuilder builder = new StringBuilder(CANONICAL_BYTES);
        for (int aisle = 0; aisle < DEPTH; aisle++) {
            int z = DEPTH - 1 - aisle;
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    builder.append(cells[x][y][z]);
                }
                builder.append('\n');
            }
        }
        return builder.toString();
    }

    private static void verifySurface(String shape, String label) throws Exception {
        byte[] bytes = shape.getBytes(StandardCharsets.UTF_8);
        assertEquals(label + " canonical UTF-8 length", CANONICAL_BYTES, bytes.length);
        assertEquals(label + " row count", ROWS, shape.length() / (WIDTH + 1));

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String actual = HexFormat.of().formatHex(digest.digest(bytes));
        if (!GOLDEN_SHA256.equals(actual)) {
            throw new AssertionError(label + " shape hash mismatch: expected " + GOLDEN_SHA256
                    + " but was " + actual);
        }
        System.out.println("LegacyShapeChecks PASS: " + label + " sha256=" + actual
                + ", " + ROWS + " rows");
    }

    private static char symbol(String name) {
        return switch (name) {
            case "gtceu:steel_frame" -> 'F';
            case "gtceu:steel_pipe_casing" -> 'P';
            case "gtceu:assembly_line_grating" -> 'G';
            case "gtceu:solid_machine_casing" -> 'C';
            case CONTROLLER -> 'S';
            // Hatch cells are casing cells in the author source shape; orientation is checked
            // separately on the physical NBT block states.
            case HEAT_HATCH, FLUID_OUTPUT -> 'C';
            case "minecraft:air" -> ' ';
            default -> throw new AssertionError("unknown block name: " + name);
        };
    }

    private static void assertPort(Map<Integer, BlockState> byPosition, int x, int y, int z,
                                   String expectedName, String expectedFacing, String label) {
        BlockState state = byPosition.get(positionKey(x, y, z));
        assertTrue(label + " present at " + x + "," + y + "," + z, state != null);
        assertEquals(label + " name", expectedName, state.name());
        assertEquals(label + " facing", expectedFacing, state.facing());
    }

    private static int positionKey(int x, int y, int z) {
        return (x * HEIGHT + y) * DEPTH + z;
    }

    private static void assertEquals(String label, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertEquals(String label, String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(label + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(String label, boolean condition) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }

    private record BlockState(String name, String facing) {}
}
