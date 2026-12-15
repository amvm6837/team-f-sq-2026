package team.f.it.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Driver HTTP de la Admin REST de un Keycloak (rol del llamador aún no integrado en la estrategia
 * bottom-up: la Admin UI). Obtiene el token de admin del realm {@code master} y lo renueva antes
 * de que venza (60 s por defecto). No interpreta respuestas: devuelve código, cuerpo, cabeceras y
 * tiempo medido con reloj monotónico, para que el test compare contra el contrato.
 */
public final class KcAdmin {

    public static final ObjectMapper JSON = new ObjectMapper();
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);

    private final String base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private String token;
    private long tokenAt;

    public KcAdmin(String base) {
        this.base = base;
    }

    public String base() {
        return base;
    }

    /** Respuesta observada. {@code status == -1}: el cliente agotó su tiempo sin respuesta. */
    public record Resp(int status, String body, HttpHeaders headers, long ms) {
        public JsonNode json() {
            try {
                return JSON.readTree(body);
            } catch (Exception e) {
                throw new AssertionError("cuerpo no es JSON (" + status + "): " + body, e);
            }
        }

        public String errorMessage() {
            try {
                return JSON.readTree(body).path("errorMessage").asText(null);
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public String toString() {
            String b = body == null ? "" : body.length() > 300 ? body.substring(0, 300) + "…" : body;
            return status + " en " + ms + " ms " + b;
        }
    }

    /** Fuerza un token nuevo (antes de inyectar una falla que pueda impedir emitirlo). */
    public synchronized String freshToken() {
        String form = "grant_type=password&client_id=admin-cli&username=" + Env.ADMIN
                + "&password=" + URLEncoder.encode(Env.ADMIN_PW, StandardCharsets.UTF_8);
        Resp r = raw(HttpRequest.newBuilder(URI.create(base + "/realms/master/protocol/openid-connect/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)), DEFAULT_TIMEOUT);
        if (r.status() != 200) throw new IllegalStateException("token de admin: " + r);
        token = r.json().path("access_token").asText();
        tokenAt = System.nanoTime();
        return token;
    }

    private synchronized String token() {
        if (token == null || System.nanoTime() - tokenAt > Duration.ofSeconds(30).toNanos()) freshToken();
        return token;
    }

    public Resp get(String path) {
        return send("GET", path, null, null, DEFAULT_TIMEOUT);
    }

    public Resp post(String path, Object json) {
        return send("POST", path, json, "application/json", DEFAULT_TIMEOUT);
    }

    public Resp put(String path, Object json) {
        return send("PUT", path, json, "application/json", DEFAULT_TIMEOUT);
    }

    /** {@code application/x-www-form-urlencoded}, el tipo que declara la Admin REST para las invitaciones. */
    public Resp form(String path, java.util.Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        fields.forEach((k, v) -> sb.append(sb.length() == 0 ? "" : "&").append(URLEncoder.encode(k, StandardCharsets.UTF_8))
                .append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return send("POST", path, sb.toString(), "application/x-www-form-urlencoded", DEFAULT_TIMEOUT);
    }

    /** Id del recurso creado, tomado de la cabecera {@code Location}. */
    public static String idFromLocation(Resp r) {
        String loc = r.headers().firstValue("Location").orElseThrow(() -> new AssertionError("falta Location en " + r));
        return loc.substring(loc.lastIndexOf('/') + 1);
    }

    public Resp delete(String path) {
        return send("DELETE", path, null, null, DEFAULT_TIMEOUT);
    }

    /** {@code body}: String = cuerpo literal; otro objeto = se serializa a JSON. */
    public Resp send(String method, String path, Object body, String contentType, Duration timeout) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).header("Authorization", "Bearer " + token());
        if (contentType != null) b.header("Content-Type", contentType);
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : write(body), StandardCharsets.UTF_8));
        return raw(b, timeout);
    }

    private Resp raw(HttpRequest.Builder b, Duration timeout) {
        long t0 = System.nanoTime();
        try {
            HttpResponse<String> r = http.send(b.timeout(timeout).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resp(r.statusCode(), r.body(), r.headers(), (System.nanoTime() - t0) / 1_000_000);
        } catch (HttpTimeoutException e) {
            return new Resp(-1, "sin respuesta en " + timeout.toMillis() + " ms", HttpHeaders.of(java.util.Map.of(), (x, y) -> true),
                    (System.nanoTime() - t0) / 1_000_000);
        } catch (Exception e) {
            throw new IllegalStateException(e.getClass().getSimpleName() + " llamando a Keycloak: " + e.getMessage(), e);
        }
    }

    /** Realm nuevo y aislado; {@code id = nombre} para que el oráculo filtre por {@code REALM_ID}. */
    public void createRealm(String realm) {
        createRealm(realm, JSON.createObjectNode());
    }

    /** Igual que {@link #createRealm(String)}, con campos extra de {@code RealmRepresentation} (p. ej. {@code smtpServer}). */
    public void createRealm(String realm, ObjectNode extra) {
        ObjectNode rep = JSON.createObjectNode().put("id", realm).put("realm", realm).put("enabled", true)
                .put("organizationsEnabled", true);
        rep.setAll(extra);
        Resp r = post("/admin/realms", rep);
        if (r.status() != 201) throw new IllegalStateException("crear realm " + realm + ": " + r);
    }

    public void deleteRealm(String realm) {
        Resp r = delete("/admin/realms/" + realm);
        if (r.status() != 204 && r.status() != 404) throw new IllegalStateException("borrar realm " + realm + ": " + r);
    }

    public static ObjectNode obj() {
        return JSON.createObjectNode();
    }

    private static String write(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
