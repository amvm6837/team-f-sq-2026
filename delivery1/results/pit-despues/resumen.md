| Clase | Alcance | Mutantes | Muertos | Sobreviven | Sin cobertura | Mutation score |
|---|---|---|---|---|---|---|
| OrganizationMemberValidator | dentro | 35 | 34 | 1 | 0 | 97% |
| OrganizationResource | dentro | 12 | 12 | 0 | 0 | 100% |
| OrganizationResource | fuera | 4 | 0 | 0 | 4 | 0% |
| OrganizationsResource | dentro | 15 | 15 | 0 | 0 | 100% |
| OrganizationsResource | fuera | 28 | 0 | 0 | 28 | 0% |

TOTAL dentro del alcance: 61/62 = 98.4%   ·   TOTAL general: 61/94

## Mutantes NO muertos dentro del alcance
- OrganizationMemberValidator.resolveExpectedDomainsForManagedUser línea 136 · SURVIVED · RemoveConditionalMutator_EQUAL_ELSE · removed conditional - replaced equality check with false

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
