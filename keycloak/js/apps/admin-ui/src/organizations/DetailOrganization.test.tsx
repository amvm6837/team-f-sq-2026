/**
 * @vitest-environment jsdom
 *
 * REQ-05 · Componente de UI: DetailOrganization (Equipo F, SQ 2026-II).
 *
 * Unidad: DetailOrganization con su cabecera (DetailOrganizationHeader), OrganizationForm,
 * RoutableTabs y los componentes compartidos reales (useFetch, FormSubmitButton, TextControl,
 * ErrorBoundary). El DOM es jsdom.
 *
 * Dobles (cada uno con la suposición que hace sobre la dependencia real):
 *  - Cliente admin, inyectado por AdminClientContext (el mismo contexto que usa la app):
 *    organizations.findOne / updateById son vi.fn. Suposición: findOne resuelve la org o
 *    undefined si no existe; updateById resuelve o rechaza.
 *  - useAlerts (mock parcial de @keycloak/keycloak-ui-shared): addAlert / addError espiables.
 *    useEnvironment se reemplaza (solo lo usa ErrorRenderer para el botón de logout).
 *    Todo lo demás del paquete es real.
 *  - RealmContext, AccessContext, ServerInfoContext: valores fijos por caso (realm, si los
 *    eventos de admin están habilitados, permisos concedidos, sin pestañas dinámicas).
 *  - react-i18next: t devuelve la clave, para que el oráculo sea estable.
 *  - Router: MemoryRouter real con la ruta de edición real (/:realm/organizations/:id/:tab/*).
 *  - Hijos pesados (DomainsTab, IdentityProviders, MembersSection, GroupsSection, AdminEvents):
 *    stubs que solo renderizan un marcador, porque no son la unidad.
 * Oráculo: consultas por rol, etiqueta o texto (Testing Library) y argumentos de las llamadas.
 */
import "@testing-library/jest-dom/vitest";
import {
  ErrorBoundaryFallback,
  ErrorBoundaryProvider,
  Help,
} from "@keycloak/keycloak-ui-shared";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AdminClientContext } from "../admin-client";
import { ErrorRenderer } from "../components/error/ErrorRenderer";
import { AccessContext } from "../context/access/Access";
import { RealmContext } from "../context/realm-context/RealmContext";
import { ServerInfoContext } from "../context/server-info/ServerInfoProvider";
import DetailOrganization from "./DetailOrganization";

const alerts = vi.hoisted(() => ({ addAlert: vi.fn(), addError: vi.fn() }));

vi.mock("@keycloak/keycloak-ui-shared", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@keycloak/keycloak-ui-shared")>()),
  useAlerts: () => alerts,
  useEnvironment: () => ({ keycloak: { logout: vi.fn() } }),
}));

vi.mock("react-i18next", async (importOriginal) => ({
  ...(await importOriginal<typeof import("react-i18next")>()),
  useTranslation: () => ({
    t: (key: string) => key,
    i18n: { language: "en", changeLanguage: vi.fn(), exists: () => false },
  }),
}));

vi.mock("./DomainsTab", () => ({ DomainsTab: () => <div>stub-DomainsTab</div> }));
vi.mock("./IdentityProviders", () => ({
  IdentityProviders: () => <div>stub-IdentityProviders</div>,
}));
vi.mock("./MembersSection", () => ({
  MembersSection: () => <div>stub-MembersSection</div>,
}));
vi.mock("../groups/GroupsSection", () => ({
  default: () => <div>stub-GroupsSection</div>,
}));
vi.mock("../events/AdminEvents", () => ({
  AdminEvents: () => <div>stub-AdminEvents</div>,
}));

const ORG_ID = "org-42";
const ROUTE = `/acme-realm/organizations/${ORG_ID}/settings`;

const LOADED_ORG = {
  id: ORG_ID,
  name: "Acme",
  alias: "acme",
  enabled: true,
  description: "Org de prueba",
  redirectUrl: "https://acme.example/home",
  domains: [{ name: "acme.com", verified: true }],
  attributes: { dept: ["eng"] },
};

type Setup = {
  findOne?: ReturnType<typeof vi.fn>;
  updateById?: ReturnType<typeof vi.fn>;
  adminEventsEnabled?: boolean;
  granted?: string[];
};

function renderDetail({
  findOne = vi.fn().mockResolvedValue(structuredClone(LOADED_ORG)),
  updateById = vi.fn().mockResolvedValue(undefined),
  adminEventsEnabled = true,
  granted = ["view-events"],
}: Setup = {}) {
  const adminClient = { organizations: { findOne, updateById } };
  const hasAccess = vi.fn((...types: string[]) =>
    types.every((type) => type === "anyone" || granted.includes(type)),
  );
  render(
    <MemoryRouter initialEntries={[ROUTE]}>
      <ErrorBoundaryProvider>
        <ErrorBoundaryFallback fallback={ErrorRenderer}>
          <Help>
            <AdminClientContext.Provider value={{ adminClient } as any}>
              <ServerInfoContext.Provider
                value={{ componentTypes: {}, features: [] } as any}
              >
                <RealmContext.Provider
                  value={
                    {
                      realm: "acme-realm",
                      realmRepresentation: { adminEventsEnabled },
                      refresh: vi.fn(),
                    } as any
                  }
                >
                  <AccessContext.Provider
                    value={{ hasAccess, hasSomeAccess: hasAccess } as any}
                  >
                    <Routes>
                      <Route
                        path="/:realm/organizations/:id/:tab/*"
                        element={<DetailOrganization />}
                      />
                    </Routes>
                  </AccessContext.Provider>
                </RealmContext.Provider>
              </ServerInfoContext.Provider>
            </AdminClientContext.Provider>
          </Help>
        </ErrorBoundaryFallback>
      </ErrorBoundaryProvider>
    </MemoryRouter>,
  );
  return { findOne, updateById, hasAccess };
}

const nameField = () => screen.getByRole("textbox", { name: /^name/ });
const descriptionField = () =>
  screen.getByRole("textbox", { name: /^description/ });

/** Espera a que el formulario muestre la org cargada. */
const loaded = () => waitFor(() => expect(nameField()).toHaveValue("Acme"));

const tabNames = () =>
  screen.getAllByRole("tab").map((tab) => tab.textContent?.trim());

describe("DetailOrganization", () => {
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("EP-6.1 la org carga: findOne con el id de la ruta y el formulario muestra sus datos", async () => {
    const { findOne } = renderDetail();

    await loaded();
    expect(findOne).toHaveBeenCalledTimes(1);
    expect(findOne).toHaveBeenCalledWith({ id: ORG_ID });
    expect(screen.getByRole("textbox", { name: /^alias/ })).toHaveValue("acme");
    expect(descriptionField()).toHaveValue("Org de prueba");
    expect(screen.getByRole("heading", { name: "Acme" })).toBeInTheDocument();
  });

  it("EX-6.1 la org no existe: el usuario ve el error 'notFound' en lugar del formulario", async () => {
    const consoleError = vi.spyOn(console, "error").mockImplementation(() => {});
    const { updateById } = renderDetail({
      findOne: vi.fn().mockResolvedValue(undefined),
    });

    expect(await screen.findByText("notFound")).toBeInTheDocument();
    expect(screen.queryByRole("textbox", { name: /^name/ })).toBeNull();
    expect(screen.getByRole("button", { name: "reload" })).toBeInTheDocument();
    expect(updateById).not.toHaveBeenCalled();
    consoleError.mockRestore();
  });

  it("EP-6.2 guardar con éxito: updateById una vez con el id y la org convertida, y alerta de éxito", async () => {
    const { updateById } = renderDetail();
    await loaded();

    fireEvent.change(descriptionField(), {
      target: { value: "Nueva descripción" },
    });
    fireEvent.click(screen.getByRole("button", { name: "save" }));

    await waitFor(() => expect(updateById).toHaveBeenCalledTimes(1));
    expect(updateById).toHaveBeenCalledWith(
      { id: ORG_ID },
      {
        ...LOADED_ORG,
        description: "Nueva descripción",
        domains: [{ name: "acme.com", verified: true }],
        attributes: { dept: ["eng"] },
      },
    );
    await waitFor(() =>
      expect(alerts.addAlert).toHaveBeenCalledWith("organizationSaveSuccess"),
    );
    expect(alerts.addError).not.toHaveBeenCalled();
  });

  it("EX-6.2 guardar falla: addError('organizationSaveError', error) y ninguna alerta de éxito", async () => {
    const failure = new Error("HTTP 409");
    const { updateById } = renderDetail({
      updateById: vi.fn().mockRejectedValue(failure),
    });
    await loaded();

    fireEvent.change(descriptionField(), { target: { value: "Otra" } });
    fireEvent.click(screen.getByRole("button", { name: "save" }));

    await waitFor(() =>
      expect(alerts.addError).toHaveBeenCalledWith(
        "organizationSaveError",
        failure,
      ),
    );
    expect(updateById).toHaveBeenCalledTimes(1);
    expect(alerts.addAlert).not.toHaveBeenCalled();
  });

  it("ST-6.1 reset tras editar: el formulario vuelve a los valores cargados (editado -> original)", async () => {
    renderDetail();
    await loaded();

    fireEvent.change(nameField(), { target: { value: "Acme editada" } });
    fireEvent.change(descriptionField(), { target: { value: "cambiada" } });
    expect(nameField()).toHaveValue("Acme editada");
    expect(screen.getByRole("button", { name: "save" })).toBeEnabled();

    fireEvent.click(screen.getByRole("button", { name: "reset" }));

    await waitFor(() => expect(nameField()).toHaveValue("Acme"));
    expect(descriptionField()).toHaveValue("Org de prueba");
    expect(screen.getByRole("button", { name: "save" })).toBeDisabled();
  });

  it("ST-6.2 recién cargado (sin cambios): el botón save está deshabilitado y no se puede guardar", async () => {
    const { updateById } = renderDetail();
    await loaded();

    const save = screen.getByRole("button", { name: "save" });
    expect(save).toBeDisabled();
    fireEvent.click(save);
    expect(updateById).not.toHaveBeenCalled();
  });

  it("ST-6.3 deshabilitar desde la cabecera y confirmar: guarda la org con enabled=false (habilitada -> deshabilitada)", async () => {
    const { updateById } = renderDetail();
    await loaded();

    const toggle = screen.getByRole("checkbox", { name: "enabled" });
    expect(toggle).toBeChecked();
    fireEvent.click(toggle);
    fireEvent.click(await screen.findByRole("button", { name: "disable" }));

    await waitFor(() => expect(updateById).toHaveBeenCalledTimes(1));
    expect(updateById).toHaveBeenCalledWith(
      { id: ORG_ID },
      expect.objectContaining({ id: ORG_ID, name: "Acme", enabled: false }),
    );
    await waitFor(() =>
      expect(alerts.addAlert).toHaveBeenCalledWith("organizationSaveSuccess"),
    );
  });

  it("ST-6.4 deshabilitar desde la cabecera y cancelar: no se guarda y la org sigue habilitada", async () => {
    const { updateById } = renderDetail();
    await loaded();

    fireEvent.click(screen.getByRole("checkbox", { name: "enabled" }));
    fireEvent.click(await screen.findByRole("button", { name: "cancel" }));

    await waitFor(() =>
      expect(screen.queryByRole("button", { name: "disable" })).toBeNull(),
    );
    expect(updateById).not.toHaveBeenCalled();
    expect(screen.getByRole("checkbox", { name: "enabled" })).toBeChecked();
  });

  // Tabla de decisión: la pestaña de eventos se muestra solo si
  // realmRepresentation.adminEventsEnabled && hasAccess("view-events"). Las demás, siempre.
  const ALWAYS = [
    "settings",
    "domains",
    "attributes",
    "members",
    "groups",
    "identityProviders",
  ];
  it.each([
    ["DT-6.1", true, ["view-events"], [...ALWAYS, "adminEvents"]],
    ["DT-6.2", true, [], ALWAYS],
    ["DT-6.3", false, ["view-events"], ALWAYS],
    ["DT-6.4", false, [], ALWAYS],
  ])(
    "%s eventos de admin habilitados=%s y permisos=%j: pestañas visibles %j",
    async (_id, adminEventsEnabled, granted, expectedTabs) => {
      renderDetail({ adminEventsEnabled, granted });
      await loaded();

      expect(tabNames()).toEqual(expectedTabs);
    },
  );
});
