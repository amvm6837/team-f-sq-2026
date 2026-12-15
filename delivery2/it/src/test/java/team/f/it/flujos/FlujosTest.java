package team.f.it.flujos;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import team.f.it.support.BrokerFixture;
import team.f.it.support.Db;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.KcAdmin.Resp;
import team.f.it.support.Mailpit;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * Flujos de negocio B# (REQ-10; lab §7, Experimento 4): funciones completas que cruzan ≥ 3
 * componentes reales, con todo integrado. Driver del usuario: Playwright (abrir el enlace,
 * registrarse, login, revisión de perfil). Driver del administrador: cliente HTTP de la Admin REST.
 * Oráculos: el buzón (K3), la BD por JDBC (K1), la Admin REST y lo que ve el usuario (captura y
 * traza de Playwright por flujo en {@code results/flujos/<corrida>/}).
 *
 * <p>No son pruebas de sistema: el SMTP y el IdP corporativos están sustituidos (Mailpit, 2.º
 * Keycloak) y los oráculos miran el estado al otro lado de cada conector, no solo la interfaz externa.
 *
 * <p>B5 detiene la BD (proxy de K1 deshabilitado): va al final. Experimento E5.1: en B1 el usuario se
 * crea por la API admin en lugar de seguir el enlace.
 */
@Tag("flujos")
@ExtendWith(Verdicts.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlujosTest {

    static final String PASSWORD = "Passw0rd-flujo";

    private static Env env;
    private static KcAdmin kc, idp;
    private static Db db;
    private static Mailpit mail;
    private static Playwright pw;
    private static Browser browser;
    private BrowserContext ctx;
    private Page page;
    private String realm, orgId, testId;

    @BeforeAll
    static void env() {
        env = Env.shared();
        kc = new KcAdmin(env.kcUrl());
        db = env.db();
        mail = env.mailpit();
        pw = Playwright.create();
        browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void close() {
        if (browser != null) browser.close();
        if (pw != null) pw.close();
    }

    @BeforeEach
    void realm(TestInfo info) {
        env.resetFaults();
        mail.deleteAll();
        testId = info.getTestMethod().orElseThrow().getName();
        realm = testId + "-" + UUID.randomUUID().toString().substring(0, 8);
        kc.createRealm(realm, KcAdmin.obj().set("smtpServer", KcAdmin.obj().put("host", "toxiproxy").put("port", "8667")
                .put("from", "noreply@team-f.test")));
        ctx = browser.newContext();
        ctx.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
        page = ctx.newPage();
        page.setDefaultTimeout(20000);
    }

    @AfterEach
    void cleanup() {
        String id = testId.toUpperCase();
        try {
            page.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve(id + "-final.png")));
        } catch (RuntimeException ignored) {
            // evidencia auxiliar
        }
        ctx.tracing().stop(new Tracing.StopOptions().setPath(Results.runDir().resolve(id + "-trace.zip")));
        ctx.close();
        env.resetFaults();
        awaitKeycloak(Duration.ofSeconds(90));
        kc.deleteRealm(realm);
    }

    // ---------------------------------------------------------------- B1 escenario principal

    @Test
    @Order(1)
    @DisplayName("B1 principal: el admin invita, llega 1 correo, el usuario se registra por el enlace y queda como miembro")
    void b1() {
        createOrg("flujo-b1");
        String email = "eva@acme.test";
        Resp inv = invite(email);
        List<JsonNode> got = mail.awaitMessagesTo(email, 1, 5000);
        boolean registered;
        if ("E5.1".equals(Results.experiment())) {
            // E5.1: se salta la aceptación; el usuario se crea por la API admin.
            Resp u = kc.post("/admin/realms/" + realm + "/users", KcAdmin.obj().put("username", "eva").put("email", email)
                    .put("firstName", "Eva").put("lastName", "Flujo").put("enabled", true));
            registered = u.status() == 201;
        } else {
            registered = registerThroughLink(got, "eva", email);
        }
        List<Map<String, Object>> m = memberships(email);
        long pending = pendingInvitations(email);
        boolean listed = listedAsMember(email);
        Results.log("flujos-observado.txt", "B1 invite " + inv + " | correos=" + got.size() + " | registro por el enlace=" + registered
                + " | membresías=" + m + " | invitaciones pendientes=" + pending + " | en GET …/members=" + listed + " | url final=" + page.url());
        assertAll(
                () -> assertEquals(204, inv.status(), "K2/K3: invitar → 204: " + inv),
                () -> assertEquals(1, got.size(), "K3-01: exactamente 1 correo"),
                () -> assertTrue(registered, "el registro por el enlace termina"),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), m, "K1-10: 1 membresía UNMANAGED"),
                () -> assertEquals(0, pending, "K1-11: la invitación aceptada se borra"),
                () -> assertTrue(listed, "el miembro aparece en GET …/organizations/{id}/members"));
    }

    // ---------------------------------------------------------------- B2 flujo de error (broker)

    @Test
    @Order(2)
    @DisplayName("B2 error: login por broker; en la revisión de perfil el email pasa a un dominio ajeno → rechazo visible, sin usuario ni membresía")
    void b2() {
        idp = new KcAdmin(env.idpUrl());
        BrokerFixture.ensureIdpRealm(idp);
        BrokerFixture.createAppClient(kc, realm);
        BrokerFixture.idpUser(idp, "eve@acme.test", true);
        orgId = BrokerFixture.setup(env, kc, realm, "on", true);
        page.navigate(BrokerFixture.authUrl(env, realm));
        page.locator("#username").fill("eve@acme.test");
        page.locator("#password").fill(BrokerFixture.PASSWORD);
        page.locator("#kc-login").click();
        page.waitForLoadState();
        boolean review = page.locator("body").innerText().contains("Update Account Information");
        if (review) {
            page.locator("#email").fill("eve@otra.test");
            page.locator("[type=submit]").first().click();
            page.waitForLoadState();
        }
        String body = page.locator("body").innerText();
        long users = db.count("SELECT count(*) FROM user_entity WHERE realm_id = ?", realm);
        long members = db.count("SELECT count(*) FROM user_group_membership m JOIN org o ON o.group_id = m.group_id WHERE o.id = ?", orgId);
        Results.log("flujos-observado.txt", "B2 revisión mostrada=" + review + " | página: " + oneLine(body) + " | usuarios=" + users
                + " | membresías=" + members);
        assertAll(
                () -> assertTrue(review, "se muestra la revisión de perfil (review profile on)"),
                () -> assertTrue(body.contains("Email domain does not match any domain from the organization"), "K4-04: rechazo visible: " + oneLine(body)),
                () -> assertEquals(0, users, "K4-04: usuario no creado"),
                () -> assertEquals(0, members, "K4-04: 0 membresías"));
    }

    // ---------------------------------------------------------------- B3 error alterno (invitación revocada)

    @Test
    @Order(3)
    @DisplayName("B3 error alterno: el admin revoca la invitación; el enlace del correo muestra 'enlace inválido' y no hay membresía")
    void b3() {
        createOrg("flujo-b3");
        String email = "fer@acme.test";
        Resp inv = invite(email);
        List<JsonNode> got = mail.awaitMessagesTo(email, 1, 5000);
        String invId = null;
        for (JsonNode i : kc.get(orgs() + "/" + orgId + "/invitations").json()) {
            if (email.equals(i.path("email").asText())) invId = i.path("id").asText();
        }
        Resp del = kc.delete(orgs() + "/" + orgId + "/invitations/" + invId);
        page.navigate(mail.firstLink(got.get(0).path("ID").asText()));
        page.waitForLoadState();
        String first = page.locator("body").innerText();
        boolean formShown = page.locator("#password-confirm").count() > 0;
        if (formShown) fillRegistration("fer", email); // si el enlace aún muestra el registro, se completa y se observa
        String body = page.locator("body").innerText();
        String userId = db.str("SELECT id FROM user_entity WHERE realm_id = ? AND email = ?", realm, email);
        List<Map<String, Object>> m = memberships(email);
        Results.log("flujos-observado.txt", "B3 invite " + inv.status() + " | revocar " + del.status() + " | al abrir el enlace: " + oneLine(first)
                + " | formulario de registro mostrado=" + formShown + " | página final: " + oneLine(body) + " | usuario=" + userId + " | membresías=" + m);
        assertAll(
                () -> assertEquals(204, del.status(), "revocar la invitación: " + del),
                () -> assertTrue(first.contains("no longer valid") || body.contains("no longer valid"),
                        "K1-11/K3-03: página de enlace inválido (staleInviteOrgLink): " + oneLine(first) + " → " + oneLine(body)),
                () -> assertEquals(List.of(), m, "0 membresías"));
    }

    // ---------------------------------------------------------------- B4 falla en una parte: SMTP no responde

    @Test
    @Order(4)
    @DisplayName("B4 falla: el SMTP no responde al invitar → error al admin en ≤ 7 s sin invitación; al restaurar, el reintento y el flujo completan")
    void b4() throws Exception {
        createOrg("flujo-b4");
        String email = "gab@acme.test";
        Resp put = kc.put("/admin/realms/" + realm, KcAdmin.obj().set("smtpServer", KcAdmin.obj().put("host", "toxiproxy").put("port", "8667")
                .put("from", "noreply@team-f.test").put("timeout", "2000").put("connectionTimeout", "2000").put("writeTimeout", "2000")));
        assertEquals(204, put.status(), "timeouts SMTP del realm: " + put);
        env.smtpProxy().toxics().timeout("b4-timeout", ToxicDirection.DOWNSTREAM, 0);
        Resp failed = kc.send("POST", orgs() + "/" + orgId + "/members/invite-user", "email=gab%40acme.test",
                "application/x-www-form-urlencoded", Duration.ofSeconds(45));
        long pendingAfterFailure = pendingInvitations(email);
        env.resetFaults();
        Resp retry = invite(email);
        List<JsonNode> got = mail.awaitMessagesTo(email, 1, 5000);
        boolean registered = registerThroughLink(got, "gab", email);
        List<Map<String, Object>> m = memberships(email);
        Results.log("flujos-observado.txt", "B4 con SMTP sin respuesta: " + failed + " | invitaciones tras el fallo=" + pendingAfterFailure
                + " || reintento " + retry + " | correos=" + got.size() + " | registro=" + registered + " | membresías=" + m);
        assertAll(
                () -> assertEquals(500, failed.status(), "K3-06: " + failed),
                () -> assertEquals("Failed to send invite email", failed.errorMessage(), "K3-06: errorMessage que ve el admin"),
                () -> assertTrue(failed.ms() <= 7000, "K3-08: respuesta en ≤ 7 s, observado " + failed.ms() + " ms"),
                () -> assertEquals(0, pendingAfterFailure, "K3-07: sin invitación pendiente tras el fallo"),
                () -> assertEquals(204, retry.status(), "K3-07: el reintento funciona: " + retry),
                () -> assertTrue(registered, "el flujo completa tras restaurar"),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), m, "K1-10: miembro al final"));
    }

    // ---------------------------------------------------------------- B5 falla en una parte: BD caída al aceptar (último)

    @Test
    @Order(99)
    @DisplayName("B5 falla: PostgreSQL cae al enviar el registro → error visible en ≤ 30 s; al restaurar, sin usuario ni membresía a medias")
    void b5() throws Exception {
        createOrg("flujo-b5");
        String email = "hal@acme.test";
        Resp inv = invite(email);
        List<JsonNode> got = mail.awaitMessagesTo(email, 1, 5000);
        page.navigate(mail.firstLink(got.get(0).path("ID").asText()));
        fillRegistrationFields("hal", email);
        env.pgProxy().disable(); // la BD deja de estar disponible justo al aceptar
        long t0 = System.nanoTime();
        page.locator("[type=submit]").first().click();
        page.waitForLoadState();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        String body = page.locator("body").innerText();
        page.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve("B5-bd-caida.png")));
        env.resetFaults();
        boolean back = awaitKeycloak(Duration.ofSeconds(90));
        long users = db.count("SELECT count(*) FROM user_entity WHERE realm_id = ? AND email = ?", realm, email);
        List<Map<String, Object>> m = memberships(email);
        long pending = pendingInvitations(email);
        Results.log("flujos-observado.txt", "B5 BD caída al enviar el registro: página en " + ms + " ms: " + oneLine(body)
                + " | Keycloak volvió=" + back + " | usuarios=" + users + " | membresías=" + m + " | invitaciones pendientes=" + pending);
        assertAll(
                () -> assertTrue(body.contains("We are sorry") || body.toLowerCase().contains("error"), "K1-12: error visible: " + oneLine(body)),
                () -> assertTrue(ms <= 30000, "K1-12: respuesta en ≤ 30 s, observado " + ms + " ms"),
                () -> assertTrue(back, "K1-12: Keycloak vuelve al restaurar la BD"),
                () -> assertEquals(users, (long) m.size(), "K1-12: sin datos a medias (usuario sin membresía o viceversa)"),
                () -> assertEquals(m.isEmpty() ? 1 : 0, pending, "la invitación sigue pendiente si la aceptación no se completó"));
    }

    // ---------------------------------------------------------------- utilidades

    private void createOrg(String name) {
        Resp o = kc.post(orgs(), KcAdmin.obj().put("name", name).put("alias", name));
        assertEquals(201, o.status(), "crear organización: " + o);
        orgId = KcAdmin.idFromLocation(o);
    }

    private Resp invite(String email) {
        return kc.form(orgs() + "/" + orgId + "/members/invite-user", Map.of("email", email));
    }

    private boolean registerThroughLink(List<JsonNode> mails, String username, String email) {
        if (mails.isEmpty()) return false;
        page.navigate(mail.firstLink(mails.get(0).path("ID").asText()));
        fillRegistration(username, email);
        return !page.url().contains("/login-actions/registration") && !page.locator("body").innerText().contains("We are sorry");
    }

    private void fillRegistration(String username, String email) {
        fillRegistrationFields(username, email);
        page.locator("[type=submit]").first().click();
        page.waitForLoadState();
    }

    private void fillRegistrationFields(String username, String email) {
        page.locator("#username").fill(username);
        page.locator("#password").fill(PASSWORD);
        page.locator("#password-confirm").fill(PASSWORD);
        if (page.locator("#email").isEditable()) page.locator("#email").fill(email);
        page.locator("#firstName").fill("Nombre");
        page.locator("#lastName").fill("Flujo");
    }

    private List<Map<String, Object>> memberships(String email) {
        return db.rows("SELECT m.membership_type FROM user_group_membership m JOIN org o ON o.group_id = m.group_id "
                + "JOIN user_entity u ON u.id = m.user_id WHERE o.id = ? AND u.email = ?", orgId, email);
    }

    private long pendingInvitations(String email) {
        return db.count("SELECT count(*) FROM org_invitation WHERE organization_id = ? AND email = ?", orgId, email);
    }

    private boolean listedAsMember(String email) {
        Resp r = kc.get(orgs() + "/" + orgId + "/members");
        if (r.status() != 200) return false;
        for (JsonNode m : r.json()) if (email.equals(m.path("email").asText())) return true;
        return false;
    }

    private String orgs() {
        return "/admin/realms/" + realm + "/organizations";
    }

    /** Tras una falla de K1, espera a que la Admin REST vuelva a responder 200. */
    private boolean awaitKeycloak(Duration max) {
        long t0 = System.nanoTime();
        while (System.nanoTime() - t0 < max.toNanos()) {
            try {
                kc.freshToken();
                if (kc.send("GET", "/admin/realms/" + realm, null, null, Duration.ofSeconds(10)).status() == 200) return true;
            } catch (RuntimeException ignored) {
                // sigue esperando
            }
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static String oneLine(String s) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 220 ? t.substring(0, 220) + "…" : t;
    }
}
