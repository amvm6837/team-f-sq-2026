// REQ-00: ¿la base es la que suponen los escenarios? Datos, configuración y acceso por el punto de entrada.
//   docker compose run --rm k6 run base/verificar.js        (exit 0 = base correcta)
import http from "k6/http";
import encoding from "k6/encoding";
import { check } from "k6";

const BASE = __ENV.BASE_URL;
const USUARIOS = Number(__ENV.USUARIOS || 1000);
export const options = { iterations: 1, thresholds: { checks: ["rate==1"] } };

const token = (realm, form) =>
  http.post(`${BASE}/realms/${realm}/protocol/openid-connect/token`, { grant_type: "password", ...form });
const claims = (jwt) => JSON.parse(encoding.b64decode(jwt.split(".")[1], "rawurl", "s"));

export default function () {
  const admin = token("master", { client_id: "admin-cli", username: "admin", password: "admin" });
  if (!check(admin, { "el admin inicia sesión": (r) => r.status === 200 })) return;
  const get = (path) =>
    http.get(`${BASE}/admin/realms/team-f${path}`, { headers: { Authorization: `Bearer ${admin.json("access_token")}` } });

  check(get("/users/count"), { [`hay exactamente ${USUARIOS} usuarios`]: (r) => r.json() === USUARIOS });
  check(get("/organizations/count"), { "hay exactamente 100 organizaciones": (r) => r.json() === 100 });
  const org = get("/organizations?search=org-001&exact=true").json()[0];
  check(get(`/organizations/${org.id}/members/count`), {
    "org-001 tiene 10 miembros": (r) => r.json() === 10 });
  check(get(`/organizations/${org.id}`), { "org-001 tiene plan=premium": (r) => r.json("attributes.plan.0") === "premium" });
  // FUERZA_BRUTA=true lo pone el overlay de la táctica de QS-3: entonces se comprueba que esté activa.
  const protegida = __ENV.FUERZA_BRUTA === "true";
  check(get(""), { [`fuerza bruta ${protegida ? "protegida (táctica de QS-3)" : "sin proteger (valor por defecto)"}`]:
    (r) => r.json("bruteForceProtected") === protegida });

  const login = token("team-f", { client_id: "sq-login", username: "miembro-00001", password: "Secreta-123",
    scope: "openid organization" });
  check(login, { "un miembro inicia sesión": (r) => r.status === 200 });
  check(claims(login.json("access_token")), {
    "el emisor es el punto de entrada": (c) => c.iss === `${BASE}/realms/team-f`,
    "el token trae su organización": (c) => JSON.stringify(c.organization).includes("org-001") });
  check(http.get(`${BASE}/realms/team-f/protocol/openid-connect/userinfo`,
    { headers: { Authorization: `Bearer ${login.json("access_token")}` } }), { "userinfo responde": (r) => r.status === 200 });
  check(token("team-f", { grant_type: "refresh_token", client_id: "sq-login", refresh_token: login.json("refresh_token") }),
    { "el token se renueva": (r) => r.status === 200 });
  // 400, no 401: changes-26_6_0.adoc:213-215
  check(token("team-f", { client_id: "sq-login", username: "miembro-00001", password: "mala" }),
    { "una contraseña mala se rechaza": (r) => r.status === 400 && r.json("error") === "invalid_grant" });
}
