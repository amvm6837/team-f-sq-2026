package team.f.it.req00;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import team.f.it.support.KeycloakImage;

/**
 * REQ-00 · Arranque de prueba de la imagen local (no es un caso de la tabla de diseño): la imagen
 * construida desde la copia local llega a "ready" contra un PostgreSQL efímero y la feature
 * Organizations responde. Oráculo doble: la respuesta HTTP de Keycloak y, al otro lado del
 * conector, el esquema y la fila del realm en PostgreSQL leídos por una conexión JDBC propia.
 */
@Tag("req00")
class Req00KeycloakImageTest {

    private static final DockerImageName PG = DockerImageName.parse(System.getProperty("image.postgres"));
    private static final Path RESULTS = Path.of(System.getProperty("results.dir", "target/results"));
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final String ADMIN = "admin";
    private static final String ADMIN_PW = "admin-test-only";
    private static final String REALM = "req00";

    @Test
    @DisplayName("REQ-00 imagen local arranca con PostgreSQL y responde /admin/realms/{realm}/organizations")
    void imageStartsAndOrganizationsResponds() throws Exception {
        long t0 = System.nanoTime();
        boolean existed = KeycloakImage.exists();
        String image = KeycloakImage.ensureBuilt();
        long buildMs = (System.nanoTime() - t0) / 1_000_000;

        List<String> report = new ArrayList<>();
        report.add("# Imagen de Keycloak bajo prueba (REQ-00). Generado por Req00KeycloakImageTest " + OffsetDateTime.now());
        report.addAll(KeycloakImage.describe());
        report.add("construida_en_esta_corrida=" + !existed + " (ms=" + buildMs + ")");
        report.add("distribucion=/build/out/" + KeycloakImage.DIST_TAR + " (sha256 en results/req-00/build-dist.log)");
        report.add("huella_fuentes_D1=bb37ff478ad2709970b7800ac739e1c545aba231711b1336f4b6094cb89cbac8 (delivery1/results/huella-fuentes.txt)");
        report.add("commit_upstream=d22c7c587818ecf3517c349e9efa199b24623bbe");

        Path kcLog = RESULTS.resolve("req-00/arranque-keycloak.log");
        Files.createDirectories(kcLog.getParent());
        Files.deleteIfExists(kcLog);

        try (Network net = Network.newNetwork();
             PostgreSQLContainer pg = new PostgreSQLContainer(PG)
                     .withNetwork(net).withNetworkAliases("postgres").withDatabaseName("keycloak");
             GenericContainer<?> kc = new GenericContainer<>(DockerImageName.parse(image))
                     .withNetwork(net)
                     .withEnv("KC_DB", "postgres")
                     // Dirección INTERNA de la red Docker (alias), no del host.
                     .withEnv("KC_DB_URL", "jdbc:postgresql://postgres:5432/keycloak")
                     .withEnv("KC_DB_USERNAME", "test")
                     .withEnv("KC_DB_PASSWORD", "test")
                     .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
                     .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PW)
                     .withEnv("KC_HEALTH_ENABLED", "true")
                     .withEnv("KC_HTTP_ENABLED", "true")
                     .withEnv("KC_HOSTNAME_STRICT", "false")
                     .withCommand("start")
                     .withExposedPorts(8080, 9000)
                     .withLogConsumer(f -> append(kcLog, f.getUtf8String()))
                     .waitingFor(Wait.forHttp("/health/ready").forPort(9000).forStatusCode(200)
                             .withStartupTimeout(Duration.ofMinutes(5)))) {
            pg.start();
            long s0 = System.nanoTime();
            kc.start();
            report.add("arranque_hasta_ready_ms=" + (System.nanoTime() - s0) / 1_000_000);

            String base = "http://" + kc.getHost() + ":" + kc.getMappedPort(8080);
            String token = token(base);

            JsonNode info = getJson(base + "/admin/serverinfo", token, 200);
            String version = info.path("systemInfo").path("version").asText();
            report.add("serverinfo.systemInfo.version=" + version);
            report.add("serverinfo.systemInfo.javaVersion=" + info.path("systemInfo").path("javaVersion").asText());
            String orgFeature = "?";
            for (JsonNode f : info.path("features")) {
                if ("ORGANIZATION".equals(f.path("name").asText())) {
                    orgFeature = "enabled=" + f.path("enabled").asText() + " type=" + f.path("type").asText();
                }
            }
            report.add("serverinfo.features.ORGANIZATION=" + orgFeature);
            assertEquals("999.0.0-SNAPSHOT", version, "la imagen debe ser la distribución local");

            HttpResponse<String> created = send(HttpRequest.newBuilder(URI.create(base + "/admin/realms"))
                    .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"realm\":\"" + REALM + "\",\"enabled\":true,\"organizationsEnabled\":true}")).build());
            assertEquals(201, created.statusCode(), "crear realm: " + created.body());

            HttpResponse<String> orgs = send(HttpRequest.newBuilder(URI.create(base + "/admin/realms/" + REALM + "/organizations"))
                    .header("Authorization", "Bearer " + token).GET().build());
            report.add("GET /admin/realms/" + REALM + "/organizations -> " + orgs.statusCode() + " " + orgs.body());
            assertEquals(200, orgs.statusCode());
            assertTrue(JSON.readTree(orgs.body()).isArray() && JSON.readTree(orgs.body()).isEmpty(), orgs.body());

            // Oráculo al otro lado del conector K1: conexión JDBC propia del test.
            try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword())) {
                int tables = count(c, "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' "
                        + "AND table_name IN ('org','org_domain','org_invitation')");
                // organizationsEnabled se guarda como atributo del realm (RealmAttributes.ORGANIZATIONS_ENABLED).
                int realmRow = count(c, "SELECT count(*) FROM realm r JOIN realm_attribute a ON a.realm_id = r.id "
                        + "WHERE r.name = ? AND a.name = 'organizationsEnabled' AND a.value = 'true'", REALM);
                report.add("jdbc: tablas org/org_domain/org_invitation=" + tables + ", fila realm '" + REALM
                        + "' con organizations_enabled=" + realmRow);
                assertEquals(3, tables);
                assertEquals(1, realmRow);
            }
            report.add("resultado=OK");
        } finally {
            Files.write(RESULTS.resolve("imagen-keycloak.txt"), report, StandardCharsets.UTF_8);
        }
    }

    private static String token(String base) throws Exception {
        String form = "grant_type=password&client_id=admin-cli&username=" + ADMIN + "&password="
                + URLEncoder.encode(ADMIN_PW, StandardCharsets.UTF_8);
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(base + "/realms/master/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build());
        assertEquals(200, r.statusCode(), "token: " + r.body());
        return JSON.readTree(r.body()).path("access_token").asText();
    }

    private static JsonNode getJson(String url, String token, int expected) throws Exception {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(url)).header("Authorization", "Bearer " + token).GET().build());
        assertEquals(expected, r.statusCode(), url + ": " + r.body());
        return JSON.readTree(r.body());
    }

    private static HttpResponse<String> send(HttpRequest req) throws Exception {
        return HTTP.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private static int count(Connection c, String sql, String... params) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setString(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void append(Path p, String s) {
        try {
            Files.writeString(p, s, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            // el log del contenedor es evidencia auxiliar; no debe tumbar el test
        }
    }
}
