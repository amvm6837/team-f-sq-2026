| Clase | Alcance | Mutantes | Muertos | Sobreviven | Sin cobertura | Mutation score |
|---|---|---|---|---|---|---|
| OrganizationMemberValidator | dentro | 35 | 33 | 1 | 1 | 94% |
| OrganizationResource | dentro | 12 | 11 | 1 | 0 | 91% |
| OrganizationResource | fuera | 4 | 0 | 0 | 4 | 0% |
| OrganizationsResource | dentro | 15 | 13 | 2 | 0 | 86% |
| OrganizationsResource | fuera | 28 | 0 | 0 | 28 | 0% |

TOTAL dentro del alcance: 57/62 = 91.9%   ·   TOTAL general: 57/94

## Mutantes NO muertos dentro del alcance
- OrganizationMemberValidator.getId línea 55 · NO_COVERAGE · EmptyObjectReturnValsMutator · replaced return value with "" for org/keycloak/organization/validator/OrganizationMemberValidator::getId
- OrganizationMemberValidator.resolveExpectedDomainsForManagedUser línea 136 · SURVIVED · RemoveConditionalMutator_EQUAL_ELSE · removed conditional - replaced equality check with false
- OrganizationResource.<init> línea 68 · SURVIVED · RemoveConditionalMutator_EQUAL_ELSE · removed conditional - replaced equality check with false
- OrganizationsResource.<init> línea 83 · SURVIVED · RemoveConditionalMutator_EQUAL_ELSE · removed conditional - replaced equality check with false
- OrganizationsResource.create línea 105 · SURVIVED · VoidMethodCallMutator · removed call to org/keycloak/organization/utils/Organizations::checkEnabled

## Mutantes fuera del alcance (resumen por método)
- OrganizationResource.groups: 1 NO_COVERAGE
- OrganizationResource.identityProvider: 1 NO_COVERAGE
- OrganizationResource.invitations: 1 NO_COVERAGE
- OrganizationResource.members: 1 NO_COVERAGE
- OrganizationsResource.getOrganizationCount: 9 NO_COVERAGE
- OrganizationsResource.getOrganizations: 3 NO_COVERAGE
- OrganizationsResource.lambda$search$0: 1 NO_COVERAGE
- OrganizationsResource.lambda$search$1: 1 NO_COVERAGE
- OrganizationsResource.lambda$search$2: 1 NO_COVERAGE
- OrganizationsResource.resolveIdentityProvider: 4 NO_COVERAGE
- OrganizationsResource.search: 9 NO_COVERAGE
