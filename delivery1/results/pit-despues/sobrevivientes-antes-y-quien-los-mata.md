# Mutantes no muertos en PIT-antes (dentro del alcance) y su estado en PIT-después
Fuente: results/pit-antes/mutations.xml y results/pit-despues/mutations.xml (atributo killingTest).

| Clase.método | Línea | Mutador | Antes | Después | Test que lo mata |
|---|---|---|---|---|---|
| OrganizationsResource.<init> | 83 | RemoveConditionalMutator_EQUAL_ELSE | SURVIVED | KILLED | EX-5.5 `builtWithoutSession@OrganizationsResourceTest` |
| OrganizationsResource.create | 105 | VoidMethodCallMutator | SURVIVED | KILLED | EX-5.6 `createWhenFeatureDisabled@OrganizationsResourceTest` |
| OrganizationMemberValidator.getId | 55 | EmptyObjectReturnValsMutator | NO_COVERAGE | KILLED | EP-3.5 `idOfTheValidator@OrganizationMemberValidatorTest` |
| OrganizationMemberValidator.resolveExpectedDomainsForManagedUser | 136 | RemoveConditionalMutator_EQUAL_ELSE | SURVIVED | SURVIVED | — (mutante equivalente, ver adecuacion-REQ-07.md) |
| OrganizationResource.<init> | 68 | RemoveConditionalMutator_EQUAL_ELSE | SURVIVED | KILLED | EX-4.4 `builtWithoutSession@OrganizationResourceTest` |
