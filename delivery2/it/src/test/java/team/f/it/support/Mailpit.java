package team.f.it.support;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Oráculo al otro lado de K3: la API REST de Mailpit ({@code /api/v1}). Lista lo que llegó por
 * SMTP, lee cuerpos y vacía el buzón (aislamiento entre tests).
 */
public final class Mailpit {

    private final String base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public Mailpit(String base) {
        this.base = base;
    }

    public JsonNode info() {
        return getJson("/api/v1/info");
    }

    /** Vacía el buzón (aislamiento entre tests). Antes registra lo que había (cobertura de K3, REQ-12). */
    public void deleteAll() {
        snapshot("antes-de-vaciar");
        call(HttpRequest.newBuilder(URI.create(base + "/api/v1/messages")).DELETE(), 200);
    }

    /**
     * Registra en {@code k3-mensajes.tsv} cada mensaje del buzón con su tipo de plantilla:
     * invitación con enlace de registro, invitación con action token (usuario existente),
     * verificación de email u otro.
     */
    public void snapshot(String when) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode m : messages()) {
            String subject = m.path("Subject").asText();
            String text = message(m.path("ID").asText()).path("Text").asText();
            String kind = subject.startsWith("Invitation")
                    ? (text.contains("/protocol/openid-connect/registrations") ? "invitacion-registro"
                    : text.contains("/login-actions/action-token") ? "invitacion-usuario-existente" : "invitacion-otro")
                    : subject.toLowerCase().contains("verif") ? "verificacion-email" : "otro";
            String to = m.path("To").isArray() && !m.path("To").isEmpty() ? m.path("To").get(0).path("Address").asText() : "?";
            sb.append(when).append('\t').append(kind).append('\t').append(to).append('\t').append(subject).append('\n');
        }
        if (sb.length() > 0) Results.appendRaw("k3-mensajes.tsv", sb.toString());
    }

    /** Resumen de todos los mensajes (más recientes primero). */
    public List<JsonNode> messages() {
        List<JsonNode> out = new ArrayList<>();
        getJson("/api/v1/messages?limit=500").path("messages").forEach(out::add);
        return out;
    }

    /** Mensajes cuyo destinatario es exactamente {@code address} (sin distinguir mayúsculas). */
    public List<JsonNode> messagesTo(String address) {
        String q = URLEncoder.encode("to:\"" + address + "\"", StandardCharsets.UTF_8);
        List<JsonNode> out = new ArrayList<>();
        getJson("/api/v1/search?query=" + q).path("messages").forEach(out::add);
        return out;
    }

    /**
     * Falla "la parte rechaza": Mailpit responde {@code code} a RCPT TO con probabilidad 100 %
     * (API chaos de Mailpit; requiere {@code MP_ENABLE_CHAOS=true}, que pone {@link Env}).
     */
    public void rejectRecipients(int code) {
        String body = "{\"Recipient\":{\"ErrorCode\":" + code + ",\"Probability\":100}}";
        call(HttpRequest.newBuilder(URI.create(base + "/api/v1/chaos")).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)), 200);
    }

    public void resetChaos() {
        String body = "{\"Sender\":{\"ErrorCode\":451,\"Probability\":0},\"Recipient\":{\"ErrorCode\":451,\"Probability\":0},"
                + "\"Authentication\":{\"ErrorCode\":535,\"Probability\":0}}";
        call(HttpRequest.newBuilder(URI.create(base + "/api/v1/chaos")).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)), 200);
    }

    /** Espera hasta {@code timeoutMs} a que lleguen {@code n} mensajes para {@code address} y devuelve lo que haya. */
    public List<JsonNode> awaitMessagesTo(String address, int n, long timeoutMs) {
        long t0 = System.nanoTime();
        List<JsonNode> l = messagesTo(address);
        while (l.size() < n && (System.nanoTime() - t0) / 1_000_000 < timeoutMs) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            l = messagesTo(address);
        }
        return l;
    }

    /** Primer enlace http(s) del cuerpo de texto de un mensaje. */
    public String firstLink(String messageId) {
        String text = message(messageId).path("Text").asText();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+").matcher(text);
        if (!m.find()) throw new AssertionError("el correo no contiene un enlace: " + text);
        return m.group().replaceAll("[)>.,]+$", "");
    }

    /** Mensaje completo (incluye {@code Text}, {@code HTML}, {@code To}). */
    public JsonNode message(String id) {
        return getJson("/api/v1/message/" + id);
    }

    private JsonNode getJson(String path) {
        String body = call(HttpRequest.newBuilder(URI.create(base + path)).GET(), 200);
        try {
            return KcAdmin.JSON.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException("Mailpit devolvió algo que no es JSON: " + body, e);
        }
    }

    private String call(HttpRequest.Builder b, int expected) {
        try {
            HttpResponse<String> r = http.send(b.timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != expected) throw new IllegalStateException("Mailpit " + r.statusCode() + ": " + r.body());
            return r.body();
        } catch (Exception e) {
            throw new IllegalStateException("Mailpit: " + e.getMessage(), e);
        }
    }
}
