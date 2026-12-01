# Test Design — State Transition & Decision Table

Test cases derived from component contracts using state transition testing and decision tables. Each case documents: ID, component, condition, technique, inputs, and expected result.

## 1. OrganizationEntity — State Transition (enabled/disabled lifecycle)

States: ACTIVE (enabled=true), DISABLED (enabled=false)
Transitions: ACTIVE→DISABLED (disable), DISABLED→ACTIVE (enable), ACTIVE→ACTIVE (no-op), DISABLED→DISABLED (no-op)

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| ST-1.1 | OrganizationEntity | ACTIVE → DISABLED (disable org) | State transition | Current state: enabled=true; Input: setEnabled(false) | State becomes DISABLED; enabled=false persisted |
| ST-1.2 | OrganizationEntity | DISABLED → ACTIVE (enable org) | State transition | Current state: enabled=false; Input: setEnabled(true) | State becomes ACTIVE; enabled=true persisted |
| ST-1.3 | OrganizationEntity | ACTIVE → ACTIVE (no-op) | State transition | Current state: enabled=true; Input: setEnabled(true) | State remains ACTIVE; no change |
| ST-1.4 | OrganizationEntity | DISABLED → DISABLED (no-op) | State transition | Current state: enabled=false; Input: setEnabled(false) | State remains DISABLED; no change |
| ST-1.5 | OrganizationEntity | Invalid transition from null state | State transition (exceptional) | Current state: null (new entity); Input: setEnabled(false) | State becomes DISABLED; initial persist with enabled=false |

## 2. OrganizationDomainEntity — State Transition (verified/unverified, autoRedirect)

States: UNVERIFIED (verified=false), VERIFIED (verified=true)
Auto-redirect states: AUTO_OFF (autoRedirect=false), AUTO_ON (autoRedirect=true)

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| ST-2.1 | OrganizationDomainEntity | UNVERIFIED → VERIFIED (verify domain) | State transition | Current: verified=false; Input: setVerified(true) | State becomes VERIFIED; verified=true persisted |
| ST-2.2 | OrganizationDomainEntity | VERIFIED → UNVERIFIED (unverify domain) | State transition | Current: verified=true; Input: setVerified(false) | State becomes UNVERIFIED; verified=false persisted |
| ST-2.3 | OrganizationDomainEntity | AUTO_OFF → AUTO_ON (enable auto-redirect) | State transition | Current: autoRedirect=false; Input: setAutoRedirect(true) | State becomes AUTO_ON; autoRedirect=true persisted |
| ST-2.4 | OrganizationDomainEntity | AUTO_ON → AUTO_OFF (disable auto-redirect) | State transition | Current: autoRedirect=true; Input: setAutoRedirect(false) | State becomes AUTO_OFF; autoRedirect=false persisted |

## 3. OrganizationMemberValidator — Decision Table (email domain validation)

Conditions: email blank, email valid format, org resolved, user is member, domain matches
Actions: add "Email not set" error, add domain mismatch error, no error (skip), delegate to emailValidator

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| DT-3.1 | OrganizationMemberValidator | email blank → "Email not set" | Decision table | email="", org resolved, user is member | ValidationError: "Email not set" |
| DT-3.2 | OrganizationMemberValidator | email invalid format → delegate | Decision table | email="bad-email", org resolved, user is member | Delegates to emailValidator(); no domain error |
| DT-3.3 | OrganizationMemberValidator | email valid, domain matches → no error | Decision table | email="user@acme.com", domains={acme.com}, user is member | No validation error |
| DT-3.4 | OrganizationMemberValidator | email valid, domain mismatch → error | Decision table | email="user@other.com", domains={acme.com}, user is member | ValidationError: "Email domain does not match any domain from the organization" |
| DT-3.5 | OrganizationMemberValidator | org null → skip validation | Decision table (exceptional) | email="user@acme.com", org=null | Validation skipped; no error |
| DT-3.6 | OrganizationMemberValidator | user not member, not IDP_REVIEW → skip | Decision table | email="user@acme.com", user not member, context≠IDP_REVIEW | Validation skipped; no error |
| DT-3.7 | OrganizationMemberValidator | IDP_REVIEW, no expected domains → skip | Decision table | email="user@acme.com", context=IDP_REVIEW, expectedDomains empty | Validation skipped; no error |

## 4. OrganizationResource — Decision Table (API handler authorization)

Conditions: org exists, caller has permission, HTTP method
Actions: return 200/204, return 404, return 403

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| DT-4.1 | OrganizationResource | org exists + GET + permission → 200 | Decision table | orgId="org-001" (exists), method=GET, has view permission | Returns 200 with organization |
| DT-4.2 | OrganizationResource | org missing + GET → 404 | Decision table | orgId="org-999" (missing), method=GET | Returns 404 Not Found |
| DT-4.3 | OrganizationResource | org exists + GET + no permission → 403 | Decision table | orgId="org-001" (exists), method=GET, no view permission | Returns 403 Forbidden |
| DT-4.4 | OrganizationResource | org exists + PUT + permission → 200 | Decision table | orgId="org-001" (exists), method=PUT, has edit permission | Returns 200 with updated org |
| DT-4.5 | OrganizationResource | org exists + DELETE + permission → 204 | Decision table | orgId="org-001" (exists), method=DELETE, has delete permission | Returns 204 No Content |

## 5. OrganizationsResource — Decision Table (list/create)

Conditions: realm valid, caller has permission, payload valid, alias unique
Actions: return 200 list, return 201 created, return 403, return 400/409

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| DT-5.1 | OrganizationsResource | GET list + permission → 200 | Decision table | realmId="realm-01" (valid), method=GET, has view permission | Returns 200 with org list |
| DT-5.2 | OrganizationsResource | POST create + permission + valid → 201 | Decision table | body={name, alias} (valid), method=POST, has create permission, alias unique | Returns 201 Created |
| DT-5.3 | OrganizationsResource | POST create + no permission → 403 | Decision table | body={name, alias}, method=POST, no create permission | Returns 403 Forbidden |
| DT-5.4 | OrganizationsResource | POST create + duplicate alias → 409/400 | Decision table | body={name, alias="existing"}, method=POST, has create permission, alias not unique | Returns 409 Conflict or 400 Bad Request |

## 6. DetailOrganization — Decision Table (UI save flow)

Conditions: org data loaded, form valid, network available, save clicked
Actions: show form, show success alert, show error alert, show not found

| ID | Component | Condition | Technique | Inputs | Expected result |
|---|---|---|---|---|---|
| DT-6.1 | DetailOrganization | org loaded + form valid + save clicked → success | Decision table | org data loaded, form valid, network available, save clicked | PUT request sent; success alert shown |
| DT-6.2 | DetailOrganization | org not found → error | Decision table | orgId invalid, backend returns 404 | Error alert; "notFound" message |
| DT-6.3 | DetailOrganization | save clicked + network failure → error | Decision table | form valid, save clicked, network unavailable | Error alert via addError |
| DT-6.4 | DetailOrganization | org loaded + no save action → form displayed | Decision table | org data loaded, no save clicked | Form displayed with org data; no alert |
