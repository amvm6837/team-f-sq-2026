// QS-1 y QS-2: carga cerrada sobre los endpoints OIDC del realm team-f, por el punto de entrada.
// Entre los dos escenarios solo cambia la población (VUS). Se corre con quality/qs-1/correr.sh.
//
// Mezcla: ciclo de 5 peticiones por usuario virtual (1 login, 3 renovaciones, 1 userinfo), desfasado
// entre usuarios, con 1 s de pausa. Calentamiento no medido: cada usuario inicia sesión de forma
// escalonada y después sigue la mezcla; solo se miden las peticiones enviadas tras CALENTAMIENTO_S.
import http from "k6/http";
import exec from "k6/execution";
import { sleep } from "k6";
import { Counter, Rate } from "k6/metrics";

const BASE_URL = __ENV.BASE_URL;
const VUS = Number(__ENV.VUS || 20);
const CALENTAMIENTO_S = Number(__ENV.CALENTAMIENTO_S || 30);
const DURACION_S = Number(__ENV.DURACION_S || 60);
const UMBRAL_P95_MS = Number(__ENV.UMBRAL_P95_MS || 250); // solo se cambia en la prueba de humo
const SALIDA = __ENV.SALIDA; // carpeta dentro de results/ donde dejar resumen.json
const MIEMBROS = 1000;
const ESCALONADO_S = Math.min(20, (CALENTAMIENTO_S * 2) / 3);
const OPERACIONES = ["login", "renovacion", "userinfo"];
const CICLO = ["login", "renovacion", "renovacion", "userinfo", "renovacion"];

const erroresServidor = new Rate("errores_servidor");
const respuestasIncorrectas = new Counter("respuestas_incorrectas");
const peticionesMedidas = new Counter("peticiones_medidas");

const thresholds = {
  "http_req_duration{fase:medida}": [`p(95)<${UMBRAL_P95_MS}`],
  "errores_servidor{fase:medida}": ["rate<0.001"],
  // No son umbrales: declarar la submétrica hace que aparezca en el resumen.
  "respuestas_incorrectas{fase:medida}": ["count>=0"],
  "peticiones_medidas{fase:medida}": ["count>=0"],
};
for (const operacion of OPERACIONES) {
  thresholds[`http_req_duration{fase:medida,operacion:${operacion}}`] = ["max>=0"];
  thresholds[`peticiones_medidas{fase:medida,operacion:${operacion}}`] = ["count>=0"];
}

export const options = {
  scenarios: {
    mezcla: { executor: "constant-vus", vus: VUS, duration: `${CALENTAMIENTO_S + DURACION_S}s`, gracefulStop: "30s" },
  },
  thresholds,
  summaryTrendStats: ["med", "p(95)", "p(99)", "max"],
};

let sesion = null; // tokens del usuario virtual

function parametros(operacion, headers) {
  const fase = exec.instance.currentTestRunDuration >= CALENTAMIENTO_S * 1000 ? "medida" : "calentamiento";
  return { headers, tags: { fase, operacion, name: operacion } };
}

function registrar(respuesta, etiquetas, correcta) {
  const fallaDelServidor = respuesta.status === 0 || respuesta.status >= 500;
  erroresServidor.add(fallaDelServidor, etiquetas);
  peticionesMedidas.add(1, etiquetas);
  respuestasIncorrectas.add(!fallaDelServidor && !correcta ? 1 : 0, etiquetas);
}

function pedirToken(operacion, formulario) {
  const peticion = parametros(operacion);
  const respuesta = http.post(`${BASE_URL}/realms/team-f/protocol/openid-connect/token`,
    { client_id: "sq-login", ...formulario }, peticion);
  const correcta = respuesta.status === 200 && Boolean(respuesta.json("access_token"));
  registrar(respuesta, peticion.tags, correcta);
  sesion = correcta ? { acceso: respuesta.json("access_token"), renovacion: respuesta.json("refresh_token") } : null;
}

function iniciarSesion(indiceUsuarioVirtual) {
  const numeroMiembro = ((indiceUsuarioVirtual + exec.vu.iterationInScenario * VUS) % MIEMBROS) + 1;
  pedirToken("login", {
    grant_type: "password", username: `miembro-${String(numeroMiembro).padStart(5, "0")}`,
    password: "Secreta-123", scope: "openid organization",
  });
}

export default function () {
  const indiceUsuarioVirtual = exec.vu.idInTest - 1;
  if (exec.vu.iterationInScenario === 0) {
    sleep((indiceUsuarioVirtual / VUS) * ESCALONADO_S);
    iniciarSesion(indiceUsuarioVirtual);
    sleep(1);
    return;
  }
  const operacion = CICLO[(exec.vu.iterationInScenario + indiceUsuarioVirtual) % CICLO.length];
  if (operacion === "login" || !sesion) {
    iniciarSesion(indiceUsuarioVirtual); // sin sesión (una petición anterior falló) solo se puede volver a entrar
  } else if (operacion === "renovacion") {
    pedirToken("renovacion", { grant_type: "refresh_token", refresh_token: sesion.renovacion });
  } else {
    const peticion = parametros("userinfo", { Authorization: `Bearer ${sesion.acceso}` });
    const respuesta = http.get(`${BASE_URL}/realms/team-f/protocol/openid-connect/userinfo`, peticion);
    registrar(respuesta, peticion.tags, respuesta.status === 200 && Boolean(respuesta.json("sub")));
  }
  sleep(1);
}

export function handleSummary(data) {
  const valores = (metrica) => (data.metrics[metrica] ? data.metrics[metrica].values : {});
  const resumen = {
    usuarios_virtuales: VUS, calentamiento_s: CALENTAMIENTO_S, duracion_s: DURACION_S, umbral_p95_ms: UMBRAL_P95_MS,
    p95_ms: valores("http_req_duration{fase:medida}")["p(95)"],
    mediana_ms: valores("http_req_duration{fase:medida}").med,
    errores_servidor: valores("errores_servidor{fase:medida}").rate,
    respuestas_incorrectas: valores("respuestas_incorrectas{fase:medida}").count,
    peticiones: valores("peticiones_medidas{fase:medida}").count,
    operaciones: {},
  };
  for (const operacion of OPERACIONES) {
    resumen.operaciones[operacion] = {
      p95_ms: valores(`http_req_duration{fase:medida,operacion:${operacion}}`)["p(95)"],
      peticiones: valores(`peticiones_medidas{fase:medida,operacion:${operacion}}`).count,
    };
  }
  const salida = { stdout: `${JSON.stringify(resumen, null, 2)}\n` };
  if (SALIDA) salida[`/results/${SALIDA}/resumen.json`] = JSON.stringify(resumen, null, 2);
  return salida;
}
