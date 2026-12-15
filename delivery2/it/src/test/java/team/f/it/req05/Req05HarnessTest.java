package team.f.it.req05;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.containers.GenericContainer;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.Mailpit;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * REQ-05 · "Test vacío" del arnés: usa todos los fixtures (red, PostgreSQL, Toxiproxy, Keycloak,
 * Mailpit, IdP, Playwright) y comprueba que arrancan, que están conectados como dice el diseño y
 * que la limpieza por test funciona. No verifica ningún contrato: no es un caso de la tabla.
 * Que no queden contenedores vivos se comprueba fuera de la JVM (scripts/suite.sh, como SM-4).
 */
@Tag("req05")
@ExtendWith(Verdicts.class)
class Req05HarnessTest {

    @Test
    @DisplayName("REQ-05 arnés: todos los fixtures arrancan, K1 pasa por Toxiproxy y el realm por test se limpia")
    void harness() throws Exception {
        Env env = Env.shared();
        KcAdmin kc = new KcAdmin(env.kcUrl());
        kc.freshToken();

        // K1 entra por Toxiproxy: las conexiones de Keycloak a PostgreSQL vienen de la IP de Toxiproxy.
        String toxiIp = env.toxiproxyIp();
        List<String> clients = env.db().rows(
                "SELECT DISTINCT host(client_addr) AS ip FROM pg_stat_activity WHERE usename = 'kc' AND client_addr IS NOT NULL "
                        + "AND pid <> pg_backend_pid()").stream().map(r -> String.valueOf(r.get("ip"))).toList();
        Results.log("req05-arnes.txt", "conexiones de Keycloak a PostgreSQL desde " + clients + "; IP de Toxiproxy " + toxiIp);
        assertEquals(List.of(toxiIp), clients, "Keycloak debe llegar a PostgreSQL solo a través de Toxiproxy");

        // Toxiproxy: estado sano por defecto y reinicio de toxics entre tests.
        env.pgProxy().toxics().latency("req05-latencia", ToxicDirection.DOWNSTREAM, 1);
        assertEquals(1, env.pgProxy().toxics().getAll().size());
        env.resetFaults();
        assertTrue(env.pgProxy().toxics().getAll().isEmpty() && env.pgProxy().isEnabled(), "resetFaults() debe dejar el proxy sano");
        assertTrue(env.smtpProxy().isEnabled());

        // Realm por test: se crea, el oráculo lo ve en la BD, se borra y no queda rastro.
        String realm = "req05-" + UUID.randomUUID().toString().substring(0, 8);
        kc.createRealm(realm);
        assertEquals(1, env.db().count("SELECT count(*) FROM realm WHERE id = ?", realm));
        kc.deleteRealm(realm);
        assertEquals(0, env.db().count("SELECT count(*) FROM realm WHERE id = ?", realm));
        long residual = env.db().count("SELECT count(*) FROM realm WHERE name <> 'master'");
        Results.log("req05-arnes.txt", "realms distintos de master tras la limpieza: " + residual);
        assertEquals(0, residual, "no deben quedar realms residuales");

        // Mailpit: buzón vaciado y vacío.
        Mailpit mail = new Mailpit(env.mailpitUrl());
        mail.deleteAll();
        assertTrue(mail.messages().isEmpty());
        Results.log("req05-arnes.txt", "mailpit " + mail.info().path("Version").asText() + " en " + env.mailpitUrl() + ", buzón vacío");

        // IdP: 2.º Keycloak, emite token de admin propio.
        KcAdmin idp = new KcAdmin(env.idpUrl());
        assertFalse(idp.freshToken().isBlank());
        Results.log("req05-arnes.txt", "IdP en " + env.idpUrl() + " emite token de admin");

        // Playwright: navegador por clase, contexto nuevo por test (cookies limpias).
        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.navigate(env.kcUrl() + "/realms/master/account");
            page.locator("#username").waitFor();
            assertTrue(ctx.cookies().stream().anyMatch(c -> c.name.startsWith("AUTH_SESSION")), "el login crea su cookie de sesión");
            Results.log("req05-arnes.txt", "chromium " + browser.version() + " abrió el login de Keycloak: " + page.url());
        }

        List<String> names = env.containers().stream().map(GenericContainer::getDockerImageName).toList();
        Results.log("req05-arnes.txt", "contenedores del entorno: " + names);
        assertEquals(5, names.size(), "postgres, toxiproxy, mailpit, keycloak e idp");
    }
}
