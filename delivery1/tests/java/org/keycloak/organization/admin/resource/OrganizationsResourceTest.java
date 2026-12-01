package org.keycloak.organization.admin.resource;

import java.util.stream.Stream;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.Response;

import org.keycloak.events.admin.OperationType;
import org.keycloak.models.ModelDuplicateException;
import org.keycloak.models.ModelValidationException;
import org.keycloak.models.OrganizationModel;
import org.keycloak.models.utils.ModelToRepresentation;
import org.keycloak.models.utils.RepresentationToModel;
import org.keycloak.representations.idm.OrganizationRepresentation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * REQ-04 · {@link OrganizationsResource}: {@code get(orgId)} y {@code create(rep)}.
 * Contrato: código + anotaciones {@code @APIResponse} (201/400/403 en create) + comentario de precondición de
 * {@code OrganizationResource#get()}. Dobles: ver {@link OrganizationResourceTestSupport}.
 */
class OrganizationsResourceTest extends OrganizationResourceTestSupport {

    private OrganizationsResource resource() {
        return new OrganizationsResource(session, auth, adminEvent);
    }

    // ================================================================ get(orgId)

    @Test
    @DisplayName("EX-5.1 get(orgId) con organizaciones deshabilitadas y permiso de consulta: 404 'Organizations not enabled for this realm.'")
    void getWhenFeatureDisabledAndCanQuery() {
        when(provider.isEnabled()).thenReturn(false);
        when(orgsAuth.canQuery()).thenReturn(true);

        assertErrorResponse(404, "Organizations not enabled for this realm.", () -> resource().get("org-1"));
        verify(provider, never()).getById(anyString());
    }

    @Test
    @DisplayName("EX-5.2 get(orgId) con organizaciones deshabilitadas y sin permiso de consulta: 403")
    void getWhenFeatureDisabledAndCannotQuery() {
        when(provider.isEnabled()).thenReturn(false);
        when(orgsAuth.canQuery()).thenReturn(false);

        assertForbidden(() -> resource().get("org-1"));
        verify(provider, never()).getById(anyString());
    }

    static Stream<Arguments> blankIds() {
        return Stream.of(
                Arguments.of("BV-5.1", null),
                Arguments.of("BV-5.2", ""),
                Arguments.of("BV-5.3", "   "));
    }

    @ParameterizedTest(name = "{0} get(orgId) con orgId en blanco [{1}]: 400 ''Id cannot be null.''", quoteTextArguments = false)
    @MethodSource("blankIds")
    @DisplayName("[BV-5.1..5.3]")
    void getWithBlankId(String caseId, String orgId) {
        assertErrorResponse(400, "Id cannot be null.", () -> resource().get(orgId));
        verify(provider, never()).getById(any());
    }

    @Test
    @DisplayName("DT-5.1 get(orgId) inexistente y el llamador puede consultar: 404 'Organization not found.'")
    void getMissingWithQueryPermission() {
        when(provider.getById("nope")).thenReturn(null);
        when(orgsAuth.canQuery()).thenReturn(true);

        assertErrorResponse(404, "Organization not found.", () -> resource().get("nope"));
        verify(keycloakContext, never()).setOrganization(any());
    }

    @Test
    @DisplayName("DT-5.2 get(orgId) inexistente y el llamador NO puede consultar: 403 (no revela si existe)")
    void getMissingWithoutQueryPermission() {
        when(provider.getById("nope")).thenReturn(null);
        when(orgsAuth.canQuery()).thenReturn(false);

        assertForbidden(() -> resource().get("nope"));
        verify(keycloakContext, never()).setOrganization(any());
    }

    @Test
    @DisplayName("DT-5.3 get(orgId) existente sin permiso de ver: 403 y la org no se fija en el contexto")
    void getExistingWithoutViewPermission() {
        when(provider.getById("org-1")).thenReturn(org);
        doThrow(new ForbiddenException()).when(orgsAuth).requireView(org);

        assertForbidden(() -> resource().get("org-1"));
        verify(keycloakContext, never()).setOrganization(any());
    }

    @Test
    @DisplayName("DT-5.4 get(orgId) existente con permiso de ver: fija la org en el contexto y devuelve el recurso de ESA org")
    void getExistingWithViewPermission() {
        when(provider.getById("org-1")).thenReturn(org);
        OrganizationRepresentation rep = new OrganizationRepresentation();
        toRepresentation.when(() -> ModelToRepresentation.toRepresentation(org, false)).thenReturn(rep);

        OrganizationResource result = resource().get("org-1");

        verify(orgsAuth, times(1)).requireView(org);
        verify(keycloakContext, times(1)).setOrganization(org);
        assertSame(rep, result.get(), "el recurso devuelto representa la org pedida");
    }

    // ================================================================ create(rep)

    private OrganizationRepresentation rep(String name, String alias, String redirectUrl) {
        OrganizationRepresentation rep = new OrganizationRepresentation();
        rep.setName(name);
        rep.setAlias(alias);
        rep.setRedirectUrl(redirectUrl);
        return rep;
    }

    @Test
    @DisplayName("DT-5.5 create sin permiso de administrar: 403, no se crea nada y no hay evento")
    void createWithoutManagePermission() {
        denyManage();

        assertForbidden(() -> resource().create(rep("Acme", "acme", null)));
        verify(provider, never()).create(anyString(), anyString());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("EX-5.5 recurso construido sin sesión (sin proveedor): get(orgId) responde 404 'Organizations not enabled for this realm.'")
    void builtWithoutSession() {
        when(orgsAuth.canQuery()).thenReturn(true);
        OrganizationsResource withoutSession = new OrganizationsResource(null, auth, adminEvent);

        assertErrorResponse(404, "Organizations not enabled for this realm.", () -> withoutSession.get("org-1"));
    }

    @Test
    @DisplayName("EX-5.6 create con organizaciones deshabilitadas (con permiso de administrar y de consulta): 404 'Organizations not enabled for this realm.' y no se crea")
    void createWhenFeatureDisabled() {
        when(provider.isEnabled()).thenReturn(false);
        when(orgsAuth.canQuery()).thenReturn(true);

        assertErrorResponse(404, "Organizations not enabled for this realm.", () -> resource().create(rep("Acme", "acme", null)));
        verify(provider, never()).create(any(), any());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("EX-5.3 create con representación null: 400 'Organization cannot be null.'")
    void createWithNullRepresentation() {
        assertErrorResponse(400, "Organization cannot be null.", () -> resource().create(null));
        verify(provider, never()).create(any(), any());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("DT-5.6 create con nombre o alias duplicado (ModelDuplicateException): 409 con el mensaje del proveedor")
    void createDuplicate() {
        when(provider.create("Acme", "acme")).thenThrow(new ModelDuplicateException("A organization with the same name already exists."));

        assertErrorResponse(409, "A organization with the same name already exists.", () -> resource().create(rep("Acme", "acme", null)));
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("EX-5.4 create con datos que el modelo rechaza (ModelValidationException): 400 con el mensaje del modelo")
    void createModelValidationError() {
        OrganizationModel created = org;
        when(provider.create("Acme", "acme")).thenReturn(created);
        OrganizationRepresentation input = rep("Acme", "acme", null);
        toModel.when(() -> RepresentationToModel.toModel(input, created)).thenThrow(new ModelValidationException("Invalid domain"));

        assertErrorResponse(400, "Invalid domain", () -> resource().create(input));
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("DT-5.7 create válido: 201, Location termina en el id nuevo, la rep recibe el id y evento CREATE")
    void createSuccess() {
        when(provider.create("Acme", "acme")).thenReturn(org);
        OrganizationRepresentation input = rep("Acme", "acme", "https://acme.example/home");

        Response response = resource().create(input);

        assertEquals(201, response.getStatus());
        assertEquals(BASE + "/org-1", response.getLocation().toString());
        assertEquals("org-1", input.getId());
        toModel.verify(() -> RepresentationToModel.toModel(input, org), times(1));
        verify(adminEvent, times(1)).operation(OperationType.CREATE);
        verify(adminEvent, times(1)).success();
    }

    // ------------------------------------------------ BVA de la URL de redirección (OrganizationsValidation.validateUrl)

    static Stream<Arguments> validRedirectUrls() {
        return Stream.of(
                Arguments.of("BV-5.4", null),
                Arguments.of("BV-5.5", ""),
                Arguments.of("BV-5.6", "http://acme.example"),
                Arguments.of("BV-5.7", "https://acme.example/home?x=1"));
    }

    @ParameterizedTest(name = "{0} create con redirectUrl válida u omitida [{1}]: 201", quoteTextArguments = false)
    @MethodSource("validRedirectUrls")
    @DisplayName("[BV-5.4..5.7]")
    void createWithAcceptedRedirectUrl(String caseId, String url) {
        when(provider.create("Acme", "acme")).thenReturn(org);

        Response response = resource().create(rep("Acme", "acme", url));

        assertEquals(201, response.getStatus());
        verify(provider, times(1)).create("Acme", "acme");
    }

    static Stream<Arguments> invalidRedirectUrls() {
        return Stream.of(
                Arguments.of("BV-5.8", "ftp://acme.example"),
                Arguments.of("BV-5.9", "acme.example/home"),
                Arguments.of("BV-5.10", "http://acme example"));
    }

    @ParameterizedTest(name = "{0} create con redirectUrl inválida [{1}]: 400 ''Organization redirect URL is not valid.''", quoteTextArguments = false)
    @MethodSource("invalidRedirectUrls")
    @DisplayName("[BV-5.8..5.10]")
    void createWithRejectedRedirectUrl(String caseId, String url) {
        assertErrorResponse(400, "Organization redirect URL is not valid.", () -> resource().create(rep("Acme", "acme", url)));
        verify(provider, never()).create(any(), any());
        assertNoAdminEvent();
    }
}
