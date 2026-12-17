// QS-6b: un dato nuevo en la organización. Los 4 casos: crear, editar, leer y rechazar 256 caracteres.
//   docker compose run --rm -e CAMPO=contactEmail k6 run qs-6/campo-nuevo.js
//   docker compose run --rm -e CAMPO=telefonoContacto -e COMO=atributo k6 run qs-6/campo-nuevo.js
// COMO=campo: propiedad propia de la representación. COMO=atributo: dentro de `attributes` (táctica).
import http from "k6/http";
import { check } from "k6";

const BASE = __ENV.BASE_URL;
const CAMPO = __ENV.CAMPO || "contactEmail";
const ATRIBUTO = __ENV.COMO === "atributo";
export const options = { iterations: 1, thresholds: { checks: ["rate==1"] } };
const sufijo = Date.now().toString(36);

const con = (org, valor) =>
  JSON.stringify(ATRIBUTO ? { ...org, attributes: { ...org.attributes, [CAMPO]: [valor] } } : { ...org, [CAMPO]: valor });
const leer = (org) => (ATRIBUTO ? (org.attributes || {})[CAMPO] || [] : [org[CAMPO]])[0];
const ver = (caso, r) => console.log(`${caso}: ${r.status} ${(r.body || "").slice(0, 160)}`);

export default function () {
  const token = http.post(`${BASE}/realms/master/protocol/openid-connect/token`,
    { grant_type: "password", client_id: "admin-cli", username: "admin", password: "admin" }).json("access_token");
  const params = { headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" } };
  const orgs = `${BASE}/admin/realms/team-f/organizations`;

  const crear = http.post(orgs, con({ name: `qs6b-${sufijo}` }, "uno"), params);
  ver("crear", crear);
  if (!check(crear, { "crear con el dato: 201": (r) => r.status === 201 })) return;
  const url = crear.headers["Location"];
  const org = http.get(url, params).json();
  check(org, { "leer devuelve lo creado": (o) => leer(o) === "uno" });

  const editar = http.put(url, con(org, "dos"), params);
  ver("editar", editar);
  check(editar, { "editar el dato: 204 y guardado": (r) => r.status === 204 && leer(http.get(url, params).json()) === "dos" });

  const largo = http.put(url, con(org, "x".repeat(256)), params);
  ver("editar con 256", largo);
  check(largo, { "256 caracteres: 400 con mensaje y sin cambios":
    (r) => r.status === 400 && Boolean(r.json("errorMessage")) && leer(http.get(url, params).json()) === "dos" });
  http.del(url, null, params);
}
