package org.keycloak.organization.admin.resource;

import java.net.URI;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.UriBuilder;

import org.keycloak.models.KeycloakContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakUriInfo;
import org.keycloak.models.OrganizationModel;
import org.keycloak.models.utils.ModelToRepresentation;
import org.keycloak.models.utils.RepresentationToModel;
import org.keycloak.organization.OrganizationProvider;
import org.keycloak.representations.idm.ErrorRepresentation;
import org.keycloak.services.ErrorResponseException;
import org.keycloak.services.resources.admin.AdminEventBuilder;
import org.keycloak.services.resources.admin.fgap.AdminPermissionEvaluator;
import org.keycloak.services.resources.admin.fgap.OrganizationPermissionEvaluator;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * REQ-04 · Dobles comunes para {@link OrganizationsResource} y {@link OrganizationResource} (Equipo F, SQ 2026-II).
 *
 * <p>Dependencias y suposiciones:
 * <ul>
 *   <li>{@code KeycloakSession} (mock) entrega el {@code OrganizationProvider} y el {@code KeycloakContext}.</li>
 *   <li>{@code OrganizationProvider} (mock): {@code isEnabled()} = true salvo que el caso diga lo contrario.</li>
 *   <li>{@code AdminPermissionEvaluator.orgs()} (mock explícito): los {@code require*} son void y señalan la falta de
 *       permiso lanzando {@code ForbiddenException}; por defecto no lanzan (permiso concedido).</li>
 *   <li>{@code AdminEventBuilder} (mock con RETURNS_SELF): API fluida; se verifica operation(...) y success().</li>
 *   <li>{@code KeycloakUriInfo} (mock): la ruta absoluta de la colección es {@link #BASE}; el UriBuilder es real
 *       (RESTEasy, scope test).</li>
 *   <li>{@code ModelToRepresentation} / {@code RepresentationToModel} (mockStatic): mapeos fuera de la unidad.</li>
 *   <li>Dentro de la unidad (código real, sin doble): {@code Organizations.checkEnabled},
 *       {@code OrganizationsValidation.validateUrl} (función pura con UriValidator) y {@code ErrorResponse}.</li>
 * </ul>
 * Sin red ni base de datos: no se arranca Keycloak ni JPA.
 */
abstract class OrganizationResourceTestSupport {

    static final URI BASE = URI.create("http://localhost:8080/admin/realms/acme-realm/organizations");

    KeycloakSession session;
    KeycloakContext keycloakContext;
    KeycloakUriInfo uriInfo;
    OrganizationProvider provider;
    AdminPermissionEvaluator auth;
    OrganizationPermissionEvaluator orgsAuth;
    AdminEventBuilder adminEvent;
    OrganizationModel org;
    MockedStatic<ModelToRepresentation> toRepresentation;
    MockedStatic<RepresentationToModel> toModel;

    @BeforeEach
    void setUpDoubles() {
        session = mock(KeycloakSession.class);
        provider = mock(OrganizationProvider.class);
        when(session.getProvider(OrganizationProvider.class)).thenReturn(provider);
        when(provider.isEnabled()).thenReturn(true);

        keycloakContext = mock(KeycloakContext.class);
        uriInfo = mock(KeycloakUriInfo.class);
        when(session.getContext()).thenReturn(keycloakContext);
        when(keycloakContext.getUri()).thenReturn(uriInfo);
        when(uriInfo.getAbsolutePathBuilder()).thenAnswer(i -> UriBuilder.fromUri(BASE));

        auth = mock(AdminPermissionEvaluator.class);
        orgsAuth = mock(OrganizationPermissionEvaluator.class);
        when(auth.orgs()).thenReturn(orgsAuth);

        adminEvent = mock(AdminEventBuilder.class, RETURNS_SELF);

        org = mock(OrganizationModel.class);
        when(org.getId()).thenReturn("org-1");
        when(org.getName()).thenReturn("Acme");

        toRepresentation = mockStatic(ModelToRepresentation.class);
        toModel = mockStatic(RepresentationToModel.class);
    }

    @AfterEach
    void closeStaticMocks() {
        toRepresentation.close();
        toModel.close();
    }

    // ------------------------------------------------------------ oráculos

    /** El estímulo lanza ErrorResponseException con el status HTTP y el mensaje exactos. */
    static void assertErrorResponse(int expectedStatus, String expectedMessage, Executable stimulus) {
        ErrorResponseException ex = assertThrows(ErrorResponseException.class, stimulus);
        assertEquals(expectedStatus, ex.getResponse().getStatus(), "status HTTP");
        ErrorRepresentation body = (ErrorRepresentation) ex.getResponse().getEntity();
        assertEquals(expectedMessage, body.getErrorMessage(), "mensaje de error");
    }

    /** El estímulo lanza ForbiddenException (403). */
    static void assertForbidden(Executable stimulus) {
        ForbiddenException ex = assertThrows(ForbiddenException.class, stimulus);
        assertEquals(403, ex.getResponse().getStatus(), "status HTTP");
    }

    /** En los caminos de error no se emite ningún evento de administración. */
    void assertNoAdminEvent() {
        verify(adminEvent, never()).operation(any());
        verify(adminEvent, never()).success();
    }

    void denyManage() {
        doThrow(new ForbiddenException()).when(orgsAuth).requireManage();
        doThrow(new ForbiddenException()).when(orgsAuth).requireManage(any(OrganizationModel.class));
    }
}
