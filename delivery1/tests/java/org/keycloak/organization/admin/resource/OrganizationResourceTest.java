package org.keycloak.organization.admin.resource;

import java.util.stream.Stream;

import jakarta.ws.rs.core.Response;

import org.keycloak.events.admin.OperationType;
import org.keycloak.models.ModelValidationException;
import org.keycloak.models.OrganizationModel;
import org.keycloak.models.utils.ModelToRepresentation;
import org.keycloak.models.utils.RepresentationToModel;
import org.keycloak.representations.idm.OrganizationRepresentation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * REQ-04 · {@link OrganizationResource}: {@code get()}, {@code delete()} y {@code update(rep)}.
 * Contrato: código + {@code @APIResponse} (delete 204/400/403; update 204/400/403/409) + comentario de precondición de
 * {@code get()}. Dobles: ver {@link OrganizationResourceTestSupport}. La org existente se llama "Acme" (id org-1).
 */
class OrganizationResourceTest extends OrganizationResourceTestSupport {

    private OrganizationResource resource() {
        return new OrganizationResource(session, org, adminEvent, auth);
    }

    private static OrganizationRepresentation rep(String name, String redirectUrl) {
        OrganizationRepresentation rep = new OrganizationRepresentation();
        rep.setName(name);
        rep.setAlias("acme");
        rep.setRedirectUrl(redirectUrl);
        return rep;
    }

    // ================================================================ get()

    @Test
    @DisplayName("DT-4.1 get() devuelve la representación completa de la org y NO evalúa permisos [precondición: OrganizationsResource.get]")
    void getReturnsFullRepresentationWithoutPermissionCheck() {
        OrganizationRepresentation full = new OrganizationRepresentation();
        toRepresentation.when(() -> ModelToRepresentation.toRepresentation(org, false)).thenReturn(full);

        assertSame(full, resource().get());
        toRepresentation.verify(() -> ModelToRepresentation.toRepresentation(any(OrganizationModel.class), anyBoolean()), times(1));
        verifyNoInteractions(orgsAuth);
    }

    @Test
    @DisplayName("EX-4.4 recurso construido sin sesión (sin proveedor): get() sigue devolviendo la representación [caracterización del guard session == null]")
    void builtWithoutSession() {
        OrganizationRepresentation full = new OrganizationRepresentation();
        toRepresentation.when(() -> ModelToRepresentation.toRepresentation(org, false)).thenReturn(full);

        OrganizationResource withoutSession = new OrganizationResource(null, org, adminEvent, auth);

        assertSame(full, withoutSession.get());
    }

    // ================================================================ delete()

    @Test
    @DisplayName("DT-4.2 delete() sin permiso de administrar: 403, no se elimina y no hay evento")
    void deleteWithoutManagePermission() {
        denyManage();

        assertForbidden(() -> resource().delete());
        verify(provider, never()).remove(any());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("DT-4.3 delete() con permiso y el proveedor elimina: 204, remove una vez y evento DELETE")
    void deleteSuccess() {
        when(provider.remove(org)).thenReturn(true);

        Response response = resource().delete();

        assertEquals(204, response.getStatus());
        verify(orgsAuth, times(1)).requireManage(org);
        verify(provider, times(1)).remove(org);
        verify(adminEvent, times(1)).operation(OperationType.DELETE);
        verify(adminEvent, times(1)).success();
    }

    @Test
    @DisplayName("DT-4.4 delete() con permiso y el proveedor NO elimina: 400 'organization couldn't be deleted' y sin evento")
    void deleteNotRemoved() {
        when(provider.remove(org)).thenReturn(false);

        assertErrorResponse(400, "organization couldn't be deleted", () -> resource().delete());
        assertNoAdminEvent();
    }

    // ================================================================ update(rep)

    @Test
    @DisplayName("DT-4.5 update() sin permiso de administrar: 403, no consulta duplicados, no modifica y sin evento")
    void updateWithoutManagePermission() {
        denyManage();

        assertForbidden(() -> resource().update(rep("Globex", null)));
        verify(provider, never()).getAllStream(any(String.class), any(), any(), any());
        toModel.verify(() -> RepresentationToModel.toModel(any(OrganizationRepresentation.class), any(OrganizationModel.class)), never());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("DT-4.6 update() renombra a un nombre que ya existe: 409 'A organization with the same name already exists.' sin modificar")
    void updateRenameToExistingName() {
        OrganizationModel other = mock(OrganizationModel.class); // otra org llamada "Globex"
        when(provider.getAllStream("Globex", true, -1, -1)).thenAnswer(i -> Stream.of(other));

        assertErrorResponse(409, "A organization with the same name already exists.", () -> resource().update(rep("Globex", null)));
        toModel.verify(() -> RepresentationToModel.toModel(any(OrganizationRepresentation.class), any(OrganizationModel.class)), never());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("DT-4.7 update() renombra a un nombre libre: consulta duplicado exacto, 204 y evento UPDATE")
    void updateRenameToFreeName() {
        when(provider.getAllStream("Globex", true, -1, -1)).thenAnswer(i -> Stream.empty());
        OrganizationRepresentation input = rep("Globex", null);

        Response response = resource().update(input);

        assertEquals(204, response.getStatus());
        verify(provider, times(1)).getAllStream("Globex", true, -1, -1);
        toModel.verify(() -> RepresentationToModel.toModel(input, org), times(1));
        verify(adminEvent, times(1)).operation(OperationType.UPDATE);
        verify(adminEvent, times(1)).success();
    }

    @Test
    @DisplayName("DT-4.8 update() sin cambiar el nombre: no consulta duplicados, 204 y evento UPDATE")
    void updateKeepingName() {
        Response response = resource().update(rep("Acme", "https://acme.example/home"));

        assertEquals(204, response.getStatus());
        verify(provider, never()).getAllStream(any(String.class), any(), any(), any());
        verify(adminEvent, times(1)).operation(OperationType.UPDATE);
        verify(adminEvent, times(1)).success();
    }

    @Test
    @DisplayName("EX-4.1 update() con redirectUrl inválida: 400 'Organization redirect URL is not valid.' sin modificar ni evento")
    void updateWithInvalidRedirectUrl() {
        assertErrorResponse(400, "Organization redirect URL is not valid.", () -> resource().update(rep("Acme", "ftp://acme.example")));
        toModel.verify(() -> RepresentationToModel.toModel(any(OrganizationRepresentation.class), any(OrganizationModel.class)), never());
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("EX-4.2 update() con datos que el modelo rechaza (ModelValidationException): 400 con el mensaje y sin evento")
    void updateModelValidationError() {
        OrganizationRepresentation input = rep("Acme", null);
        toModel.when(() -> RepresentationToModel.toModel(input, org)).thenThrow(new ModelValidationException("Invalid domain"));

        assertErrorResponse(400, "Invalid domain", () -> resource().update(input));
        assertNoAdminEvent();
    }

    @Test
    @DisplayName("EX-4.3 update(null) lanza NullPointerException, no un 400 [caracterización; hallazgo: create() sí valida null]")
    void updateWithNullRepresentation() {
        assertThrows(NullPointerException.class, () -> resource().update(null));
        assertNoAdminEvent();
    }
}
