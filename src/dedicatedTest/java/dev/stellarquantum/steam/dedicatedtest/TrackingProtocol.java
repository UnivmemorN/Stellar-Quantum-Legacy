package dev.stellarquantum.steam.dedicatedtest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** File barriers coordinate independently launched physical client and server JVMs. */
final class TrackingProtocol {
    private TrackingProtocol() {}

    static boolean enabled(String side) {
        return ("tracking-" + side).equals(System.getProperty("sq.test.scenario"));
    }

    private static Path exchange() {
        return Path.of(System.getProperty("sq.test.exchange"));
    }

    static boolean has(String name) {
        return Files.exists(exchange().resolve(name));
    }

    static String read(String name) throws IOException {
        return Files.readString(exchange().resolve(name));
    }

    static void write(String name, String value) throws IOException {
        Files.createDirectories(exchange());
        Path temporary = exchange().resolve(name + ".tmp");
        Files.writeString(temporary, value);
        Files.move(temporary, exchange().resolve(name), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Writes an explicit pre/post observation so neither side compares against a live snapshot. */
    static void writeProperties(String name, Map<String, String> values) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            text.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        write(name, text.toString());
    }

    static Map<String, String> readProperties(String name) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : read(name).split("\n")) {
            if (line.isEmpty()) continue;
            int separator = line.indexOf('=');
            if (separator < 0) throw new IOException("Malformed observation line: " + line);
            values.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return values;
    }

    static void log(String message) throws IOException {
        System.out.println("[SQ tracking] " + message);
        Path result = Path.of(System.getProperty("sq.test.result"));
        Files.createDirectories(result.toAbsolutePath().getParent());
        Files.writeString(result, message + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static void reportFailure(String side, Throwable failure) {
        failure.printStackTrace();
        try {
            log("FAIL " + failure);
            write(side + "-fail", failure.toString());
        } catch (IOException reportingFailure) {
            failure.addSuppressed(reportingFailure);
            System.err.println("[SQ tracking] Could not persist test failure");
            reportingFailure.printStackTrace();
        }
    }

    static BlockPos position() throws IOException {
        return position("position");
    }

    private static BlockPos position(String name) throws IOException {
        String[] coordinates = read(name).split(",");
        return new BlockPos(Integer.parseInt(coordinates[0]), Integer.parseInt(coordinates[1]),
                Integer.parseInt(coordinates[2]));
    }

    /**
     * First standalone heat hatch position used by the tracking acceptance.
     *
     * <p>Derived from the protocol controller position: the block is placed twelve blocks above
     * the controller (far above the 5x5x5 steam centrifuge fixture) and two blocks inside the
     * controller's own chunk. The server and client must derive the same position, so neither
     * side trusts a separate coordinate file.</p>
     */
    static BlockPos heatInputPosition(BlockPos controller) {
        return heatHatchPosition(controller, 2);
    }

    /** Second standalone heat hatch position; non-adjacent to {@link #heatInputPosition}. */
    static BlockPos heatOutputPosition(BlockPos controller) {
        return heatHatchPosition(controller, 4);
    }

    private static BlockPos heatHatchPosition(BlockPos controller, int chunkOffset) {
        // Chunk-local offsets keep both hatches in the controller chunk for any placement origin.
        return new BlockPos((controller.getX() & ~15) + chunkOffset, controller.getY() + 12,
                (controller.getZ() & ~15) + chunkOffset);
    }

    // ------------------------------------------------------------------ producer positions

    /**
     * Origin of the producer shell inside the same chunk as the tracked centrifuge. The chunk
     * local x/z offsets 8..10 cannot overlap the 5x5x5 centrifuge at local 0..5; the shell grows
     * upwards from three blocks below the controller, so it stays clear of the standalone heat
     * hatches at controller.y + 12.
     */
    static BlockPos producerOrigin(BlockPos controller) {
        return new BlockPos((controller.getX() & ~15) + 8, controller.getY() - 3,
                (controller.getZ() & ~15) + 8);
    }

    static BlockPos producerController(BlockPos controller) {
        return producerOrigin(controller).offset(1, 1, 2);
    }

    static BlockPos producerOutputHatch(BlockPos controller) {
        return producerOrigin(controller).offset(1, 3, 1);
    }

    static BlockPos producerFuelBus(BlockPos controller) {
        return producerOrigin(controller).offset(0, 0, 0);
    }

    /** A roof casing block removed to unform the producer before the client compares. */
    static BlockPos producerUnformBlock(BlockPos controller) {
        return producerOrigin(controller).offset(0, 3, 0);
    }

    static List<BlockPos> producerPositions(BlockPos controller) {
        return List.of(producerController(controller), producerOutputHatch(controller),
                producerFuelBus(controller));
    }
}
