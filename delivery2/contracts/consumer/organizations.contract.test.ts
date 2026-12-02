/**
 * S2 · contrato K2, LADO CONSUMIDOR (REQ-09; lab §6 "contract.test.jsx").
 *
 * Lee el MISMO archivo de contrato que el lado proveedor (variable CONTRACT). Para cada interacción:
 *   1. reemplaza fetch por un stub que responde lo que dice el contrato (estado, cabeceras, cuerpo);
 *   2. invoca el método REAL de KeycloakAdminClient.organizations (código fuente de
 *      keycloak/js/libs/keycloak-admin-client, sin copiarlo ni modificarlo);
 *   3. verifica que la PETICIÓN emitida coincide con la del contrato (método, ruta, query,
 *      Authorization, Content-Type, cuerpo JSON / texto / FormData) y que el RESULTADO se interpreta
 *      como el contrato dice (cuerpo, {id} desde Location, undefined en 404, error con errorMessage).
 *
 * Corre sin Keycloak. C-T verifica el tiempo (K2-16) con un fetch que nunca responde.
 * Está fuera de keycloak/js/apps/admin-ui para que ninguna corrida de vitest de D1 lo recoja.
 */
import { readFileSync } from "node:fs";
import { KeycloakAdminClient } from "../../../keycloak/js/libs/keycloak-admin-client/src/client.ts";

const contractPath = process.env.CONTRACT ?? "/workspace/delivery2/contracts/organizations-api.json";
const contract = JSON.parse(readFileSync(contractPath, "utf8"));
const ex = contract.examples;
const BASE = "http://keycloak.contrato";
const TOKEN = "token-de-prueba";
/** makeUpdateRequest: (query, payload); el resto, makeRequest: (payload). */
const UPDATE_METHODS = new Set(["updateById", "invite", "inviteExistingUser"]);

function expand(v: any): any {
  if (typeof v === "string") return v.replaceAll("{realm}", ex.realm).replaceAll("{id}", ex.id).replaceAll("{userId}", ex.userId);
  if (Array.isArray(v)) return v.map(expand);
  if (v && typeof v === "object") return Object.fromEntries(Object.entries(v).map(([k, x]) => [k, expand(x)]));
  return v;
}

type Seen = { url: URL; method: string; headers: Headers; body: any };

/** fetch falso: registra la petición y responde lo del contrato. */
function stubProvider(response: any): Seen[] {
  const seen: Seen[] = [];
  vi.stubGlobal("fetch", async (input: any, init: any = {}) => {
    seen.push({ url: new URL(String(input)), method: init.method ?? "GET", headers: new Headers(init.headers), body: init.body });
    const headers = new Headers();
    let body: string | null = null;
    if (response.body !== undefined) {
      body = JSON.stringify(expand(response.body));
      headers.set("content-type", "application/json");
    }
    for (const [k, v] of Object.entries(response.headers ?? {})) headers.set(k, BASE + expand(v as string));
    return new Response(response.status === 204 ? null : body, { status: response.status, headers });
  });
  return seen;
}

function callClient(client: KeycloakAdminClient, cc: any, req: any): Promise<any> {
  const args = expand(cc.args ?? {});
  let payload: any;
  if (cc.payload === "request.body") payload = expand(req.body);
  if (cc.payload === "formData") {
    payload = new FormData();
    for (const [k, v] of Object.entries(expand(req.form))) payload.append(k, v as string);
  }
  const fn = (client.organizations as any)[cc.method];
  if (typeof fn !== "function") throw new Error(`el cliente no tiene organizations.${cc.method}`);
  if (UPDATE_METHODS.has(cc.method)) return fn(args, payload);
  return fn(payload ? { ...args, ...payload } : args);
}

describe("S2 consumidor: keycloak-admin-client contra el contrato organizations-api.json", () => {
  afterEach(() => vi.unstubAllGlobals());

  for (const it_ of contract.interactions.filter((i: any) => (i.side ?? "both") !== "provider")) {
    it(`${it_.id} ${it_.description}`, async () => {
      const { request: req, response: res, clientCall: cc } = it_;
      const seen = stubProvider(res);
      const client = new KeycloakAdminClient({ baseUrl: BASE, realmName: ex.realm });
      client.setAccessToken(TOKEN);

      const outcome = callClient(client, cc, req);
      // --- resultado interpretado como dice el contrato
      if (cc.result === "error") {
        await expect(outcome, `${it_.id}: el error debe llevar el errorMessage del proveedor`).rejects.toMatchObject({
          message: expand(res.body).errorMessage,
          response: { status: res.status },
        });
      } else {
        const value = await outcome;
        if (cc.result === "body") expect(value, `${it_.id}: resultado`).toEqual(expand(res.body));
        else if (cc.result === "null") expect(value, `${it_.id}: 404 → null (catchNotFound)`).toBeNull();
        else if (typeof cc.result === "object") expect(value, `${it_.id}: resultado`).toEqual(expand(cc.result));
      }

      // --- petición emitida
      expect(seen, `${it_.id}: una sola petición`).toHaveLength(1);
      const s = seen[0];
      expect(s.method, `${it_.id}: método`).toBe(req.method);
      expect(s.url.pathname, `${it_.id}: ruta`).toBe(expand(req.path));
      for (const [k, v] of Object.entries(req.query ?? {})) {
        expect(s.url.searchParams.get(k), `${it_.id}: query ${k}`).toBe(expand(v));
      }
      expect(s.headers.get("authorization"), `${it_.id}: Authorization`).toBe(`Bearer ${TOKEN}`);
      if (req.contentType === "application/json") expect(s.headers.get("content-type"), `${it_.id}: Content-Type`).toBe("application/json");
      if (req.body) expect(JSON.parse(s.body), `${it_.id}: cuerpo JSON`).toEqual(expand(req.body));
      if (req.text) expect(s.body, `${it_.id}: cuerpo texto`).toBe(expand(req.text));
      if (req.contentType === "multipart/form-data") {
        expect(s.body, `${it_.id}: el cuerpo es FormData (fetch lo envía como multipart/form-data)`).toBeInstanceOf(FormData);
        expect(Object.fromEntries((s.body as FormData).entries()), `${it_.id}: campos del formulario`).toEqual(expand(req.form));
        expect(s.headers.get("content-type"), `${it_.id}: el cliente no fija Content-Type (lo pone fetch con el boundary)`).toBeNull();
      }
    });
  }

  /** fetch que nunca responde; solo termina si el llamador aborta (lab E4.1). */
  function hangingFetch() {
    vi.stubGlobal("fetch", (_input: any, init: any = {}) =>
      new Promise((_resolve, reject) => init.signal?.addEventListener("abort", () => reject(init.signal.reason))));
  }

  async function outcomeWithin(p: Promise<unknown>, ms: number): Promise<string> {
    return Promise.race([
      p.then(() => "resolvió", (e: any) => `rechazó (${e?.name ?? e})`),
      new Promise<string>((r) => setTimeout(() => r(`sin respuesta en ${ms} ms`), ms)),
    ]);
  }

  const LIMIT_MS = 10_000; // K2-16 [Equipo]

  it("C-T tiempo: si Keycloak no responde, el cliente creado como en la Admin UI reporta error en ≤ 10 s", async () => {
    hangingFetch();
    // Igual que js/apps/admin-ui/src/admin-client.tsx:27-29: sin timeout.
    const client = new KeycloakAdminClient({ baseUrl: BASE });
    client.setConfig({ realmName: ex.realm });
    client.setAccessToken(TOKEN);
    const outcome = await outcomeWithin(client.organizations.find(), LIMIT_MS);
    console.log(`[C-T] cliente como en la Admin UI: ${outcome}`);
    expect(outcome, "K2-16: el consumidor debe reportar error en tiempo acotado").toMatch(/^rechazó/);
  }, LIMIT_MS + 5_000);

  it("C-T.fix corrección propuesta (no aplicada en producción): el mismo cliente con timeout 5000 rechaza a tiempo", async () => {
    hangingFetch();
    const client = new KeycloakAdminClient({ baseUrl: BASE, timeout: 5_000 });
    client.setConfig({ realmName: ex.realm });
    client.setAccessToken(TOKEN);
    const outcome = await outcomeWithin(client.organizations.find(), LIMIT_MS);
    console.log(`[C-T corrección] cliente con timeout 5000: ${outcome}`);
    expect(outcome).toMatch(/^rechazó/);
  }, LIMIT_MS + 5_000);
});
