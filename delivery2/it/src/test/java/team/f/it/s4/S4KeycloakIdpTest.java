package team.f.it.s4;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import eu.rekawek.toxiproxy.model.ToxicDirection;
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
 * S4 · Keycloak (broker) ↔ IdP OIDC externo por K4 (+K1, +K3). Contrato: {@code contratos-REQ-03.md} §5.
 *
 * <p>El IdP corporativo se sustituye por un 2.º contenedor Keycloak (realm {@code corp}). Driver:
 * Playwright (Chromium) en el contenedor {@code it}. Oráculos: la BD del consumidor por JDBC
 * ({@code USER_ENTITY}, {@code FEDERATED_IDENTITY}, {@code USER_GROUP_MEMBERSHIP}), lo que ve el
 * usuario (texto y captura) y la Admin REST de ambos servidores.
 *
 * <p><b>Dos canales, dos direcciones</b> (REQ-08): el navegador llega al IdP por
 * {@code host.docker.internal:<puerto mapeado>} (front-channel: {@code authorizationUrl}); Keycloak
 * llega al IdP por el alias interno {@code idp:8080} (back-channel: {@code tokenUrl}, {@code jwksUrl},
 * {@code userInfoUrl}). Ninguno de los dos se escribe a mano: salen del contenedor y de la red.
 *
 * <p>Configuración fijada (K4): organización {@code acme} con dominio {@code acme.test} vinculado al IdP
 * {@code corp}; vínculo IdP–organización con auto-membership y tipo UNMANAGED; {@code trustEmail}
 * activo; review profile según el caso ({@code on} o {@code missing}). I6 deja el back-channel sin respuesta: va al final.
 *
 * <p>Experimentos: E4.1 (organización sin dominio), E4.2 (back-channel por la URL mapeada en lugar del alias),
 * E4.4 (front-channel con el alias interno, que el navegador no resuelve).
 */
@Tag("s4")
@ExtendWith(Verdicts.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class S4KeycloakIdpTest {

    static final String IDP_REALM = BrokerFixture.IDP_REALM, IDP_ALIAS = BrokerFixture.IDP_ALIAS;
    static final String PASSWORD = BrokerFixture.PASSWORD;
    /** K4-07/K4-08: socket-timeout por defecto (5 s) + margen del equipo (10 s). */
    static final long I6_LIMIT_MS = 15000;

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
        idp = new KcAdmin(env.idpUrl());
        BrokerFixture.ensureIdpRealm(idp);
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
        BrokerFixture.createAppClient(kc, realm);
        ctx = browser.newContext();
        page = ctx.newPage();
        page.setDefaultTimeout(20000);
    }

    @AfterEach
    void cleanup() {
        try {
            page.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve(testId.toUpperCase() + "-final.png")));
        } catch (RuntimeException ignored) {
            // la captura es evidencia auxiliar
        }
        ctx.close();
        env.resetFaults();
        kc.deleteRealm(realm);
    }

    // ---------------------------------------------------------------- conectividad

    @Test
    @Order(1)
    @DisplayName("I1 conectividad: Keycloak lee el descubrimiento del IdP por K4 y el navegador llega a su authorization_endpoint")
    void i1() {
        Resp imp = kc.post("/admin/realms/" + realm + "/identity-provider/import-config",
                KcAdmin.obj().put("providerId", "oidc").put("fromUrl", backChannel() + "/realms/" + IDP_REALM + "/.well-known/openid-configuration"));
        String tokenUrl = imp.status() == 200 ? imp.json().path("tokenUrl").asText() : null;
        setupBroker("on", true);
        String landed;
        try {
            page.navigate(authUrl());
            page.locator("#username").waitFor(new com.microsoft.playwright.Locator.WaitForOptions().setTimeout(10000));
            landed = page.url();
        } catch (RuntimeException e) { // E4.4: el navegador no resuelve el alias interno del IdP
            landed = page.url() + " (" + e.getMessage().lines().findFirst().orElse("") + ")";
        }
        String landedF = landed;
        Results.log("s4-observado.txt", "I1 import-config (descubrimiento por back-channel) " + imp.status() + " tokenUrl=" + tokenUrl
                + " | el navegador aterrizó en " + landed);
        assertAll(
                () -> assertEquals(200, imp.status(), "K4-01: Keycloak obtiene los metadatos del IdP: " + imp),
                () -> assertTrue(tokenUrl != null && tokenUrl.endsWith("/realms/" + IDP_REALM + "/protocol/openid-connect/token"), "K4-01: tokenUrl del descubrimiento: " + tokenUrl),
                () -> assertTrue(landedF.startsWith(env.idpUrl() + "/realms/" + IDP_REALM + "/protocol/openid-connect/auth"),
                        "K4-01: el navegador debe llegar al authorization_endpoint del host del IdP: " + landedF));
    }

    // ---------------------------------------------------------------- interfaz y datos

    @Test
    @Order(2)
    @DisplayName("I2 interfaz: login por broker con email del dominio, verificado → usuario creado y 1 membresía UNMANAGED")
    void i2() {
        idpUser("ana@acme.test", true);
        setupBroker("on", true);
        login("ana@acme.test");
        boolean review = submitReviewIfShown(null);
        boolean done = awaitCallback();
        String userId = userId("ana@acme.test");
        long fed = userId == null ? 0 : db.count("SELECT count(*) FROM federated_identity WHERE user_id = ? AND identity_provider = ?", userId, IDP_ALIAS);
        List<Map<String, Object>> m = memberships("ana@acme.test");
        // Refuerzo REQ-12 (X5): oráculo EN el conector. El canje del código (POST …/token) debe llegar al IdP por el
        // back-channel interno (desde la IP de Toxiproxy), no por la dirección pública del navegador.
        String tokenFrom = lastTokenRequestSource();
        String toxiIp = env.toxiproxyIp();
        Results.log("s4-observado.txt", "I2 review profile mostrado=" + review + " | volvió a la app=" + done + " | usuario=" + userId
                + " | federated_identity=" + fed + " | membresías=" + m + " | POST token llegó al IdP desde " + tokenFrom
                + " (Toxiproxy=" + toxiIp + ") | url final=" + page.url());
        assertAll(
                () -> assertTrue(done, "K4-02: el navegador vuelve autenticado a la aplicación: " + page.url()),
                () -> assertTrue(userId != null, "K4-02: usuario creado en el realm consumidor"),
                () -> assertEquals(1, fed, "K4-02: identidad federada con el IdP corp"),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), m, "K4-02/K1-10: 1 membresía UNMANAGED en acme"),
                () -> assertEquals(toxiIp, tokenFrom, "K4 (dos canales): el canje del código debe cruzar el back-channel interno"));
    }

    @Test
    @Order(3)
    @DisplayName("I3 datos: email de un dominio ajeno (review profile en 'missing') → el login termina, pero sin membresía")
    void i3() {
        idpUser("bob@otra.test", true);
        setupBroker("missing", true);
        login("bob@otra.test");
        boolean review = submitReviewIfShown(null);
        String body = page.locator("body").innerText();
        boolean done = awaitCallback();
        String userId = userId("bob@otra.test");
        List<Map<String, Object>> m = memberships("bob@otra.test");
        Results.log("s4-observado.txt", "I3 review profile mostrado (modo missing)=" + review + " | página tras enviarla: " + oneLine(body)
                + " | volvió a la app=" + done + " | usuario=" + userId + " | membresías=" + m);
        assertAll(
                () -> assertTrue(done, "K4-03: el login termina: " + page.url()),
                () -> assertTrue(userId != null, "K4-03: el usuario existe"),
                () -> assertEquals(List.of(), m, "K4-03: la organización se omite (0 membresías)"));
    }

    @Test
    @Order(4)
    @DisplayName("I4 datos: en review profile, cambiar el email a otro dominio → error de dominio, sin usuario ni membresía")
    void i4() {
        idpUser("ana2@acme.test", true);
        setupBroker("on", true);
        login("ana2@acme.test");
        boolean review = submitReviewIfShown("ana2@otra.test");
        String body = page.locator("body").innerText();
        page.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve("I4-error-dominio.png")));
        long users = db.count("SELECT count(*) FROM user_entity WHERE realm_id = ?", realm);
        long members = db.count("SELECT count(*) FROM user_group_membership m JOIN org o ON o.group_id = m.group_id WHERE o.id = ?", orgId);
        Results.log("s4-observado.txt", "I4 review profile mostrado=" + review + " | página: " + oneLine(body) + " | usuarios en el realm="
                + users + " | membresías en acme=" + members);
        assertAll(
                () -> assertTrue(review, "K4-04: se muestra la revisión de perfil"),
                () -> assertTrue(body.contains("Email domain does not match any domain from the organization"),
                        "K4-04: mensaje de dominio en la página: " + oneLine(body)),
                () -> assertEquals(0, users, "K4-04: no se crea usuario"),
                () -> assertEquals(0, members, "K4-04: no se crea membresía"));
    }

    @Test
    @Order(5)
    @DisplayName("I5 interfaz: email no verificado → se pide verificación por correo; la membresía aparece solo después")
    void i5() {
        idpUser("carl@acme.test", false);
        setupBroker("missing", true);
        login("carl@acme.test");
        page.waitForLoadState();
        String body = page.locator("body").innerText();
        List<JsonNode> got = mail.awaitMessagesTo("carl@acme.test", 1, 10000);
        long before = db.count("SELECT count(*) FROM user_group_membership m JOIN org o ON o.group_id = m.group_id WHERE o.id = ?", orgId);
        boolean done = false;
        if (!got.isEmpty()) {
            page.navigate(mail.firstLink(got.get(0).path("ID").asText()));
            submitReviewIfShown(null);
            done = awaitCallback();
        }
        List<Map<String, Object>> m = memberships("carl@acme.test");
        boolean doneF = done;
        Results.log("s4-observado.txt", "I5 página tras el IdP: " + oneLine(body) + " | correos de verificación=" + got.size()
                + " | membresías antes del enlace=" + before + " | volvió a la app=" + done + " | membresías después=" + m);
        assertAll(
                () -> assertTrue(body.contains("verify your email") || body.contains("Email verification"), "K4-05: se pide verificar el email: " + oneLine(body)),
                () -> assertEquals(1, got.size(), "K4-05: correo de verificación por K3"),
                () -> assertEquals(0, before, "K4-05: sin membresía antes de verificar"),
                () -> assertTrue(doneF, "K4-05: el flujo termina tras verificar"),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), m, "K4-05: membresía tras verificar"));
    }

    @Test
    @Order(6)
    @DisplayName("I7 interfaz: una invitación prevalece: invitado de dominio ajeno entra por el IdP → miembro UNMANAGED e invitación borrada")
    void i7() {
        idpUser("dan@otra.test", true);
        setupBroker("missing", true);
        Resp inv = kc.form("/admin/realms/" + realm + "/organizations/" + orgId + "/members/invite-user", Map.of("email", "dan@otra.test"));
        List<JsonNode> got = mail.awaitMessagesTo("dan@otra.test", 1, 5000);
        assertEquals(1, got.size(), "correo de invitación: " + inv);
        page.navigate(mail.firstLink(got.get(0).path("ID").asText()));
        page.getByText("Back to Login").click();
        page.locator("#social-" + IDP_ALIAS).click();
        fillIdpLogin("dan@otra.test");
        boolean review = submitReviewIfShown(null);
        String body = page.locator("body").innerText();
        boolean done = awaitCallback();
        List<Map<String, Object>> m = memberships("dan@otra.test");
        long pending = db.count("SELECT count(*) FROM org_invitation WHERE organization_id = ? AND email = 'dan@otra.test'", orgId);
        Results.log("s4-observado.txt", "I7 invite " + inv.status() + " | review profile mostrado=" + review + " | página tras enviarla: "
                + oneLine(body) + " | volvió a la app=" + done + " | membresías=" + m
                + " | invitaciones pendientes=" + pending);
        assertAll(
                () -> assertTrue(done, "K4-06: el login por el IdP termina: " + page.url()),
                () -> assertEquals(List.of(Map.of("membership_type", "UNMANAGED")), m, "K4-06: miembro UNMANAGED pese al dominio ajeno"),
                () -> assertEquals(0, pending, "K1-11: la invitación aceptada se borra"));
    }

    // ---------------------------------------------------------------- falla de la parte (último: pausa el IdP)

    @Test
    @Order(99)
    @DisplayName("I6 falla: el IdP deja de responder en el back-channel → página de error en ≤ 15 s, 0 usuarios y 0 membresías")
    void i6() throws Exception {
        idpUser("dora@acme.test", true);
        setupBroker("missing", true);
        page.navigate(authUrl());
        page.locator("#username").fill("dora@acme.test");
        page.locator("#password").fill(PASSWORD);
        // El navegador sigue llegando al IdP (front-channel); solo el canal de Keycloak (token/JWKS) queda sin respuesta.
        env.idpProxy().toxics().timeout("i6-timeout", ToxicDirection.DOWNSTREAM, 0);
        long t0 = System.nanoTime();
        page.locator("#kc-login").click();
        page.waitForLoadState();
        boolean review = submitReviewIfShown(null);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        String body = page.locator("body").innerText();
        String url = page.url();
        page.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve("I6-idp-sin-respuesta.png")));
        env.resetFaults();
        long users = db.count("SELECT count(*) FROM user_entity WHERE realm_id = ?", realm);
        long members = db.count("SELECT count(*) FROM user_group_membership m JOIN org o ON o.group_id = m.group_id WHERE o.id = ?", orgId);
        Results.log("s4-observado.txt", "I6 back-channel del IdP sin respuesta (toxic timeout en toxiproxy:8668): página en " + ms + " ms ("
                + url + ", review=" + review + "): " + oneLine(body) + " | usuarios=" + users + " | membresías=" + members);
        assertAll(
                () -> assertTrue(url.startsWith(env.kcUrl()), "K4-07: la página de error es del consumidor: " + url),
                () -> assertTrue(body.contains("We are sorry") || body.toLowerCase().contains("error"), "K4-07: página de error: " + oneLine(body)),
                () -> assertTrue(ms <= I6_LIMIT_MS, "K4-08: respuesta en ≤ " + I6_LIMIT_MS + " ms, observado " + ms),
                () -> assertEquals(0, users, "K4-07: 0 usuarios"),
                () -> assertEquals(0, members, "K4-07: 0 membresías"));
    }

    // ---------------------------------------------------------------- configuración del broker

    /** Configuración fijada de K4: ver {@link BrokerFixture#setup}. */
    private void setupBroker(String reviewProfile, boolean trustEmail) {
        orgId = BrokerFixture.setup(env, kc, realm, reviewProfile, trustEmail);
    }

    private static String backChannel() {
        return BrokerFixture.backChannel(env);
    }

    private void idpUser(String email, boolean verified) {
        BrokerFixture.idpUser(idp, email, verified);
    }

    private String authUrl() {
        return BrokerFixture.authUrl(env, realm);
    }

    private void login(String email) {
        page.navigate(authUrl());
        fillIdpLogin(email);
    }

    private void fillIdpLogin(String email) {
        page.locator("#username").fill(email);
        page.locator("#password").fill(PASSWORD);
        page.locator("#kc-login").click();
        page.waitForLoadState();
    }

    /** Si aparece "Update Account Information", la envía (cambiando el email si se pide). */
    private boolean submitReviewIfShown(String newEmail) {
        page.waitForLoadState();
        if (!page.locator("body").innerText().contains("Update Account Information")) return false;
        if (newEmail != null) page.locator("#email").fill(newEmail);
        page.locator("[type=submit]").first().click();
        page.waitForLoadState();
        return true;
    }

    private boolean awaitCallback() {
        try {
            page.waitForURL("**/app-callback**", new Page.WaitForURLOptions().setTimeout(20000));
            return page.url().contains("code=");
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** IP de origen del último POST …/token en el access log del IdP (oráculo del canal de K4). */
    private static String lastTokenRequestSource() {
        String ip = null;
        for (String line : env.idp().getLogs().split("\\R")) {
            if (line.contains("access-log") && line.contains("\"POST /realms/" + IDP_REALM + "/protocol/openid-connect/token")) {
                java.util.regex.Matcher mt = java.util.regex.Pattern.compile("\\) (\\S+) - ").matcher(line);
                if (mt.find()) ip = mt.group(1);
            }
        }
        return ip;
    }

    private String userId(String email) {
        return db.str("SELECT id FROM user_entity WHERE realm_id = ? AND email = ?", realm, email);
    }

    private List<Map<String, Object>> memberships(String email) {
        return db.rows("SELECT m.membership_type FROM user_group_membership m JOIN org o ON o.group_id = m.group_id "
                + "JOIN user_entity u ON u.id = m.user_id WHERE o.id = ? AND u.email = ?", orgId, email);
    }

    private static String oneLine(String s) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 220 ? t.substring(0, 220) + "…" : t;
    }
}
