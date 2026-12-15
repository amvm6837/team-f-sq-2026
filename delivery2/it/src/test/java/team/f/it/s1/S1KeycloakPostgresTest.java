package team.f.it.s1;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import team.f.it.support.Db;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.KcAdmin.Resp;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * S1 · Keycloak ↔ PostgreSQL por K1 (JDBC/JPA + Liquibase). Equivale al Experimento 1 del lab.
 *
 * <p>Driver: cliente HTTP del test sobre la Admin REST (hace el papel de la Admin UI, aún no
 * integrada). Oráculo: {@link Db}, conexión JDBC propia del test, al otro lado del conector.
 * Contrato: {@code evidence/contratos-REQ-03.md} §2 (K1-##). Casos: {@code evidence/diseno-casos-REQ-04.md}.
 *
 * <p>Aislamiento: un realm nuevo por test ({@code <id>-<aleatorio>}, con {@code id = nombre}); los
 * oráculos filtran por {@code REALM_ID}; el realm se borra al terminar. Las fallas de K1 (D13, D14)
 * están en {@link S1FallasTest}, con su propio entorno.
 */
@Tag("s1")
@ExtendWith(Verdicts.class)
class S1KeycloakPostgresTest {

    private static Env env;
    private static KcAdmin kc;
    private static Db db;
    private String realm;

    @BeforeAll
    static void env() {
        env = Env.shared();
        kc = new KcAdmin(env.kcUrl());
        db = env.db();
    }

    @BeforeEach
    void realm(TestInfo info) {
        env.resetFaults();
        String id = info.getDisplayName().split(" ")[0].toLowerCase();
        realm = id + "-" + UUID.randomUUID().toString().substring(0, 8);
        kc.createRealm(realm);
    }

    @AfterEach
    void cleanup() {
        kc.deleteRealm(realm);
    }

    // ---------------------------------------------------------------- conectividad

    @Test
    @DisplayName("D1 conectividad: Keycloak migró el esquema de Organizations en la BD efímera")
    void d1() {
        long tables = db.count("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' "
                + "AND table_name IN ('org', 'org_domain', 'org_invitation')");
        String nullable = db.str("SELECT is_nullable FROM information_schema.columns WHERE table_schema = 'public' "
                + "AND table_name = 'user_group_membership' AND column_name = 'membership_type'");
        Results.log("s1-observado.txt", "D1 tablas org/org_domain/org_invitation=" + tables + ", membership_type is_nullable=" + nullable);
        assertAll(
                () -> assertEquals(3, tables, "K1-01: deben existir org, org_domain y org_invitation"),
                () -> assertEquals("NO", nullable, "K1-01: user_group_membership.membership_type NOT NULL"));
    }

    // ---------------------------------------------------------------- interfaz

    @Test
    @DisplayName("D2 interfaz: crear sin alias deja ALIAS=NAME, ENABLED y un grupo interno de tipo organización")
    void d2() {
        Resp r = createOrg(KcAdmin.obj().put("name", "acme-d2"));
        Results.log("s1-observado.txt", "D2 POST " + r);
        assertEquals(201, r.status(), "K2-04: " + r);
        String id = idFromLocation(r);
        List<Map<String, Object>> rows = db.rows("SELECT id, name, alias, enabled, realm_id, group_id FROM org WHERE realm_id = ?", realm);
        assertEquals(1, rows.size(), "K1-02: exactamente 1 fila en ORG para el realm");
        Map<String, Object> row = rows.get(0);
        long groupType = db.count("SELECT count(*) FROM keycloak_group WHERE id = ? AND type = 1", row.get("group_id"));
        Results.log("s1-observado.txt", "D2 fila ORG " + row + ", grupo interno tipo 1: " + groupType);
        assertAll(
                () -> assertEquals(id, row.get("id"), "el id de Location es el de la fila"),
                () -> assertEquals("acme-d2", row.get("alias"), "K1-03: alias por defecto = nombre"),
                () -> assertEquals(Boolean.TRUE, row.get("enabled"), "K1-02: ENABLED"),
                () -> assertEquals(1, groupType, "K1-02: GROUP_ID apunta a un grupo interno (KEYCLOAK_GROUP.TYPE = 1)"));
    }

    // ---------------------------------------------------------------- datos y límites

    @Test
    @DisplayName("D3 límite: nombre de 255 caracteres cruza K2→K1 y se almacena íntegro")
    void d3() {
        String name = "a".repeat(255);
        Resp r = createOrg(KcAdmin.obj().put("name", name).put("alias", "d3"));
        Results.log("s1-observado.txt", "D3 POST nombre(255) " + r);
        assertEquals(201, r.status(), "K1-04: " + r);
        assertEquals(name, db.str("SELECT name FROM org WHERE realm_id = ? AND alias = 'd3'", realm), "K1-04: almacenado íntegro");
    }

    @Test
    @DisplayName("D4 límite: nombre de 256 caracteres se rechaza con 400 y sin filas nuevas")
    void d4() {
        assertRejectedWithoutRows("D4", KcAdmin.obj().put("name", "a".repeat(256)).put("alias", "d4"));
    }

    @Test
    @DisplayName("D5 datos: texto no ASCII ida y vuelta API→BD→API sin pérdida")
    void d5() {
        String name = "Organización Ñandú ✓";
        String desc = "Descripción — prueba ✓ ü 日本 😀";
        Resp r = createOrg(KcAdmin.obj().put("name", name).put("alias", "nandu-d5").put("description", desc));
        assertEquals(201, r.status(), "crear: " + r);
        String id = idFromLocation(r);
        JsonNode api = kc.get(orgs() + "/" + id).json();
        Map<String, Object> bd = db.rows("SELECT name, description FROM org WHERE id = ?", id).get(0);
        Results.log("s1-observado.txt", "D5 enviado=" + name + " | " + desc + " ; API=" + api.path("name").asText() + " | "
                + api.path("description").asText() + " ; BD=" + bd.get("name") + " | " + bd.get("description"));
        assertAll(
                () -> assertEquals(name, bd.get("name"), "K1-09: nombre en BD"),
                () -> assertEquals(desc, bd.get("description"), "K1-09: descripción en BD"),
                () -> assertEquals(name, api.path("name").asText(), "K1-09: nombre devuelto por GET"),
                () -> assertEquals(desc, api.path("description").asText(), "K1-09: descripción devuelta por GET"));
    }

    @Test
    @DisplayName("D6 interfaz: nombre con espacio y sin alias se rechaza con 400 (el alias heredado es inválido)")
    void d6() {
        long before = orgCount();
        Resp r = createOrg(KcAdmin.obj().put("name", "Acme Corp"));
        Results.log("s1-observado.txt", "D6 POST " + r);
        assertAll(
                () -> assertEquals(400, r.status(), "K1-03/K2-05: " + r),
                () -> assertNotNull(r.errorMessage(), "K2-14: cuerpo {errorMessage}"),
                () -> assertEquals(before, orgCount(), "K1-03: sin filas nuevas"));
    }

    @Test
    @DisplayName("D7 límite: description de 4000 se guarda íntegra y la de 4001 se rechaza con 400 sin filas")
    void d7() {
        Resp ok = createOrg(KcAdmin.obj().put("name", "d7a").put("alias", "d7a").put("description", "d".repeat(4000)));
        Results.log("s1-observado.txt", "D7 description(4000) " + ok);
        assertEquals(201, ok.status(), "K1-04: " + ok);
        assertEquals(4000, db.count("SELECT char_length(description) FROM org WHERE realm_id = ? AND alias = 'd7a'", realm));
        assertRejectedWithoutRows("D7", KcAdmin.obj().put("name", "d7b").put("alias", "d7b").put("description", "d".repeat(4001)));
    }

    @Test
    @DisplayName("D8 límite: redirectUrl de 2048 se guarda íntegra y la de 2049 se rechaza con 400 sin filas")
    void d8() {
        String prefix = "https://acme.test/";
        Resp ok = createOrg(KcAdmin.obj().put("name", "d8a").put("alias", "d8a").put("redirectUrl", prefix + "p".repeat(2048 - prefix.length())));
        Results.log("s1-observado.txt", "D8 redirectUrl(2048) " + ok);
        assertEquals(201, ok.status(), "K1-04: " + ok);
        assertEquals(2048, db.count("SELECT char_length(redirect_url) FROM org WHERE realm_id = ? AND alias = 'd8a'", realm));
        assertRejectedWithoutRows("D8", KcAdmin.obj().put("name", "d8b").put("alias", "d8b")
                .put("redirectUrl", prefix + "p".repeat(2049 - prefix.length())));
    }

    @Test
    @DisplayName("D9 límite: alias de 255 se guarda íntegro y el de 256 se rechaza con 400 sin filas")
    void d9() {
        Resp ok = createOrg(KcAdmin.obj().put("name", "d9a").put("alias", "b".repeat(255)));
        Results.log("s1-observado.txt", "D9 alias(255) " + ok);
        assertEquals(201, ok.status(), "K1-04: " + ok);
        assertEquals(255, db.count("SELECT char_length(alias) FROM org WHERE realm_id = ? AND name = 'd9a'", realm));
        assertRejectedWithoutRows("D9", KcAdmin.obj().put("name", "d9b").put("alias", "b".repeat(256)));
    }

    @Test
    @DisplayName("D10 datos: un dominio no se comparte entre organizaciones (regla que el esquema no impone)")
    void d10() {
        Resp a = createOrg(KcAdmin.obj().put("name", "d10-a").put("alias", "d10-a").set("domains", domains("d10.test")));
        assertEquals(201, a.status(), "org A: " + a);
        String idA = idFromLocation(a);
        Resp b = createOrg(KcAdmin.obj().put("name", "d10-b").put("alias", "d10-b").set("domains", domains("d10.test")));
        List<Map<String, Object>> owners = db.rows("SELECT d.org_id FROM org_domain d JOIN org o ON o.id = d.org_id "
                + "WHERE o.realm_id = ? AND d.name = 'd10.test'", realm);
        long orgB = db.count("SELECT count(*) FROM org WHERE realm_id = ? AND name = 'd10-b'", realm);
        Results.log("s1-observado.txt", "D10 POST org B " + b + "; dueños de d10.test en ORG_DOMAIN=" + owners
                + "; filas ORG de B (observación, fuera del contrato)=" + orgB);
        assertAll(
                () -> assertEquals(400, b.status(), "K1-08: " + b),
                () -> assertEquals(List.of(Map.of("org_id", idA)), owners, "K1-08: d10.test sigue siendo solo de A"));
    }

    // ---------------------------------------------------------------- manejo de error y concurrencia

    @Test
    @DisplayName("D11 error: segundo alta con el mismo nombre responde 409 y queda 1 fila")
    void d11() {
        Resp first = createOrg(KcAdmin.obj().put("name", "dup-d11").put("alias", "dup-d11"));
        Resp second = createOrg(KcAdmin.obj().put("name", "dup-d11").put("alias", "dup-d11-otro"));
        long rows = db.count("SELECT count(*) FROM org WHERE realm_id = ? AND name = 'dup-d11'", realm);
        Results.log("s1-observado.txt", "D11 1.º " + first + " | 2.º " + second + " | filas=" + rows);
        assertAll(
                () -> assertEquals(201, first.status()),
                () -> assertEquals(409, second.status(), "K1-06/K2-07: " + second),
                () -> assertNotNull(second.errorMessage(), "K2-14: {errorMessage}"),
                () -> assertEquals(1, rows, "K1-06: una sola fila"));
    }

    @Test
    @DisplayName("D12 concurrencia: 10 altas simultáneas del mismo nombre → 1 fila, un 201, el resto 409 (5 rondas)")
    void d12() throws Exception {
        int threads = 10, rounds = 5;
        kc.freshToken();
        List<String> problems = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int round = 1; round <= rounds; round++) {
                String name = "race-d12-r" + round;
                CyclicBarrier barrier = new CyclicBarrier(threads);
                List<Future<Resp>> fs = new ArrayList<>();
                for (int t = 0; t < threads; t++) {
                    String alias = name + "-t" + t; // alias distinto: solo compite el nombre
                    fs.add(pool.submit(() -> {
                        barrier.await();
                        return createOrg(KcAdmin.obj().put("name", name).put("alias", alias));
                    }));
                }
                Map<Integer, Integer> dist = new TreeMap<>();
                for (Future<Resp> f : fs) dist.merge(f.get().status(), 1, Integer::sum);
                long rows = db.count("SELECT count(*) FROM org WHERE realm_id = ? AND name = ?", realm, name);
                Results.log("s1-observado.txt", "D12 ronda " + round + ": respuestas " + dist + ", filas ORG=" + rows);
                if (rows != 1) problems.add("ronda " + round + ": " + rows + " filas (K1-07 exige 1)");
                if (dist.getOrDefault(201, 0) != 1) problems.add("ronda " + round + ": " + dist.getOrDefault(201, 0) + " respuestas 201 (K1-07 exige 1)");
                if (dist.getOrDefault(201, 0) + dist.getOrDefault(409, 0) != threads) problems.add("ronda " + round + ": respuestas fuera de {201,409}: " + dist);
            }
        } finally {
            pool.shutdownNow();
        }
        assertTrue(problems.isEmpty(), "K1-07: " + problems);
    }

    @Test
    @DisplayName("D15 interfaz: agregar un usuario existente crea 1 membresía UNMANAGED en el grupo de la org; repetir da 409")
    void d15() {
        Resp u = kc.post("/admin/realms/" + realm + "/users",
                KcAdmin.obj().put("username", "u-d15").put("email", "u-d15@acme.test").put("enabled", true));
        assertEquals(201, u.status(), "crear usuario: " + u);
        String userId = idFromLocation(u);
        Resp o = createOrg(KcAdmin.obj().put("name", "d15").put("alias", "d15"));
        assertEquals(201, o.status());
        String orgId = idFromLocation(o);
        // Igual que keycloak-admin-client (payloadKey "userId"): el id va como texto en el cuerpo.
        Resp first = kc.send("POST", orgs() + "/" + orgId + "/members", userId, "application/json", KcAdmin.DEFAULT_TIMEOUT);
        Resp second = kc.send("POST", orgs() + "/" + orgId + "/members", userId, "application/json", KcAdmin.DEFAULT_TIMEOUT);
        String sql = "SELECT m.membership_type FROM user_group_membership m JOIN org g ON g.group_id = m.group_id "
                + "WHERE g.id = ? AND m.user_id = ?";
        List<Map<String, Object>> rows = db.rows(sql, orgId, userId);
        Results.log("s1-observado.txt", "D15 1.º " + first + " | 2.º " + second + " | membresías=" + rows);
        assertAll(
                () -> assertEquals(201, first.status(), "K2-09: " + first),
                () -> assertEquals(409, second.status(), "K2-09: " + second),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), rows, "K1-10: 1 fila UNMANAGED"));
    }

    // ---------------------------------------------------------------- utilidades

    /** Contrato K1-05: exceder un límite → 400 {errorMessage} y 0 filas nuevas (ORG y grupos internos). */
    private void assertRejectedWithoutRows(String id, ObjectNode rep) {
        long orgs = orgCount(), groups = orgGroupCount();
        Resp r = createOrg(rep);
        long orgsAfter = orgCount(), groupsAfter = orgGroupCount();
        Results.log("s1-observado.txt", id + " POST fuera de límite " + r + " | filas ORG " + orgs + "→" + orgsAfter
                + ", grupos de organización " + groups + "→" + groupsAfter);
        assertAll(
                () -> assertEquals(400, r.status(), "K1-05: exceder el límite debe dar 400, observado " + r),
                () -> assertNotNull(r.errorMessage(), "K2-14: cuerpo {errorMessage}"),
                () -> assertEquals(orgs, orgsAfter, "K1-05: 0 filas nuevas en ORG"),
                () -> assertEquals(groups, groupsAfter, "K1-05: 0 grupos de organización nuevos"));
    }

    private Resp createOrg(ObjectNode rep) {
        return kc.post(orgs(), rep);
    }

    private String orgs() {
        return "/admin/realms/" + realm + "/organizations";
    }

    private long orgCount() {
        return db.count("SELECT count(*) FROM org WHERE realm_id = ?", realm);
    }

    private long orgGroupCount() {
        return db.count("SELECT count(*) FROM keycloak_group WHERE realm_id = ? AND type = 1", realm);
    }

    private static com.fasterxml.jackson.databind.node.ArrayNode domains(String... names) {
        var arr = KcAdmin.JSON.createArrayNode();
        for (String n : names) arr.add(KcAdmin.obj().put("name", n));
        return arr;
    }

    static String idFromLocation(Resp r) {
        String loc = r.headers().firstValue("Location").orElseThrow(() -> new AssertionError("K2-04: falta Location en " + r));
        return loc.substring(loc.lastIndexOf('/') + 1);
    }
}
