package team.f.it.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.images.builder.ImageFromDockerfile;

/**
 * Imagen de Keycloak bajo prueba (REQ-00, decisión D-1): se construye con el Dockerfile oficial
 * de {@code keycloak/quarkus/container} a partir del tar de la distribución compilada desde la
 * copia local (volumen kc-build, ver docker/kc-dist/build-dist.sh). Se construye una sola vez
 * con nombre fijo y se reutiliza entre corridas (no se borra al salir la JVM).
 *
 * <p>Ajustes al contexto de build, hechos en memoria (no se edita ../keycloak):
 * <ul>
 *   <li>Fin de línea LF en Dockerfile y {@code ubi-null.sh}: la copia de Windows los tiene en
 *       CRLF ({@code core.autocrlf=true}) y bash falla con {@code $'\r'}.</li>
 *   <li>{@code FROM ubi9} y {@code FROM ubi9-micro} sin tag (= latest) se fijan a tag + digest.</li>
 * </ul>
 */
public final class KeycloakImage {

    public static final String NAME = "team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58";
    public static final String DIST_TAR = "keycloak-999.0.0-SNAPSHOT.tar.gz";

    static final String UBI9 =
            "registry.access.redhat.com/ubi9:9.9-1796086884@sha256:d23de56b875028e6e557a45a635792feecae22f74fe7794dba41198cae0cc16b";
    static final String UBI9_MICRO =
            "registry.access.redhat.com/ubi9-micro:9.9-1794478307@sha256:dbd325b96bcd432dd42816d31412bdf1dc0fb973b79ed310344bc23c76c068db";

    private static final Path CONTEXT = Path.of(System.getProperty("kc.container.dir", "/workspace/keycloak/quarkus/container"));
    private static final Path DIST = Path.of(System.getProperty("kc.dist.dir", "/build/out")).resolve(DIST_TAR);

    private KeycloakImage() {}

    public static boolean exists() {
        try {
            DockerClientFactory.instance().client().inspectImageCmd(NAME).exec();
            return true;
        } catch (com.github.dockerjava.api.exception.NotFoundException e) {
            return false;
        }
    }

    /** Devuelve el nombre de la imagen, construyéndola si no existe todavía. */
    public static synchronized String ensureBuilt() {
        if (exists()) {
            return NAME;
        }
        if (!Files.isRegularFile(DIST)) {
            throw new IllegalStateException("No existe la distribución " + DIST
                    + ". Ejecutar antes: bash scripts/req00-build-dist.sh");
        }
        String dockerfile = lf(CONTEXT.resolve("Dockerfile"));
        String pinned = dockerfile
                .replace("FROM registry.access.redhat.com/ubi9 AS ubi-micro-build", "FROM " + UBI9 + " AS ubi-micro-build")
                .replace("FROM registry.access.redhat.com/ubi9-micro\n", "FROM " + UBI9_MICRO + "\n");
        long froms = pinned.lines().filter(l -> l.startsWith("FROM ")).count();
        long pinnedFroms = pinned.lines().filter(l -> l.startsWith("FROM ") && l.contains("@sha256:")).count();
        if (froms != 2 || pinnedFroms != 2) {
            throw new IllegalStateException("El Dockerfile oficial cambió: no se pudieron fijar las imágenes base\n" + pinned);
        }
        new ImageFromDockerfile(NAME, false)
                .withFileFromString("Dockerfile", pinned)
                .withFileFromString("ubi-null.sh", lf(CONTEXT.resolve("ubi-null.sh")))
                .withFileFromPath(DIST_TAR, DIST)
                .withBuildArg("KEYCLOAK_DIST", DIST_TAR)
                .get();
        return NAME;
    }

    /** ID y tamaño de la imagen, para el registro de versiones. */
    public static List<String> describe() {
        var img = DockerClientFactory.instance().client().inspectImageCmd(NAME).exec();
        return List.of("imagen=" + NAME, "id=" + img.getId(), "tamano_bytes=" + img.getSize(),
                "creada=" + img.getCreated(), "base_build=" + UBI9, "base_runtime=" + UBI9_MICRO);
    }

    private static String lf(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer " + p, e);
        }
    }
}
