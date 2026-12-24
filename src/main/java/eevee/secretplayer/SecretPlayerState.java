
package eevee.secretplayer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SecretPlayerState {
    private SecretPlayerState() {
    }

    public static final Set<UUID> HIDDEN =
            ConcurrentHashMap.newKeySet();

    private static Path getFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("secretplayer-hidden.txt");
    }

    /**
     * Tolerant parse: each non-empty line is read as a UUID; invalid lines are
     * skipped. The result is a NEW set — the live HIDDEN set is untouched.
     */
    private static Set<UUID> readHidden(Path file) throws IOException {
        Set<UUID> parsed = new HashSet<>();
        for (String line :
                Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                parsed.add(UUID.fromString(trimmed));
            } catch (IllegalArgumentException ignored) {
                // Ignore invalid UUID lines.
            }
        }
        return parsed;
    }

    public static void load(MinecraftServer server) {
        Path file = getFile(server);

        if (!Files.exists(file)) {
            return;
        }

        try {
            // Two-stage: validate the whole file into a temporary set before
            // replacing the live state. On failure, the previous state (and
            // file) is preserved.
            Set<UUID> parsed = readHidden(file);
            HIDDEN.clear();
            HIDDEN.addAll(parsed);

            System.out.println(
                    "[SecretPlayer] Loaded " + HIDDEN.size()
                            + " hidden player UUID(s)."
            );
        } catch (IOException e) {
            System.err.println(
                    "[SecretPlayer] Could not load hidden players; "
                            + "keeping previous state."
            );
            e.printStackTrace();
        }
    }

    /**
     * Safe reload: reads and validates the entire file into a temporary set
     * before touching the live state. On read failure the previous in-memory
     * state and file are preserved and -1 is returned. On success the live
     * set is replaced and the file is normalized (saved back); the new count
     * is returned.
     */
    public static int reload(MinecraftServer server) {
        Path file = getFile(server);

        try {
            Set<UUID> parsed = Files.exists(file)
                    ? readHidden(file)
                    : new HashSet<>();

            HIDDEN.clear();
            HIDDEN.addAll(parsed);
            save(server);
            return parsed.size();
        } catch (IOException e) {
            System.err.println(
                    "[SecretPlayer] Reload failed; keeping previous state."
            );
            e.printStackTrace();
            return -1;
        }
    }

    public static void appendAudit(
            MinecraftServer server,
            String actor,
            String action,
            String target
    ) {
        Path file = server.getWorldPath(LevelResource.ROOT)
                .resolve("secretplayer-audit.txt");

        String line = Instant.now()
                .truncatedTo(ChronoUnit.SECONDS)
                + " | actor=" + actor
                + " | action=" + action
                + " | target=" + target + System.lineSeparator();

        try {
            Files.createDirectories(file.getParent());
            Files.writeString(
                    file,
                    line,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            System.err.println(
                    "[SecretPlayer] Could not write audit log."
            );
            e.printStackTrace();
        }
    }

    public static synchronized void save(MinecraftServer server) {
        Path file = getFile(server);
        Path temp = file.resolveSibling(
                file.getFileName().toString() + ".tmp"
        );

        try {
            Files.createDirectories(file.getParent());

            List<String> lines = HIDDEN.stream()
                    .map(UUID::toString)
                    .sorted()
                    .toList();

            Files.write(temp, lines, StandardCharsets.UTF_8);

            try {
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(
                        temp,
                        file,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }
        } catch (IOException e) {
            System.err.println(
                    "[SecretPlayer] Could not save hidden players."
            );
            e.printStackTrace();
        }
    }
}
