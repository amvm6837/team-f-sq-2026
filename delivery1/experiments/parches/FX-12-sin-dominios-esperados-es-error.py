# FX-12: sin dominios esperados es error
REEMPLAZOS = [
    ('            Set<String> expectedDomains = resolveExpectedDomainsWhenReviewingFederatedUserProfile(organization, attributeContext);\n            if (expectedDomains.isEmpty() || validateEmailDomainMatch(',
     '            Set<String> expectedDomains = resolveExpectedDomainsWhenReviewingFederatedUserProfile(organization, attributeContext);\n            if (validateEmailDomainMatch('),
    ('            Set<String> expectedDomains = resolveExpectedDomainsForManagedUser(organization, context, user);\n            if (expectedDomains.isEmpty() || validateEmailDomainMatch(',
     '            Set<String> expectedDomains = resolveExpectedDomainsForManagedUser(organization, context, user);\n            if (validateEmailDomainMatch('),
]
