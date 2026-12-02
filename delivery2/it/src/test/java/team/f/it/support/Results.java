package team.f.it.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Carpeta de evidencia de una corrida: {@code results/<suite>/<run.id>/}. Todo lo que el arnés o
 * los tests observan (logs de contenedores, veredictos, mediciones) se escribe aquí: nada se
 * reporta sin un archivo que lo respalde (regla 2 de delivery2/CLAUDE.md).
 */
public final class Results {

    private static final String SUITE = prop("suite", "adhoc");
    private static final String RUN = prop("run.id",
            OffsetDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
    private static final String EXPERIMENT = prop("experiment", "");

    private Results() {}

    public static Path root() {
        return Path.of(System.getProperty("results.dir", "target/results"));
    }

    /** {@code results/<suite>/<run>[-<experimento>]/} */
    public static Path runDir() {
        Path p = root().resolve(SUITE).resolve(EXPERIMENT.isEmpty() ? RUN : RUN + "-" + EXPERIMENT);
        try {
            Files.createDirectories(p);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo crear " + p, e);
        }
        return p;
    }

    public static String experiment() {
        return EXPERIMENT;
    }

    /** Añade una línea con marca de tiempo a un archivo de la corrida y la repite en consola. */
    public static synchronized void log(String file, String line) {
        appendRaw(file, OffsetDateTime.now() + " " + line + System.lineSeparator());
        System.out.println("[evidencia] " + line);
    }

    /** Añade texto tal cual (logs de contenedores). Nunca lanza: la evidencia auxiliar no tumba un test. */
    public static void appendRaw(String file, String text) {
        try {
            Files.writeString(runDir().resolve(file), text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // auxiliar
        }
    }

    private static String prop(String k, String def) {
        String v = System.getProperty(k);
        return v == null || v.isBlank() ? def : v.trim();
    }
}
