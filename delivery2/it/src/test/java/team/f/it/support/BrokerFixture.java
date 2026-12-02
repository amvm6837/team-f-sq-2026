package team.f.it.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import team.f.it.support.KcAdmin.Resp;

/**
 * Configuración fijada de K4 (REQ-08), compartida por S4 y los flujos B# (REQ-10): IdP corporativo
 * (realm {@code corp} en el 2.º Keycloak) y, en el realm consumidor, el IdP {@code corp}, la
 * organización {@code acme} con el dominio {@code acme.test} vinculado al IdP, auto-membership
 * UNMANAGED y el modo de review profile. Canales según el spike ({@code results/s4-spike/spike-canales.md}):
 * {@code authorizationUrl} e {@code issuer} por la URL del navegador; {@code tokenUrl}/{@code jwksUrl}
 * por Toxiproxy ({@code toxiproxy:8668 → idp:8080}); {@code userinfo} desactivado.
 *
 * <p>Experimentos: E4.1 (sin dominio), E4.2 (back-channel por la URL del navegador), E4.4
 * (front-channel por el alias interno).
 */
public final class BrokerFixture {

    public static final String IDP_REALM = "corp", IDP_ALIAS = "corp", CLIENT = "corp-broker", SECRET = "broker-secret-test-only";
    public static final String PASSWORD = "Passw0rd-test-only";

    private BrokerFixture() {}

    /** Realm {@code corp} y cliente OIDC confidencial en el IdP (una vez por IdP). */
    public static void ensureIdpRealm(KcAdmin idp) {
        if (idp.get("/admin/realms/" + IDP_REALM).status() == 404) {
            idp.post("/admin/realms", KcAdmin.obj().put("realm", IDP_REALM).put("enabled", true));
            Resp c = idp.post("/admin/realms/" + IDP_REALM + "/clients", KcAdmin.obj().put("clientId", CLIENT)
                    .put("secret", SECRET).put("publicClient", false).put("standardFlowEnabled", true)
                    .set("redirectUris", KcAdmin.JSON.createArrayNode().add("*")));
            assertEquals(201, c.status(), "cliente OIDC del broker en el IdP: " + c);
        }
    }

    /** Cliente público {@code app} del realm consumidor, que inicia el login (sin PKCE obligatorio). */
    public static void createAppClient(KcAdmin kc, String realm) {
        Resp app = kc.post("/admin/realms/" + realm + "/clients", KcAdmin.obj().put("clientId", "app").put("publicClient", true)
                .put("standardFlowEnabled", true).set("redirectUris", KcAdmin.JSON.createArrayNode().add("*")));
        assertEquals(201, app.status(), "cliente app: " + app);
    }

    public static void idpUser(KcAdmin idp, String email, boolean verified) {
        Resp u = idp.post("/admin/realms/" + IDP_REALM + "/users", KcAdmin.obj().put("username", email).put("email", email)
                .put("emailVerified", verified).put("firstName", "Nombre").put("lastName", "Apellido").put("enabled", true)
                .set("credentials", KcAdmin.JSON.createArrayNode().add(KcAdmin.obj().put("type", "password")
                        .put("value", PASSWORD).put("temporary", false))));
        assertTrue(u.status() == 201 || u.status() == 409, "usuario en el IdP: " + u);
    }

    /** URL de autorización del cliente {@code app} con {@code kc_idp_hint=corp}; vuelve a {@code /app-callback}. */
    public static String authUrl(Env env, String realm) {
        String cb = env.kcUrl() + "/realms/" + realm + "/app-callback";
        return env.kcUrl() + "/realms/" + realm + "/protocol/openid-connect/auth?client_id=app&response_type=code&scope=openid"
                + "&redirect_uri=" + URLEncoder.encode(cb, StandardCharsets.UTF_8) + "&kc_idp_hint=" + IDP_ALIAS;
    }

    /** Base del back-channel: alias interno por Toxiproxy (E4.2: la URL mapeada del navegador). */
    public static String backChannel(Env env) {
        return "E4.2".equals(Results.experiment()) ? env.idpUrl() : env.idpBackChannel();
    }

    /**
     * Configura el broker en el realm consumidor y devuelve el id de la organización {@code acme}.
     * {@code reviewProfile}: {@code on} (siempre, contexto IDP_REVIEW) o {@code missing}.
     */
    public static String setup(Env env, KcAdmin kc, String realm, String reviewProfile, boolean trustEmail) {
        // E4.4: el canal del navegador con el alias interno (que solo existe dentro de la red Docker).
        String front = ("E4.4".equals(Results.experiment()) ? "http://idp:8080" : env.idpUrl()) + "/realms/" + IDP_REALM + "/protocol/openid-connect";
        String back = backChannel(env) + "/realms/" + IDP_REALM + "/protocol/openid-connect";
        ObjectNode cfg = KcAdmin.obj()
                .put("authorizationUrl", front + "/auth")       // canal del navegador
                .put("tokenUrl", back + "/token")              // canal de Keycloak
                .put("jwksUrl", back + "/certs")
                .put("userInfoUrl", back + "/userinfo")
                // Spike: userinfo valida que el emisor del token coincida con el host por el que se le
                // llama (`Invalid token issuer`); por el alias interno nunca coincide. Los claims salen
                // del ID token (firmado, validado con jwksUrl).
                .put("disableUserInfo", "true")
                // Spike: el IdP fija `iss` con la URL del canal donde el usuario se autenticó (el
                // navegador), aunque el token se pida por el alias interno ("Wrong issuer from token").
                .put("issuer", env.idpUrl() + "/realms/" + IDP_REALM)
                .put("clientId", CLIENT).put("clientSecret", SECRET).put("clientAuthMethod", "client_secret_post")
                .put("validateSignature", "true").put("useJwksUrl", "true").put("syncMode", "IMPORT")
                .put("defaultScope", "openid email profile");
        Resp i = kc.post("/admin/realms/" + realm + "/identity-provider/instances", KcAdmin.obj().put("alias", IDP_ALIAS)
                .put("providerId", "oidc").put("enabled", true).put("trustEmail", trustEmail).put("hideOnLogin", false)
                .put("firstBrokerLoginFlowAlias", "first broker login").set("config", cfg));
        assertEquals(201, i.status(), "crear IdP: " + i);
        Resp o = kc.post("/admin/realms/" + realm + "/organizations", KcAdmin.obj().put("name", "acme").put("alias", "acme"));
        assertEquals(201, o.status(), "crear org: " + o);
        String orgId = KcAdmin.idFromLocation(o);
        Resp link = kc.send("POST", "/admin/realms/" + realm + "/organizations/" + orgId + "/identity-providers", IDP_ALIAS,
                "application/json", KcAdmin.DEFAULT_TIMEOUT);
        assertEquals(204, link.status(), "vincular IdP: " + link);
        if (!"E4.1".equals(Results.experiment())) {
            ObjectNode org = (ObjectNode) kc.get("/admin/realms/" + realm + "/organizations/" + orgId).json();
            org.set("domains", KcAdmin.JSON.createArrayNode().add(KcAdmin.obj().put("name", "acme.test").put("identityProviderAlias", IDP_ALIAS)));
            Resp d = kc.put("/admin/realms/" + realm + "/organizations/" + orgId, org);
            assertEquals(204, d.status(), "dominio acme.test → corp: " + d);
        }
        Resp lm = kc.put("/admin/realms/" + realm + "/organizations/" + orgId + "/identity-providers/" + IDP_ALIAS,
                KcAdmin.obj().put("autoMembership", true).put("membershipType", "UNMANAGED"));
        assertEquals(204, lm.status(), "auto-membership UNMANAGED: " + lm);
        JsonNode execs = kc.get("/admin/realms/" + realm + "/authentication/flows/first%20broker%20login/executions").json();
        for (JsonNode e : execs) {
            if ("idp-review-profile".equals(e.path("providerId").asText())) {
                String cfgId = e.path("authenticationConfig").asText();
                ObjectNode ac = (ObjectNode) kc.get("/admin/realms/" + realm + "/authentication/config/" + cfgId).json();
                ((ObjectNode) ac.get("config")).put("update.profile.on.first.login", reviewProfile);
                Resp r = kc.put("/admin/realms/" + realm + "/authentication/config/" + cfgId, ac);
                assertEquals(204, r.status(), "review profile=" + reviewProfile + ": " + r);
            }
        }
        return orgId;
    }
}
