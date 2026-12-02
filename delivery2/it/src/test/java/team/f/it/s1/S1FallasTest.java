package team.f.it.s1;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import team.f.it.support.Db;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.KcAdmin.Resp;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * S1 · Fallas en K1 (cláusula K1-12): la BD no responde (D13), la conexión se corta o la BD está
 * caída (D14). Las fallas se inyectan con Toxiproxy, que está entre Keycloak y PostgreSQL; el
 * oráculo JDBC va directo a PostgreSQL y no se ve afectado.
 *
 * <p>Entorno <b>propio</b> ({@link Env#isolated}): una falla puede dejar conexiones rotas en el pool
 * de Keycloak, y no debe contaminar a {@link S1KeycloakPostgresTest}. D13 ("no responde") es el
 * último test de la clase, porque es el que más probablemente deja el pool inservible
 * (lab: "B4 must be the last test of the file"). Logs de Keycloak: {@code keycloak-s1-fallas.log}.
 */
@Tag("s1")
@ExtendWith(Verdicts.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class S1FallasTest {

    /** K1-12: tiempo máximo para que la Admin REST responda un 5xx con K1 en falla ([Equipo]). */
    static final Duration LIMIT = Duration.ofSeconds(30);
    /** El cliente espera un poco más que el límite, para distinguir "lento" de "colgado". */
    static final Duration CLIENT_TIMEOUT = Duration.ofSeconds(35);
    static final Duration RECOVERY = Duration.ofSeconds(90);

    private static Env env;
    private static KcAdmin kc;
    private static Db db;
    private String realm;

    @BeforeAll
    static void env() {
        env = Env.isolated("s1-fallas");
        kc = new KcAdmin(env.kcUrl());
        db = env.db();
    }

    @AfterAll
    static void close() {
        if (env != null) env.close();
    }

    @BeforeEach
    void realm() {
        env.resetFaults();
        realm = "f-" + UUID.randomUUID().toString().substring(0, 8);
        kc.createRealm(realm);
    }

    @AfterEach
    void cleanup() {
        env.resetFaults();
        try {
            kc.deleteRealm(realm);
        } catch (RuntimeException e) {
            Results.log("s1-observado.txt", "no se pudo borrar el realm " + realm + " tras la falla: " + e.getMessage());
        }
    }

    @Order(1)
    @ParameterizedTest(name = "D14 [{0}]")
    @ValueSource(strings = {"reset_peer", "bd_caida"})
    @DisplayName("D14 falla: conexión cortada (reset_peer) o BD caída (proxy deshabilitado) → 5xx en ≤ 30 s y sin filas parciales")
    void d14(String mode) throws Exception {
        String name = "d14-" + mode.replace('_', '-');
        Resp r = withFault(mode, name);
        Recovery rec = recover();
        assertAll(
                () -> assertTrue(r.status() >= 500 && r.status() <= 599, "K1-12: se esperaba 5xx, observado " + r),
                () -> assertTrue(r.ms() <= LIMIT.toMillis(), "K1-12: respuesta en ≤ " + LIMIT.toSeconds() + " s, observado " + r.ms() + " ms"),
                () -> assertTrue(rec.ok, "K1-12: el servicio vuelve tras quitar la falla (" + rec + ")"),
                () -> assertNoPartialRows(name));
    }

    @Test
    @Order(2)
    @DisplayName("D13 falla: la BD no responde (toxic timeout) → 5xx en ≤ 30 s; al quitarla vuelve y sin filas parciales")
    void d13() throws Exception {
        String name = "d13";
        Resp r = withFault("timeout", name);
        Recovery rec = recover();
        assertAll(
                () -> assertTrue(r.status() >= 500 && r.status() <= 599, "K1-12: se esperaba 5xx, observado " + r),
                () -> assertTrue(r.ms() <= LIMIT.toMillis(), "K1-12: respuesta en ≤ " + LIMIT.toSeconds() + " s, observado " + r.ms() + " ms"),
                () -> assertTrue(rec.ok, "K1-12: el servicio vuelve tras quitar la falla (" + rec + ")"),
                () -> assertNoPartialRows(name));
    }

    /** Inyecta la falla en el proxy de K1, hace el alta y devuelve lo observado por el cliente. */
    private Resp withFault(String mode, String name) throws Exception {
        kc.freshToken(); // antes de la falla: emitir el token también usa la BD
        switch (mode) {
            case "reset_peer" -> env.pgProxy().toxics().resetPeer("d14-reset", ToxicDirection.UPSTREAM, 0);
            case "bd_caida" -> env.pgProxy().disable();
            case "timeout" -> env.pgProxy().toxics().timeout("d13-timeout", ToxicDirection.UPSTREAM, 0);
            default -> throw new IllegalArgumentException(mode);
        }
        Resp r = kc.send("POST", "/admin/realms/" + realm + "/organizations",
                KcAdmin.obj().put("name", name).put("alias", name), "application/json", CLIENT_TIMEOUT);
        Results.log("s1-observado.txt", (mode.equals("timeout") ? "D13" : "D14 [" + mode + "]") + " con falla en K1 ("
                + (env.k1ViaToxiproxy() ? "Toxiproxy" : "K1 DIRECTO, E1.7: la falla no llega") + "): POST " + r);
        env.resetFaults();
        return r;
    }

    private record Recovery(boolean ok, long ms, String last) {}

    /** Tras quitar la falla, reintenta un GET hasta que Keycloak vuelva a responder 200. */
    private Recovery recover() throws InterruptedException {
        long t0 = System.nanoTime();
        String last = "";
        while (System.nanoTime() - t0 < RECOVERY.toNanos()) {
            try {
                kc.freshToken();
                Resp g = kc.send("GET", "/admin/realms/" + realm + "/organizations", null, null, Duration.ofSeconds(10));
                last = g.toString();
                if (g.status() == 200) {
                    Recovery rec = new Recovery(true, (System.nanoTime() - t0) / 1_000_000, last);
                    Results.log("s1-observado.txt", "  recuperación tras quitar la falla: " + rec);
                    return rec;
                }
            } catch (RuntimeException e) {
                last = e.getMessage();
            }
            Thread.sleep(2000);
        }
        Recovery rec = new Recovery(false, RECOVERY.toMillis(), last);
        Results.log("s1-observado.txt", "  NO se recuperó en " + RECOVERY.toSeconds() + " s: " + rec);
        return rec;
    }

    /** K1-12: ni la organización a medias ni restos (ORG sin grupo, grupo de organización sin ORG). */
    private void assertNoPartialRows(String name) {
        long orgRows = db.count("SELECT count(*) FROM org WHERE realm_id = ? AND name = ?", realm, name);
        long orgWithoutGroup = db.count("SELECT count(*) FROM org o LEFT JOIN keycloak_group g ON g.id = o.group_id "
                + "WHERE o.realm_id = ? AND g.id IS NULL", realm);
        long groupWithoutOrg = db.count("SELECT count(*) FROM keycloak_group g WHERE g.realm_id = ? AND g.type = 1 "
                + "AND (g.parent_group IS NULL OR g.parent_group = ' ') AND NOT EXISTS (SELECT 1 FROM org o WHERE o.group_id = g.id)", realm);
        Results.log("s1-observado.txt", "  oráculo tras la falla: filas '" + name + "'=" + orgRows + ", ORG sin grupo="
                + orgWithoutGroup + ", grupos de organización sin ORG=" + groupWithoutOrg);
        assertEquals(0, orgRows, "K1-12: la organización no debe quedar creada tras un 5xx");
        assertEquals(0, orgWithoutGroup, "K1-12: ninguna ORG sin su grupo");
        assertEquals(0, groupWithoutOrg, "K1-12: ningún grupo de organización huérfano");
    }
}
