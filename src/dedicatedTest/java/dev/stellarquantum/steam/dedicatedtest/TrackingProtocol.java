package dev.stellarquantum.steam.dedicatedtest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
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
}
