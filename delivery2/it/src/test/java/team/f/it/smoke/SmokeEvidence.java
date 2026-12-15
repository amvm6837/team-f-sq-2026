package team.f.it.smoke;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;

/** Deja evidencia de los smoke tests en results/ (lo que se observó, no lo que se esperaba). */
final class SmokeEvidence {
    private SmokeEvidence() {}

    static Path dir() {
        return Path.of(System.getProperty("results.dir", "target/results"));
    }

    static void append(String file, String line) {
        Path dir = dir();
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file),
                    OffsetDateTime.now() + " " + line + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo escribir evidencia en " + dir, e);
        }
        System.out.println("[evidencia] " + line);
    }
}
