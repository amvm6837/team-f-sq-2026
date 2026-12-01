package team.f.it.smoke;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * SM-2: red propia creada por el test. Un segundo contenedor (cliente psql, papel que luego hará
 * Keycloak) alcanza PostgreSQL por alias de red (`postgres:5432`, dirección INTERNA de la red
 * Docker), y el test alcanza el mismo PostgreSQL desde fuera por host override + puerto mapeado.
 * El cliente escribe una fila; el test la lee por su propia conexión (camino independiente).
 */
@Tag("smoke")
class Sm2NetworkAliasTest {

    private static final DockerImageName PG = DockerImageName.parse(System.getProperty("image.postgres"));

    @Test
    @DisplayName("SM-2 Red propia: contenedor->postgres por alias y test->postgres por puerto mapeado")
    void sm2() throws Exception {
        try (Network net = Network.newNetwork();
             PostgreSQLContainer pg = new PostgreSQLContainer(PG)
                     .withNetwork(net).withNetworkAliases("postgres")) {
            pg.start();
            try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
                 Statement s = c.createStatement()) {
                s.execute("CREATE TABLE sm2(origen text)");
            }

            String sql = "INSERT INTO sm2 VALUES ('desde-red-interna:' || inet_client_addr())";
            try (GenericContainer<?> client = new GenericContainer<>(PG)
                    .withNetwork(net)
                    .withEnv("PGPASSWORD", pg.getPassword())
                    .withCommand("psql", "-h", "postgres", "-p", "5432", "-U", pg.getUsername(),
                            "-d", pg.getDatabaseName(), "-v", "ON_ERROR_STOP=1", "-c", sql)
                    .withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(Duration.ofSeconds(60)))) {
                client.start(); // lanza excepción si psql sale con código != 0
                SmokeEvidence.append("smoke-SM2.txt", "cliente en red " + net.getId().substring(0, 12)
                        + " -> postgres:5432 (alias) salida=" + client.getLogs().strip());
            }

            try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
                 Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT origen FROM sm2")) {
                assertTrue(rs.next(), "la fila escrita por el contenedor vecino debe existir");
                String origen = rs.getString(1);
                assertTrue(origen.startsWith("desde-red-interna:"), origen);
                assertFalse(rs.next());
                SmokeEvidence.append("smoke-SM2.txt", "test -> " + pg.getHost() + ":" + pg.getMappedPort(5432)
                        + " leyó fila: " + origen);
            }
        }
    }
}
