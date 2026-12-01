package team.f.it.smoke;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * SM-3: Playwright (Chromium headless, dentro del contenedor `it`) abre la interfaz web de un
 * Mailpit efímero por su URL mapeada y lee un texto. Para que el texto no sea solo el título
 * estático, antes se entrega un correo por SMTP (puerto mapeado aleatorio) y se busca su asunto.
 */
@Tag("smoke")
class Sm3PlaywrightMailpitTest {

    private static final DockerImageName MAILPIT = DockerImageName.parse(System.getProperty("image.mailpit"));
    private static final int SMTP = 1025; // puertos INTERNOS del contenedor Mailpit
    private static final int HTTP = 8025;

    @Test
    @DisplayName("SM-3 Playwright lee la UI de Mailpit efímero por su URL mapeada")
    void sm3() throws Exception {
        try (GenericContainer<?> mailpit = new GenericContainer<>(MAILPIT)
                .withExposedPorts(SMTP, HTTP)
                .waitingFor(Wait.forHttp("/api/v1/info").forPort(HTTP).withStartupTimeout(Duration.ofSeconds(60)))) {
            mailpit.start();
            String subject = "SM-3 asunto " + System.nanoTime();
            sendMail(mailpit.getHost(), mailpit.getMappedPort(SMTP), subject);

            String url = "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(HTTP) + "/";
            try (Playwright pw = Playwright.create();
                 Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
                Page page = browser.newPage();
                page.navigate(url);
                page.getByText(subject).first().waitFor(new Locator.WaitForOptions().setTimeout(15000));
                String title = page.title();
                String body = page.locator("body").innerText();
                page.screenshot(new Page.ScreenshotOptions().setPath(SmokeEvidence.dir().resolve("smoke-SM3.png")));
                assertTrue(title.contains("Mailpit"), "título: " + title);
                assertTrue(body.contains(subject), "la UI debe mostrar el asunto entregado por SMTP");
                SmokeEvidence.append("smoke-SM3.txt", "chromium " + browser.version() + " abrió " + url
                        + " título=\"" + title + "\" y encontró el asunto \"" + subject + "\" (captura smoke-SM3.png)");
            }
        }
    }

    /** Cliente SMTP mínimo (sin librerías): basta para el smoke; los casos reales usan Keycloak. */
    private static void sendMail(String host, int port, String subject) throws Exception {
        try (Socket s = new Socket(host, port)) {
            s.setSoTimeout(10000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = s.getOutputStream();
            expect(in, "220");
            String[][] steps = {
                {"HELO it", "250"}, {"MAIL FROM:<it@team-f.test>", "250"},
                {"RCPT TO:<dest@team-f.test>", "250"}, {"DATA", "354"},
                {"Subject: " + subject + "\r\n\r\ncuerpo\r\n.", "250"}, {"QUIT", "221"}};
            for (String[] step : steps) {
                out.write((step[0] + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                expect(in, step[1]);
            }
        }
    }

    private static void expect(BufferedReader in, String code) throws Exception {
        String line;
        do {
            line = in.readLine();
            if (line == null) throw new IllegalStateException("SMTP cerró la conexión esperando " + code);
        } while (line.length() > 3 && line.charAt(3) == '-');
        if (!line.startsWith(code)) throw new IllegalStateException("SMTP esperaba " + code + " y recibió: " + line);
    }
}
