package team.f.it.s3;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import team.f.it.support.Db;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.KcAdmin.Resp;
import team.f.it.support.Mailpit;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * S3 · Keycloak ↔ servidor SMTP por K3 (+K1). Equivale al Experimento 2 del lab (allí WireMock;
 * aquí Mailpit, decisión D-4). Contrato: {@code evidence/contratos-REQ-03.md} §4 (K3-##).
 *
 * <p>Driver: cliente HTTP del test sobre {@code POST …/members/invite-user} con
 * {@code application/x-www-form-urlencoded} (el tipo que declara la Admin REST; el tipo que envía
 * el cliente JS se verifica en S2/C5). Oráculos: el buzón de Mailpit (lado receptor de K3) y
 * {@code ORG_INVITATION} por JDBC (K1). Keycloak entrega el correo a {@code toxiproxy:8667} →
 * {@code mailpit:1025}, así que las fallas de red se inyectan sin tocar Keycloak.
 *
 * <p>Aislamiento: realm nuevo por test con su {@code smtpServer}; buzón vaciado y Toxiproxy/chaos
 * en estado sano antes de cada test.
 *
 * <p>Experimentos: E3.1 (puerto SMTP del realm sin servidor), E3.2 (timeout SMTP del realm a 30 s),
 * E3.3 (el oráculo de M2 deja de normalizar el destinatario esperado).
 */
@Tag("s3")
@ExtendWith(Verdicts.class)
class S3KeycloakSmtpTest {

    /** K3-08: timeouts SMTP del realm en M7 y margen del equipo. */
    static final int SMTP_TIMEOUT_MS = 2000;
    static final long M7_LIMIT_MS = SMTP_TIMEOUT_MS + 5000;

    private static Env env;
    private static KcAdmin kc;
    private static Db db;
    private static Mailpit mail;
    private static Playwright pw;
    private static Browser browser;
    private String realm;
    private String orgId;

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
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (pw != null) pw.close();
    }

    @BeforeEach
    void realm(TestInfo info) {
        env.resetFaults();
        mail.deleteAll();
        // Nombre del método (m1…m8): el nombre visible de un test parametrizado es "[valor]", inválido como realm.
        realm = info.getTestMethod().orElseThrow().getName() + "-" + UUID.randomUUID().toString().substring(0, 8);
        kc.createRealm(realm, KcAdmin.obj().set("smtpServer", smtp(null)));
        Resp o = kc.post(orgs(), KcAdmin.obj().put("name", "acme").put("alias", "acme"));
        assertEquals(201, o.status(), "crear organización: " + o);
        orgId = KcAdmin.idFromLocation(o);
    }

    @AfterEach
    void cleanup() {
        env.resetFaults();
        kc.deleteRealm(realm);
    }

    // ---------------------------------------------------------------- conectividad

    @Test
    @DisplayName("M1 conectividad: invitar entrega exactamente un correo al buzón del destinatario")
    void m1() {
        Resp r = invite("m1@acme.test");
        List<JsonNode> got = mail.awaitMessagesTo("m1@acme.test", 1, 5000);
        Results.log("s3-observado.txt", "M1 invite " + r + " | correos para m1@acme.test=" + got.size()
                + (got.isEmpty() ? "" : " asunto=\"" + got.get(0).path("Subject").asText() + "\""));
        assertAll(
                () -> assertEquals(204, r.status(), "K3-01/K2-10: " + r),
                () -> assertEquals(1, got.size(), "K3-01: exactamente un correo"));
    }

    // ---------------------------------------------------------------- interfaz y datos

    @Test
    @DisplayName("M2 datos: el email se normaliza (trim + minúsculas) en el destinatario real y en ORG_INVITATION")
    void m2() {
        String sent = "  M2.User@ACME.test ";
        // E3.3: el oráculo deja de normalizar el esperado → debe detectar que el destinatario real difiere.
        String expected = "E3.3".equals(Results.experiment()) ? sent.trim() : "m2.user@acme.test";
        Resp r = invite(sent);
        List<JsonNode> got = mail.awaitMessagesTo("m2.user@acme.test", 1, 5000);
        String to = got.isEmpty() ? null : got.get(0).path("To").get(0).path("Address").asText();
        List<Map<String, Object>> rows = db.rows("SELECT email FROM org_invitation WHERE organization_id = ?", orgId);
        Results.log("s3-observado.txt", "M2 enviado=\"" + sent + "\" invite " + r + " | destinatario real=" + to
                + " | ORG_INVITATION=" + rows + (Results.experiment().isEmpty() ? "" : " | esperado (" + Results.experiment() + ")=" + expected));
        assertAll(
                () -> assertEquals(204, r.status(), "K3-02: " + r),
                () -> assertEquals(expected, to, "K3-02: destinatario real en el buzón"),
                () -> assertEquals(List.of(Map.of("email", expected)), rows, "K3-02/K1-11: ORG_INVITATION.EMAIL"));
    }

    @Test
    @DisplayName("M3 interfaz: el enlace del correo es INVITE_LINK y lleva a registro (nuevo) o a confirmar (existente)")
    void m3() {
        // (a) sin usuario: enlace de registro
        Resp a = invite("m3-nuevo@acme.test");
        String linkA = onlyLink("m3-nuevo@acme.test");
        String storedA = db.str("SELECT invite_link FROM org_invitation WHERE organization_id = ? AND email = 'm3-nuevo@acme.test'", orgId);
        // (b) usuario existente: invite-existing-user → action token
        Resp u = kc.post("/admin/realms/" + realm + "/users", KcAdmin.obj().put("username", "m3-existente")
                .put("email", "m3-existente@acme.test").put("firstName", "Eme").put("lastName", "Tres").put("enabled", true));
        assertEquals(201, u.status(), "crear usuario: " + u);
        Resp b = kc.form(orgs() + "/" + orgId + "/members/invite-existing-user", Map.of("id", KcAdmin.idFromLocation(u)));
        String linkB = onlyLink("m3-existente@acme.test");
        String storedB = db.str("SELECT invite_link FROM org_invitation WHERE organization_id = ? AND email = 'm3-existente@acme.test'", orgId);

        String pageA, pageB;
        try (BrowserContext ctx = browser.newContext()) {
            Page p = ctx.newPage();
            p.navigate(linkA);
            pageA = p.locator("body").innerText();
            p.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve("M3a-registro.png")));
        }
        try (BrowserContext ctx = browser.newContext()) {
            Page p = ctx.newPage();
            p.navigate(linkB);
            pageB = p.locator("body").innerText();
            p.screenshot(new Page.ScreenshotOptions().setPath(Results.runDir().resolve("M3b-confirmar.png")));
        }
        Results.log("s3-observado.txt", "M3a invite " + a + " | enlace del correo == INVITE_LINK: " + linkA.equals(storedA)
                + " | página: " + oneLine(pageA));
        Results.log("s3-observado.txt", "M3b invite-existing-user " + b + " | enlace del correo == INVITE_LINK: " + linkB.equals(storedB)
                + " | página: " + oneLine(pageB));
        assertAll(
                () -> assertEquals(204, a.status(), "K3-01: " + a),
                () -> assertEquals(204, b.status(), "K2-11: " + b),
                () -> assertEquals(storedA, linkA, "K3-03: enlace del correo (nuevo) = ORG_INVITATION.INVITE_LINK"),
                () -> assertEquals(storedB, linkB, "K3-03: enlace del correo (existente) = ORG_INVITATION.INVITE_LINK"),
                () -> assertTrue(pageA.contains("Register"), "K3-03: el enlace de un usuario nuevo lleva al registro: " + oneLine(pageA)),
                () -> assertTrue(pageB.contains("acme"), "K3-03: el enlace de un usuario existente lleva a confirmar la membresía: " + oneLine(pageB)));
    }

    @Test
    @DisplayName("M4 negativo: invitación pendiente o ya miembro → 409 y ningún correo nuevo")
    void m4() {
        Resp first = invite("m4@acme.test");
        Resp again = invite("m4@acme.test");
        int pending = mail.awaitMessagesTo("m4@acme.test", 2, 2000).size();
        Resp u = kc.post("/admin/realms/" + realm + "/users", KcAdmin.obj().put("username", "m4-miembro")
                .put("email", "m4-miembro@acme.test").put("enabled", true));
        Resp add = kc.send("POST", orgs() + "/" + orgId + "/members", KcAdmin.idFromLocation(u), "application/json", KcAdmin.DEFAULT_TIMEOUT);
        Resp member = invite("m4-miembro@acme.test");
        int toMember = mail.awaitMessagesTo("m4-miembro@acme.test", 1, 2000).size();
        Results.log("s3-observado.txt", "M4 1.º " + first + " | 2.º " + again + " | correos m4=" + pending
                + " | agregar miembro " + add.status() + " | invitar a miembro " + member + " | correos miembro=" + toMember);
        assertAll(
                () -> assertEquals(204, first.status()),
                () -> assertEquals(409, again.status(), "K3-04: invitación pendiente → 409: " + again),
                () -> assertEquals(1, pending, "K3-04: sin correo nuevo por la 2.ª invitación"),
                () -> assertEquals(201, add.status()),
                () -> assertEquals(409, member.status(), "K3-04: ya es miembro → 409: " + member),
                () -> assertEquals(0, toMember, "K3-04: ningún correo al miembro"));
    }

    @Test
    @DisplayName("M5 negativo: email inválido → 400, ningún correo y ninguna fila en ORG_INVITATION")
    void m5() {
        Resp r = invite("no-es-email");
        sleep(1000);
        int msgs = mail.messages().size();
        long rows = db.count("SELECT count(*) FROM org_invitation WHERE organization_id = ?", orgId);
        Results.log("s3-observado.txt", "M5 invite " + r + " | correos=" + msgs + " | filas=" + rows);
        assertAll(
                () -> assertEquals(400, r.status(), "K3-05: " + r),
                () -> assertEquals(0, msgs, "K3-05: 0 correos"),
                () -> assertEquals(0, rows, "K3-05: 0 filas"));
    }

    // ---------------------------------------------------------------- fallas de la parte y del conector

    @ParameterizedTest(name = "M6 [{0}]")
    @ValueSource(strings = {"rechaza", "no_esta", "conexion_cortada"})
    @DisplayName("M6 falla: SMTP rechaza / no está / corta la conexión → 500 sin invitación pendiente; el reintento entrega")
    void m6(String mode) {
        String email = "m6-" + mode.replace('_', '-') + "@acme.test";
        switch (mode) {
            case "rechaza" -> mail.rejectRecipients(550);                    // la parte responde con error
            case "no_esta" -> io(() -> env.smtpProxy().disable());           // conexión rechazada
            case "conexion_cortada" -> io(() -> env.smtpProxy().toxics().resetPeer("m6-reset", ToxicDirection.UPSTREAM, 0));
            default -> throw new IllegalArgumentException(mode);
        }
        Resp failed = invite(email);
        long rowsAfterFailure = db.count("SELECT count(*) FROM org_invitation WHERE organization_id = ? AND email = ?", orgId, email);
        int mailsDuringFailure = mail.messagesTo(email).size();
        env.resetFaults();
        Resp retry = invite(email);
        int mailsAfterRetry = mail.awaitMessagesTo(email, 1, 5000).size();
        Results.log("s3-observado.txt", "M6 [" + mode + "] con falla: " + failed + " | filas ORG_INVITATION tras el 500="
                + rowsAfterFailure + " | correos=" + mailsDuringFailure + " || reintento sano: " + retry + " | correos=" + mailsAfterRetry);
        assertAll(
                () -> assertEquals(500, failed.status(), "K3-06: " + failed),
                () -> assertEquals("Failed to send invite email", failed.errorMessage(), "K3-06: errorMessage"),
                () -> assertEquals(0, rowsAfterFailure, "K3-07: no debe quedar invitación pendiente tras el fallo"),
                () -> assertEquals(204, retry.status(), "K3-07: el reintento con el SMTP sano debe dar 204 (no 409): " + retry),
                () -> assertEquals(1, mailsAfterRetry, "K3-07: el reintento entrega el correo"));
    }

    @Test
    @DisplayName("M7 falla/tiempo: SMTP que no responde → 500 en ≤ timeout del realm (2 s) + 5 s; ningún correo")
    void m7() {
        int timeout = "E3.2".equals(Results.experiment()) ? 30000 : SMTP_TIMEOUT_MS;
        Resp put = kc.put("/admin/realms/" + realm, KcAdmin.obj().set("smtpServer", smtp(timeout)));
        assertEquals(204, put.status(), "configurar timeouts SMTP: " + put);
        io(() -> env.smtpProxy().toxics().timeout("m7-timeout", ToxicDirection.DOWNSTREAM, 0));
        Resp r = kc.send("POST", orgs() + "/" + orgId + "/members/invite-user", "email=m7%40acme.test",
                "application/x-www-form-urlencoded", Duration.ofSeconds(45));
        env.resetFaults();
        int msgs = mail.messagesTo("m7@acme.test").size();
        Results.log("s3-observado.txt", "M7 timeouts SMTP del realm=" + timeout + " ms, SMTP sin respuesta: invite " + r
                + " | límite " + M7_LIMIT_MS + " ms | correos=" + msgs);
        assertAll(
                () -> assertEquals(500, r.status(), "K3-06/K3-08: " + r),
                () -> assertTrue(r.ms() <= M7_LIMIT_MS, "K3-08: respuesta en ≤ " + M7_LIMIT_MS + " ms, observado " + r.ms() + " ms"),
                () -> assertEquals(0, msgs, "K3-08: ningún correo"));
    }

    @Test
    @DisplayName("M8 límite cruzado K3+K1: redirectUrl de 2048 → nunca un correo enviado sin su fila en ORG_INVITATION")
    void m8() {
        String prefix = "https://acme.test/";
        String url = prefix + "r".repeat(2048 - prefix.length());
        Resp o = kc.post(orgs(), KcAdmin.obj().put("name", "m8").put("alias", "m8").put("redirectUrl", url));
        assertEquals(201, o.status(), "org con redirectUrl de 2048: " + o);
        String org8 = KcAdmin.idFromLocation(o);
        // La doc pide que la URL esté entre los redirect URIs válidos de `account` (managing-organization.adoc:47).
        // Registrarla tal cual choca con REDIRECT_URIS.VALUE VARCHAR(255): se registra lo observado y se usa un comodín.
        Resp exact = allowRedirectOnAccountClient(url);
        Resp wildcard = allowRedirectOnAccountClient(prefix + "*");
        assertEquals(204, wildcard.status(), "registrar el comodín " + prefix + "* en account: " + wildcard);
        Results.log("s3-observado.txt", "M8 registrar la redirectUrl exacta (2048) en account: " + exact
                + " | registrar el comodín " + prefix + "*: " + wildcard.status());
        Resp r = kc.form(orgs() + "/" + org8 + "/members/invite-user", Map.of("email", "m8@acme.test"));
        int mails = mail.awaitMessagesTo("m8@acme.test", 1, 3000).size();
        List<Map<String, Object>> rows = db.rows("SELECT char_length(invite_link) AS len FROM org_invitation WHERE organization_id = ?", org8);
        String sentLinkLen = mails == 0 ? "-" : String.valueOf(onlyLink("m8@acme.test").length());
        Results.log("s3-observado.txt", "M8 invite " + r + " | correos=" + mails + " (largo del enlace enviado=" + sentLinkLen
                + ") | filas ORG_INVITATION=" + rows);
        assertAll(
                () -> assertTrue(mails <= rows.size(), "K3-09: se envió un correo cuya invitación no quedó guardada (correos="
                        + mails + ", filas=" + rows.size() + ", respuesta " + r.status() + ")"),
                () -> assertTrue(rows.stream().allMatch(x -> ((Number) x.get("len")).intValue() <= 2048), "K1-04: INVITE_LINK ≤ 2048"),
                () -> assertTrue(r.status() == 204 ? rows.size() == 1 && mails == 1 : rows.isEmpty() && mails == 0,
                        "K3-09: o 204 con 1 fila y 1 correo, o rechazo sin fila ni correo; observado " + r.status()
                                + ", filas=" + rows.size() + ", correos=" + mails));
    }

    // ---------------------------------------------------------------- utilidades

    private Resp invite(String email) {
        return kc.form(orgs() + "/" + orgId + "/members/invite-user", Map.of("email", email));
    }

    private String orgs() {
        return "/admin/realms/" + realm + "/organizations";
    }

    /** smtpServer del realm hacia Mailpit a través de Toxiproxy (E3.1: puerto sin servidor). */
    private static ObjectNode smtp(Integer timeoutMs) {
        String port = "E3.1".equals(Results.experiment()) ? "8699" : "8667";
        ObjectNode s = KcAdmin.obj().put("host", "toxiproxy").put("port", port).put("from", "noreply@team-f.test")
                .put("fromDisplayName", "Team F IT");
        if (timeoutMs != null) {
            s.put("timeout", String.valueOf(timeoutMs)).put("connectionTimeout", String.valueOf(timeoutMs))
                    .put("writeTimeout", String.valueOf(timeoutMs));
        }
        return s;
    }

    private Resp allowRedirectOnAccountClient(String url) {
        JsonNode client = kc.get("/admin/realms/" + realm + "/clients?clientId=account").json().get(0);
        ObjectNode c = (ObjectNode) client;
        ArrayNode uris = c.withArray("redirectUris");
        uris.add(url);
        return kc.put("/admin/realms/" + realm + "/clients/" + c.path("id").asText(), c);
    }

    private String onlyLink(String address) {
        List<JsonNode> got = mail.awaitMessagesTo(address, 1, 5000);
        assertEquals(1, got.size(), "se esperaba 1 correo para " + address);
        return mail.firstLink(got.get(0).path("ID").asText());
    }

    private static String oneLine(String s) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private interface Io {
        void run() throws java.io.IOException;
    }

    private static void io(Io r) {
        try {
            r.run();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
