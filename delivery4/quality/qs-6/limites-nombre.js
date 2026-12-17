// QS-6, ensayo 1: los 4 casos de la medida (crear y editar, con 255 y 256 caracteres).
//   docker compose run --rm k6 run qs-6/limites-nombre.js          (exit 0 = 4 de 4)
import http from "k6/http";
import { check } from "k6";

const BASE = __ENV.BASE_URL;
export const options = { iterations: 1, thresholds: { checks: ["rate==1"] } };
const sufijo = Date.now().toString(36);
const nombre = (n, letra) => (letra + sufijo).padEnd(n, "x");
const ver = (caso, r) => console.log(`${caso}: ${r.status} ${(r.body || "").slice(0, 160)}`);

export default function () {
  const token = http.post(`${BASE}/realms/master/protocol/openid-connect/token`,
    { grant_type: "password", client_id: "admin-cli", username: "admin", password: "admin" }).json("access_token");
  const params = { headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" } };
  const orgs = `${BASE}/admin/realms/team-f/organizations`;
  const cuantas = () => http.get(`${orgs}/count`, params).json();
  const rechazo = (r) => r.status === 400 && Boolean(r.json("errorMessage"));
  // alias corto y explícito: el límite que se prueba es solo el del nombre
  const crear = (name, alias) => http.post(orgs, JSON.stringify({ name, alias }), params);

  const c255 = crear(nombre(255, "a"), `qs6-a-${sufijo}`);
  ver("crear 255", c255);
  check(c255, { "crear con 255: 201": (r) => r.status === 201 });

  const antes = cuantas();
  const c256 = crear(nombre(256, "b"), `qs6-b-${sufijo}`);
  ver("crear 256", c256);
  check(c256, { "crear con 256: 400 con mensaje y nada creado": (r) => rechazo(r) && cuantas() === antes });

  const url = c255.headers["Location"];
  const org = http.get(url, params).json();
  const editar = (name) => http.put(url, JSON.stringify({ ...org, name }), params);
  const e255 = editar(nombre(255, "c"));
  ver("editar 255", e255);
  check(e255, { "editar con 255: 204 y guardado": (r) => r.status === 204 && http.get(url, params).json("name") === nombre(255, "c") });

  const e256 = editar(nombre(256, "d"));
  ver("editar 256", e256);
  check(e256, { "editar con 256: 400 con mensaje y sin cambios": (r) => rechazo(r) && http.get(url, params).json("name") === nombre(255, "c") });
  http.del(url, null, params);
}
