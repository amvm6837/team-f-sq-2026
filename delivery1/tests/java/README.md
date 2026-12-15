# Copia entregable de los tests Java (REQ-03, REQ-04)

Estos archivos son una **copia**. Los tests se ejecutan desde el módulo Maven, en el mismo paquete que las clases que prueban (CLAUDE.md, regla 5):

| Copia aquí | Ubicación de ejecución |
|---|---|
| `org/keycloak/organization/validator/OrganizationMemberValidatorTest.java` | `keycloak/services/src/test/java/org/keycloak/organization/validator/` |
| `org/keycloak/organization/admin/resource/*.java` | `keycloak/services/src/test/java/org/keycloak/organization/admin/resource/` |

Para ejecutarlos, desde `delivery1/`:

```
docker compose run --rm java-tests test 'OrganizationMemberValidatorTest,OrganizationsResourceTest,OrganizationResourceTest'
```

Para comprobar que la copia está al día: `cmp` entre los dos árboles; no debe haber diferencias.
