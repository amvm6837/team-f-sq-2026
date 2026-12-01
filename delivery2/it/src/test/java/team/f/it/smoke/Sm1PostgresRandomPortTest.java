package team.f.it.smoke;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * SM-1: Testcontainers funciona desde el contenedor `it` (socket de Docker montado) y publica
 * PostgreSQL en un puerto aleatorio que el test alcanza por TESTCONTAINERS_HOST_OVERRIDE.
 * Se arrancan dos PostgreSQL seguidos: sus puertos mapeados deben diferir.
 */
@Tag("smoke")
class Sm1PostgresRandomPortTest {

    private static final DockerImageName PG = DockerImageName.parse(System.getProperty("image.postgres"));

    @Test
    @DisplayName("SM-1 PostgreSQL efímero, SELECT 1 y puerto mapeado aleatorio")
    void sm1() throws Exception {
        SmokeEvidence.append("smoke-SM1.txt", "docker_api=" + DockerClientFactory.instance().getActiveApiVersion()
                + " host_override=" + System.getenv("TESTCONTAINERS_HOST_OVERRIDE"));

        int first = startQueryAndStop(1);
        int second = startQueryAndStop(2);

        assertNotEquals(5432, first, "el puerto del host no debe ser el 5432 fijo");
        assertNotEquals(first, second, "dos arranques deben recibir puertos mapeados distintos");
        SmokeEvidence.append("smoke-SM1.txt", "OK puertos distintos: " + first + " != " + second);
    }

    private int startQueryAndStop(int n) throws Exception {
        try (PostgreSQLContainer pg = new PostgreSQLContainer(PG)) {
            pg.start();
            int port = pg.getMappedPort(5432); // 5432 es el puerto INTERNO del contenedor
            try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
                 Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT 1")) {
                rs.next();
                assertEquals(1, rs.getInt(1));
            }
            assertEquals(System.getenv("TESTCONTAINERS_HOST_OVERRIDE"), pg.getHost(),
                    "el test debe alcanzar el contenedor por el host override");
            SmokeEvidence.append("smoke-SM1.txt", "arranque " + n + ": jdbc=" + pg.getJdbcUrl()
                    + " contenedor=" + pg.getContainerId().substring(0, 12) + " SELECT 1 -> 1");
            return port;
        }
    }
}
