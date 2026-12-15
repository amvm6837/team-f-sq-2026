# Test Design — Equivalence Partitioning & Boundary Value Analysis

Test cases derived from component contracts using equivalence partitioning (EP) and boundary value analysis (BVA). Each case documents: ID, component, condition, technique, inputs, and expected result.

## 1. OrganizationEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-1.1 | OrganizationEntity | Valid organization with all required fields | EP (valid) | id="org-001", name="Acme Corp", alias="acme", enabled=true, realmId="realm-01" | Row inserted into ORG table with all columns populated |
| EP-1.2 | OrganizationEntity | Null id | EP (invalid) | id=null, name="Acme Corp", realmId="realm-01" | Persistence rejected; row left unchanged |
| EP-1.3 | OrganizationEntity | Null realmId | EP (invalid) | id="org-001", name="Acme Corp", realmId=null | Persistence rejected; row left unchanged |
| EP-1.4 | OrganizationEntity | Duplicate name within same realm | EP (invalid) | id="org-002", name="Acme Corp", alias="acme2", realmId="realm-01" (when "Acme Corp" already exists in realm-01) | Insert rejected; existing row unchanged |
| BVA-1.1 | OrganizationEntity | id at max length (36 chars) | BVA (boundary) | id="a".repeat(36), name="Acme Corp", realmId="realm-01" | Row inserted successfully |
| BVA-1.2 | OrganizationEntity | id exceeding max length (37 chars) | BVA (boundary) | id="a".repeat(37), name="Acme Corp", realmId="realm-01" | Persistence rejected; row left unchanged |
| BVA-1.3 | OrganizationEntity | empty name | BVA (boundary) | id="org-001", name="", realmId="realm-01" | Insert accepted (no NOT NULL constraint on name) **(assumption)** |

## 2. OrganizationDomainEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-2.1 | OrganizationDomainEntity | Valid domain with all NOT NULL fields | EP (valid) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=false | Row inserted into ORG_DOMAIN table |
| EP-2.2 | OrganizationDomainEntity | Null name | EP (invalid) | id="dom-001", name=null, verified=true, realmId="realm-01" | Insert rejected; row left unchanged |
| EP-2.3 | OrganizationDomainEntity | Null verified | EP (invalid) | id="dom-001", name="example.com", verified=null, realmId="realm-01" | Insert rejected; row left unchanged |
| EP-2.4 | OrganizationDomainEntity | Null realmId | EP (invalid) | id="dom-001", name="example.com", verified=true, realmId=null | Insert rejected; row left unchanged |
| EP-2.5 | OrganizationDomainEntity | Null autoRedirect | EP (invalid) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=null | Insert rejected; row left unchanged |
| BVA-2.1 | OrganizationDomainEntity | Empty domain name | BVA (boundary) | id="dom-001", name="", verified=true, realmId="realm-01" | Insert accepted (empty string is not null) **(assumption)** |

## 3. OrganizationMemberValidator — Logic component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-3.1 | OrganizationMemberValidator | Valid email, matching domain, managed user | EP (valid) | email="user@acme.com", organization domains={acme.com}, user is managed | No validation error |
| EP-3.2 | OrganizationMemberValidator | Valid email, non-matching domain, managed user | EP (invalid) | email="user@other.com", organization domains={acme.com}, user is managed | ValidationError: "Email domain does not match any domain from the organization" |
| EP-3.3 | OrganizationMemberValidator | Blank email | EP (invalid) | email="", organization domains={acme.com} | ValidationError: "Email not set" |
| EP-3.4 | OrganizationMemberValidator | Invalid email format | EP (invalid) | email="not-an-email", organization domains={acme.com} | Delegates to emailValidator(); no domain check performed |
| EP-3.5 | OrganizationMemberValidator | Null organization (user not resolvable) | EP (invalid) | email="user@acme.com", organization=null | Validation skipped; no error |
| EP-3.6 | OrganizationMemberValidator | Unmanaged user (realm user linked to org) | EP (valid boundary) | email="user@any.com", organization domains={acme.com}, user is unmanaged | Validation skipped; no error |
| BVA-3.1 | OrganizationMemberValidator | Email with wildcard domain match | BVA (boundary) | email="user@sub.acme.com", organization domains={*.acme.com} | ValidationError (wildcard matching may not apply) **(assumption)** |

## 4. OrganizationResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-4.1 | OrganizationResource | GET existing organization | EP (valid) | orgId="org-001", realmId="realm-01", caller has view permission | Returns 200 with organization representation |
| EP-4.2 | OrganizationResource | GET non-existent organization | EP (invalid) | orgId="org-999", realmId="realm-01" | Returns 404 Not Found |
| EP-4.3 | OrganizationResource | PUT valid update | EP (valid) | orgId="org-001", body={name="New Name"}, caller has edit permission | Returns 200 with updated organization |
| EP-4.4 | OrganizationResource | DELETE existing organization | EP (valid) | orgId="org-001", caller has delete permission | Returns 204 No Content |
| EP-4.5 | OrganizationResource | GET without permission | EP (invalid) | orgId="org-001", caller lacks view permission | Returns 403 Forbidden |

## 5. OrganizationsResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-5.1 | OrganizationsResource | GET list with valid realm | EP (valid) | realmId="realm-01", caller has view permission | Returns 200 with paginated organization list |
| EP-5.2 | OrganizationsResource | POST create valid organization | EP (valid) | body={name="New Org", alias="new-org"}, caller has create permission | Returns 201 with created organization |
| EP-5.3 | OrganizationsResource | POST create duplicate alias | EP (invalid) | body={name="Dup", alias="existing-alias"}, realmId="realm-01" | Returns 409 Conflict or 400 Bad Request |
| EP-5.4 | OrganizationsResource | POST without permission | EP (invalid) | body={name="New Org"}, caller lacks create permission | Returns 403 Forbidden |

## 6. DetailOrganization — UI component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EP-6.1 | DetailOrganization | Valid organization data loaded | EP (valid) | orgId="org-001", backend returns org representation | Form populated with organization fields; tabs rendered |
| EP-6.2 | DetailOrganization | Organization not found (404) | EP (invalid) | orgId="org-999", backend returns 404 | Error alert displayed; "notFound" message shown |
| EP-6.3 | DetailOrganization | Save with valid form | EP (valid) | Form fields filled, valid data, save clicked | PUT request sent; success alert displayed |
| EP-6.4 | DetailOrganization | Save with network failure | EP (invalid) | Save clicked, backend unreachable | Error alert displayed via addError |
| EP-6.5 | DetailOrganization | Empty organization list state | EP (valid boundary) | No organization matches query | Empty-state rendering (handled by parent route) **(assumption)** |
