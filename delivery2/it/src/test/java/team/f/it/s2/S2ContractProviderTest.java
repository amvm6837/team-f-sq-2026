package team.f.it.s2;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import team.f.it.support.Env;
import team.f.it.support.KcAdmin;
import team.f.it.support.KcAdmin.Resp;
import team.f.it.support.Results;
import team.f.it.support.Verdicts;

/**
 * S2 · contrato K2, <b>lado proveedor</b> (lab §6, "test_s3_contract.py"). Lee el MISMO archivo que
 * el lado consumidor ({@code contracts/organizations-api.json}, propiedad {@code contract}), construye
 * el estado del proveedor de cada interacción, reproduce la petición contra el Keycloak efímero tal
 * como la emite el cliente (incluido {@code multipart/form-data} en las invitaciones) y compara
 * código, cabeceras y cuerpo por tipo + reglas. El mensaje de fallo nombra la interacción y la ruta JSON.
 *
 * <p>Corre sin Node: el lado consumidor se verifica por separado (vitest, {@code scripts/s2-consumidor.sh}).
 * Aislamiento: un realm nuevo por interacción.
 */
@Tag("s2")
@ExtendWith(Verdicts.class)
class S2ContractProviderTest {

    private static Env env;
    private static KcAdmin kc;
    private static JsonNode contract;

    @BeforeAll
    static void env() throws IOException {
        env = Env.shared();
        kc = new KcAdmin(env.kcUrl());
    }

    static Stream<Arguments> interactions() throws IOException {
        Path p = Path.of(System.getProperty("contract", "../contracts/organizations-api.json"));
        contract = KcAdmin.JSON.readTree(Files.readString(p, StandardCharsets.UTF_8));
        List<Arguments> out = new ArrayList<>();
        contract.path("interactions").forEach(i -> out.add(Arguments.of(i.path("id").asText(), i.path("description").asText(), i)));
        return out.stream();
    }

    @ParameterizedTest(name = "{0} {1}", quoteTextArguments = false)
    @MethodSource("interactions")
    @DisplayName("S2 proveedor")
    void provider(String id, String description, JsonNode it) {
        String realm = "s2-" + id.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 6);
        Map<String, String> vars = new HashMap<>();
        vars.put("realm", realm);
        List<String> state = new ArrayList<>();
        it.path("providerState").forEach(s -> state.add(s.asText()));
        kc.createRealm(realm, state.contains("smtp")
                ? KcAdmin.obj().set("smtpServer", KcAdmin.obj().put("host", "toxiproxy").put("port", "8667").put("from", "noreply@team-f.test"))
                : KcAdmin.obj());
        try {
            buildState(realm, state, vars);
            Resp r = replay(it.path("request"), vars);
            List<String> problems = compare(it.path("response"), it, r, vars);
            Results.log("s2-observado.txt", id + " " + it.path("request").path("method").asText() + " "
                    + expand(it.path("request").path("path").asText(), vars) + " → " + r + (problems.isEmpty() ? "" : " | DISCREPANCIAS " + problems));
            assertTrue(problems.isEmpty(), "Contrato " + id + " (" + description + "): " + problems);
        } finally {
            kc.deleteRealm(realm);
        }
    }

    /** Estados del proveedor que declara el contrato. */
    private void buildState(String realm, List<String> state, Map<String, String> vars) {
        String orgs = "/admin/realms/" + realm + "/organizations";
        if (state.contains("org acme")) {
            Resp o = kc.post(orgs, KcAdmin.obj().put("name", "acme").put("alias", "acme")
                    .set("domains", KcAdmin.JSON.createArrayNode().add(KcAdmin.obj().put("name", "acme.test"))));
            must(201, o, "estado org acme");
            vars.put("id", KcAdmin.idFromLocation(o));
        }
        if (state.contains("org otra")) must(201, kc.post(orgs, KcAdmin.obj().put("name", "otra").put("alias", "otra")), "estado org otra");
        if (state.contains("usuario")) {
            Resp u = kc.post("/admin/realms/" + realm + "/users", KcAdmin.obj().put("username", "u-contrato")
                    .put("email", "u-contrato@acme.test").put("firstName", "U").put("lastName", "Contrato").put("enabled", true));
            must(201, u, "estado usuario");
            vars.put("userId", KcAdmin.idFromLocation(u));
        }
        if (state.contains("invitacion pendiente")) {
            must(204, kc.form(orgs + "/" + vars.get("id") + "/members/invite-user", Map.of("email", "pendiente@acme.test")), "estado invitación pendiente");
        }
    }

    /** Reproduce la petición del contrato con el formato con que la emite el consumidor. */
    private Resp replay(JsonNode req, Map<String, String> vars) {
        StringBuilder url = new StringBuilder(expand(req.path("path").asText(), vars));
        if (req.has("query")) {
            List<String> q = new ArrayList<>();
            req.path("query").fields().forEachRemaining(e -> q.add(e.getKey() + "=" + expand(e.getValue().asText(), vars)));
            url.append('?').append(String.join("&", q));
        }
        String method = req.path("method").asText();
        String ct = req.path("contentType").asText(null);
        if ("multipart/form-data".equals(ct)) {
            String boundary = "----contrato" + UUID.randomUUID().toString().replace("-", "");
            StringBuilder body = new StringBuilder();
            req.path("form").fields().forEachRemaining(e -> body.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(e.getKey()).append("\"\r\n\r\n")
                    .append(expand(e.getValue().asText(), vars)).append("\r\n"));
            body.append("--").append(boundary).append("--\r\n");
            return kc.send(method, url.toString(), body.toString(), "multipart/form-data; boundary=" + boundary, KcAdmin.DEFAULT_TIMEOUT);
        }
        if (req.has("text")) return kc.send(method, url.toString(), expand(req.path("text").asText(), vars), ct, KcAdmin.DEFAULT_TIMEOUT);
        if (req.has("body")) return kc.send(method, url.toString(), expand(req.path("body").toString(), vars), ct, KcAdmin.DEFAULT_TIMEOUT);
        return kc.send(method, url.toString(), null, null, KcAdmin.DEFAULT_TIMEOUT);
    }

    private List<String> compare(JsonNode exp, JsonNode it, Resp r, Map<String, String> vars) {
        List<String> problems = new ArrayList<>();
        int status = exp.path("status").asInt();
        if (r.status() != status) problems.add("estado " + r.status() + ", se esperaba " + status);
        it.path("headerRules").fields().forEachRemaining(h -> {
            String v = r.headers().firstValue(h.getKey()).orElse(null);
            if (v == null) problems.add("cabecera " + h.getKey() + ": falta");
            else if (!java.util.regex.Pattern.compile(h.getValue().asText()).matcher(v).find())
                problems.add("cabecera " + h.getKey() + ": \"" + v + "\" no cumple " + h.getValue().asText());
        });
        if (exp.has("body") && r.status() == status) {
            JsonNode actual;
            try {
                actual = KcAdmin.JSON.readTree(r.body());
            } catch (Exception e) {
                problems.add("$: el cuerpo no es JSON: " + r.body());
                return problems;
            }
            JsonNode expected;
            try {
                expected = KcAdmin.JSON.readTree(expand(exp.path("body").toString(), vars));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            problems.addAll(ContractMatcher.byType(expected, actual, "$"));
            problems.addAll(ContractMatcher.rules(it.path("rules"), actual));
        }
        return problems;
    }

    private static String expand(String s, Map<String, String> vars) {
        String out = s;
        for (Map.Entry<String, String> e : vars.entrySet()) out = out.replace("{" + e.getKey() + "}", e.getValue());
        return out;
    }

    private static void must(int status, Resp r, String what) {
        if (r.status() != status) throw new IllegalStateException(what + ": " + r);
    }
}
