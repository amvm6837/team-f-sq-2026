# Test Design — Exceptional Behavior Test Cases

Exceptional-behavior test cases for every component, tested in isolation with dependencies replaced by test doubles. Each case documents: ID, component, condition, technique, inputs, and expected result.

## 1. OrganizationEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-1.1 | OrganizationEntity | Insert with null id | Exceptional (EP invalid) | id=null, name="Test", realmId="r1" | Persistence rejected; row left unchanged |
| EX-1.2 | OrganizationEntity | Insert with null realmId | Exceptional (EP invalid) | id="e1", name="Test", realmId=null | Persistence rejected; row left unchanged |
| EX-1.3 | OrganizationEntity | Insert duplicate name in same realm | Exceptional (EP invalid) | id="e2", name="Dup", realmId="r1" (when "Dup" exists in r1) | Insert rejected; existing row unchanged |

## 2. OrganizationDomainEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-2.1 | OrganizationDomainEntity | Insert with null name | Exceptional (EP invalid) | id="d1", name=null, verified=true, realmId="r1" | Insert rejected; row left unchanged |
| EX-2.2 | OrganizationDomainEntity | Insert with null verified | Exceptional (EP invalid) | id="d1", name="x.com", verified=null, realmId="r1" | Insert rejected; row left unchanged |
| EX-2.3 | OrganizationDomainEntity | Insert with null realmId | Exceptional (EP invalid) | id="d1", name="x.com", verified=true, realmId=null | Insert rejected; row left unchanged |
| EX-2.4 | OrganizationDomainEntity | Insert with null autoRedirect | Exceptional (EP invalid) | id="d1", name="x.com", verified=true, realmId="r1", autoRedirect=null | Insert rejected; row left unchanged |

## 3. OrganizationMemberValidator — Logic component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-3.1 | OrganizationMemberValidator | Blank email | Exceptional (decision table) | email="", org resolved, user is member | ValidationError: "Email not set" |
| EX-3.2 | OrganizationMemberValidator | Non-matching email domain | Exceptional (decision table) | email="user@evil.com", domains={acme.com}, user is managed | ValidationError: "Email domain does not match any domain from the organization" |
| EX-3.3 | OrganizationMemberValidator | Null organization | Exceptional (decision table) | email="user@acme.com", org=null | Validation skipped; no error |
| EX-3.4 | OrganizationMemberValidator | User not member, non-IDP_REVIEW | Exceptional (decision table) | email="user@acme.com", user not member, context≠IDP_REVIEW | Validation skipped; no error |

## 4. OrganizationResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-4.1 | OrganizationResource | GET non-existent organization | Exceptional (decision table) | orgId="org-999", method=GET | Returns 404 Not Found |
| EX-4.2 | OrganizationResource | GET without permission | Exceptional (decision table) | orgId="org-001", method=GET, no view permission | Returns 403 Forbidden |

## 5. OrganizationsResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-5.1 | OrganizationsResource | POST create without permission | Exceptional (decision table) | body={name, alias}, method=POST, no create permission | Returns 403 Forbidden |
| EX-5.2 | OrganizationsResource | POST create duplicate alias | Exceptional (decision table) | body={name, alias="dup"}, method=POST, alias exists | Returns 409 Conflict or 400 Bad Request |

## 6. DetailOrganization — UI component

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| EX-6.1 | DetailOrganization | Organization not found (404) | Exceptional (decision table) | orgId="org-999", backend returns 404 | Error alert; "notFound" message |
| EX-6.2 | DetailOrganization | Save with network failure | Exceptional (decision table) | form valid, save clicked, network unavailable | Error alert via addError |

## Verification

Every component has at least one isolated exceptional-behavior test case:
- OrganizationEntity: 3 cases (EX-1.1, EX-1.2, EX-1.3)
- OrganizationDomainEntity: 4 cases (EX-2.1 through EX-2.4)
- OrganizationMemberValidator: 4 cases (EX-3.1 through EX-3.4)
- OrganizationResource: 2 cases (EX-4.1, EX-4.2)
- OrganizationsResource: 2 cases (EX-5.1, EX-5.2)
- DetailOrganization: 2 cases (EX-6.1, EX-6.2)

All exceptional cases are designed to be run in isolation with dependencies replaced by test doubles (stubs, mocks, or fakes).
