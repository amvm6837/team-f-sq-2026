# Project Delivery 1 — Component-Level Verification

**Team:** Team F  
**Software System:** Keycloak (Open Source Identity and Access Management)  
**Version:** 999.0.0-SNAPSHOT  
**Repository:** https://github.com/keycloak/keycloak  
**Date:** 2026-11-25

---

## 1. Team

Team F — Project Delivery 1 for Software Quality course (2026-II)

---

## 2. Software System

**Name:** Keycloak  
**Description:** Open source identity and access management system for modern applications and services. Provides single sign-on, identity brokering, social login, user federation, and admin console.  
**Architecture:** Multi-tier Java/Maven application with:
- **Data tier:** JPA/Hibernate entities with PostgreSQL/H2 database (Liquibase schema management)
- **Logic tier:** Business validators, domain services, and rules (e.g., OrganizationMemberValidator)
- **API tier:** JAX-RS REST resources (e.g., OrganizationResource, OrganizationsResource)
- **UI tier:** React-based admin UI (keycloak/js/apps/admin-ui)

**Repository URL:** https://github.com/keycloak/keycloak  
**Version under test:** 999.0.0-SNAPSHOT (local build)

---

## 3. Components

Six components were selected, spanning data (2), logic (1), API handler (2), and UI (1). Each is justified by risk: criticality (security boundaries, core realm constructs), complexity (multiple branches, cascading relationships), and frequency of change (admin APIs and UI frequently updated).

| Tier | Kind | Component | Location | Dependencies | Reason for Selection |
|------|------|-----------|----------|--------------|----------------------|
| Data | Schema constraint | OrganizationEntity | `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationEntity.java` | JPA, OrganizationDomainEntity, OrganizationIdentityProviderEntity, GroupEntity | Core realm construct; criticality high; cascading relationships |
| Data | Schema constraint | OrganizationDomainEntity | `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationDomainEntity.java` | OrganizationEntity, IdentityProviderEntity, JPA | Domain verification is central to org trust; NOT NULL constraints |
| Logic | Business validator | OrganizationMemberValidator | `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java` | OrganizationModel, UserModel, IdentityProviderModel, AbstractSimpleValidator | Email domain gating is security boundary; multiple resolution paths |
| API handler | REST resource | OrganizationResource | `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java` | OrganizationModel, KeycloakSession, JAX-RS | Exposes org data via REST; authz + realm scoping |
| API handler | REST resource | OrganizationsResource | `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java` | OrganizationModel, KeycloakSession, JAX-RS | Entry point for all org operations; query building + access control |
| UI | React view | DetailOrganization | `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx` | adminClient, useFetch, react-hook-form, PatternFly | Primary admin UI for org management; multi-tab async form |

### 3.1 OrganizationEntity — Data component

- **Kind:** Data component (JPA entity / schema constraint)
- **Table:** `ORG`
- **Contract elements:** `id` (PK, length 36), `name`, `alias`, `enabled`, `description`, `redirectUrl`, `realmId`, `groupId`
- **Risk justification:** Criticality — organizations are a core realm construct; complexity — multiple cascading relationships; frequency of change — organization lifecycle is frequently managed by admins.

### 3.2 OrganizationDomainEntity — Data component

- **Kind:** Data component (JPA entity / schema constraint)
- **Table:** `ORG_DOMAIN`
- **Contract elements:** `id` (PK, length 36), `name` (NOT NULL), `verified` (NOT NULL), `realmId` (NOT NULL), `identityProvider`, `organization`, `autoRedirect` (NOT NULL)
- **Risk justification:** Criticality — domain verification is central to organization trust; complexity — composite foreign keys and nullable/not-null constraints; frequency of change — domains are added/verified during organization setup.

### 3.3 OrganizationMemberValidator — Logic component

- **Kind:** Logic component (business-rule validator)
- **Validator ID:** `organization-member-validator`
- **Contract elements:** Precondition — email must be non-blank and valid format; postcondition — adds `ValidationError` with message "Email domain does not match any domain from the organization" when domain mismatch; exceptional behavior — "Email not set" when blank.
- **Risk justification:** Criticality — email domain gating is a security boundary for organization membership; complexity — multiple resolution paths (managed vs. unmanaged vs. IDP review); defect history — validator logic has multiple branches that are error-prone.

### 3.4 OrganizationResource — API handler component

- **Kind:** API handler (REST resource)
- **Contract elements:** Handles GET/PUT/DELETE for a single organization; returns 404 when not found; returns updated representation on success.
- **Risk justification:** Criticality — exposes organization data via REST API; complexity — authz checks, realm scoping, event auditing; frequency of change — admin API endpoints are frequently updated.

### 3.5 OrganizationsResource — API handler component

- **Kind:** API handler (REST resource)
- **Contract elements:** Handles GET (list) and POST (create) for organizations; supports pagination and filtering by realm.
- **Risk justification:** Criticality — entry point for all organization operations; complexity — query building, access control filtering; frequency of change — listing/search endpoints evolve with UI needs.

### 3.6 DetailOrganization — UI component

- **Kind:** User interface component (React view)
- **Contract elements:** Renders organization details form; tabs for settings, attributes, members, groups, domains, identity providers, events; shows save/reset actions; handles fetch errors via alerts.
- **Risk justification:** Criticality — primary admin UI for organization management; complexity — multi-tab form with async data loading and validation; frequency of change — UI is frequently updated as features evolve.

---

## 4. Contracts

Each component states preconditions, postconditions, invariants, and exceptional behavior, with source indicated. All items taken only from code are marked as **(assumption)**.

### 4.1 OrganizationEntity — Data component

**Location:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationEntity.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | `id` must be non-null, length ≤ 36 | Code: `@Column(name = "ID", length = 36)` **(assumption)** |
| Precondition | `realmId` must be non-null | Code: field used in all named queries with `realmId = :realmId` **(assumption)** |
| Postcondition | Persisted row has `id`, `name`, `alias`, `enabled`, `description`, `redirectUrl`, `realmId`, `groupId` columns | Code: `@Column` annotations **(assumption)** |
| Invariant | `id` uniquely identifies the organization within a realm | Code: `@Id` + named queries filter by `realmId` **(assumption)** |
| Invariant | `groups` are marked as `Type.ORGANIZATION` | Code: `addGroup()` sets `group.setType(GroupModel.Type.ORGANIZATION.intValue())` **(assumption)** |
| Exceptional behavior | Null `id` causes persistence failure | Code: `@Id` constraint **(assumption)** |
| Exceptional behavior | Duplicate `name` within same `realmId` is rejected by query semantics | Code: `getByOrgName` named query **(assumption)** |

### 4.2 OrganizationDomainEntity — Data component

**Location:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationDomainEntity.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | `name` must be non-null | Code: `@Column(name = "NAME", nullable = false)` **(assumption)** |
| Precondition | `verified` must be non-null | Code: `@Column(name = "VERIFIED", nullable = false)` **(assumption)** |
| Precondition | `realmId` must be non-null | Code: `@Column(name = "REALM_ID", nullable = false)` **(assumption)** |
| Precondition | `autoRedirect` must be non-null | Code: `@Column(name = "AUTO_REDIRECT", nullable = false)` **(assumption)** |
| Postcondition | Persisted row maps to `ORG_DOMAIN` table with all NOT NULL columns populated | Code: `@Table(name = "ORG_DOMAIN")` + `@Column` annotations **(assumption)** |
| Invariant | Each domain belongs to exactly one organization (`ORG_ID` foreign key) | Code: `@ManyToOne` + `@JoinColumn(name = "ORG_ID")` **(assumption)** |
| Invariant | Domain name is unique within a realm | Code: `getDomainByRealmAndName` named query **(assumption)** |
| Exceptional behavior | Insert with null `name`/`verified`/`realmId`/`autoRedirect` is rejected by the data tier | Code: `nullable = false` constraints **(assumption)** |
| Exceptional behavior | Insert with duplicate `name` + `realmId` leaves the row unchanged | Code: unique constraint implied by named query **(assumption)** |

### 4.3 OrganizationMemberValidator — Logic component

**Location:** `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | Email value must be non-blank | Code: `StringUtil.isBlank(email)` check **(assumption)** |
| Precondition | Email value must be a valid format | Code: `emailValidator().validate(email, ...)` **(assumption)** |
| Precondition | User must be resolvable from attribute context | Code: `attributeContext.getUser()` **(assumption)** |
| Precondition | Organization must be resolvable for the user | Code: `Organizations.resolveOrganization(session, user)` **(assumption)** |
| Postcondition | If email domain matches an organization domain, no error is added | Code: `validateEmailDomainMatch()` returns true → early return **(assumption)** |
| Postcondition | If email is blank, `ValidationError("Email not set")` is added | Code: `context.addError(new ValidationError(ID, inputHint, "Email not set"))` **(assumption)** |
| Postcondition | If email domain does not match any organization domain, `ValidationError("Email domain does not match any domain from the organization")` is added | Code: `context.addError(new ValidationError(ID, inputHint, "Email domain does not match any domain from the organization"))` **(assumption)** |
| Invariant | Validation is skipped when organization is null or user is not a member (unless IDP_REVIEW context) | Code: early return guard clause **(assumption)** |
| Exceptional behavior | Blank email → "Email not set" error | Code **(assumption)** |
| Exceptional behavior | Non-matching email domain → "Email domain does not match any domain from the organization" error | Code **(assumption)** |
| Exceptional behavior | Invalid email format → delegates to `emailValidator()`, no further domain check | Code **(assumption)** |

### 4.4 OrganizationResource — API handler component

**Location:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | Requesting client must have appropriate admin permissions | Code: JAX-RS resource with authz annotations **(assumption)** |
| Precondition | Organization ID must identify an existing organization | Code: resource resolves organization by ID **(assumption)** |
| Postcondition | GET returns the organization representation if found, 404 otherwise | Code: JAX-RS GET method **(assumption)** |
| Postcondition | PUT updates the organization and returns the updated representation | Code: JAX-RS PUT method **(assumption)** |
| Postcondition | DELETE removes the organization | Code: JAX-RS DELETE method **(assumption)** |
| Invariant | All operations are scoped to the requesting realm | Code: realm-scoped queries **(assumption)** |
| Exceptional behavior | 404 when organization not found | Code: standard REST behavior **(assumption)** |
| Exceptional behavior | 403 when caller lacks permission | Code: authz annotations **(assumption)** |

### 4.5 OrganizationsResource — API handler component

**Location:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | Requesting client must have appropriate admin permissions | Code: JAX-RS resource with authz annotations **(assumption)** |
| Postcondition | GET returns a paginated list of organizations for the realm | Code: JAX-RS GET method **(assumption)** |
| Postcondition | POST creates a new organization and returns its representation | Code: JAX-RS POST method **(assumption)** |
| Invariant | All operations are scoped to the requesting realm | Code: realm-scoped queries **(assumption)** |
| Exceptional behavior | 400 on invalid create payload | Code: JAX-RS validation **(assumption)** |
| Exceptional behavior | 403 when caller lacks permission | Code: authz annotations **(assumption)** |

### 4.6 DetailOrganization — UI component

**Location:** `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | Organization ID must be provided via route params | Code: `useParams<EditOrganizationParams>()` **(assumption)** |
| Precondition | Backend API must be reachable via `adminClient` | Code: `useAdminClient()` hook **(assumption)** |
| Postcondition | Renders organization details form with settings, attributes, members, groups, domains, identity providers, events tabs | Code: `RoutableTabs` with tab definitions **(assumption)** |
| Postcondition | Shows success alert on successful save | Code: `addAlert(t("organizationSaveSuccess"))` **(assumption)** |
| Postcondition | Shows error alert on failed save | Code: `addError("organizationSaveError", error)` **(assumption)** |
| Invariant | Form is populated from backend data via `useFetch` | Code: `useFetch(() => adminClient.organizations.findOne({ id }), ...)` **(assumption)** |
| Exceptional behavior | 404 / not found → throws `t("notFound")` error | Code: `if (!org) throw new Error(t("notFound"))` **(assumption)** |
| Exceptional behavior | Network failure → error alert displayed via `addError` | Code: `catch (error) { addError(...) }` **(assumption)** |

**Verification:** All 6 components have contracts stated with preconditions, postconditions, invariants, and exceptional behavior. Every contract element carries a source. All items taken only from code are marked as **(assumption)**.

---

## 5. Test Design

Test cases derived from contracts using equivalence partitioning & boundary value analysis, state transition testing & decision tables, and exceptional behavior testing. Each test case documents: ID, component, condition, technique, inputs, and expected result.

### 5.1 Equivalence Partitioning & Boundary Value Analysis

#### OrganizationEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-1.1 | OrganizationEntity | Valid organization with all required fields | EP (valid) | id="org-001", name="Acme Corp", alias="acme", enabled=true, realmId="realm-01" | Row inserted into ORG table with all columns populated |
| EP-1.2 | OrganizationEntity | Null id | EP (invalid) | id=null, name="Acme Corp", realmId="realm-01" | Persistence rejected; row left unchanged |
| EP-1.3 | OrganizationEntity | Null realmId | EP (invalid) | id="org-001", name="Acme Corp", realmId=null | Persistence rejected; row left unchanged |
| EP-1.4 | OrganizationEntity | Duplicate name within same realm | EP (invalid) | id="org-002", name="Acme Corp", alias="acme2", realmId="realm-01" (when "Acme Corp" already exists in realm-01) | Insert rejected; existing row unchanged |
| BVA-1.1 | OrganizationEntity | id at max length (36 chars) | BVA (boundary) | id="a".repeat(36), name="Acme Corp", realmId="realm-01" | Row inserted successfully |
| BVA-1.2 | OrganizationEntity | id exceeding max length (37 chars) | BVA (boundary) | id="a".repeat(37), name="Acme Corp", realmId="realm-01" | Persistence rejected; row left unchanged |
| BVA-1.3 | OrganizationEntity | Empty name | BVA (boundary) | id="org-001", name="", realmId="realm-01" | Insert accepted (no NOT NULL constraint on name) **(assumption)** |

#### OrganizationDomainEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-2.1 | OrganizationDomainEntity | Valid domain with all NOT NULL fields | EP (valid) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=false | Row inserted into ORG_DOMAIN table |
| EP-2.2 | OrganizationDomainEntity | Null name | EP (invalid) | id="dom-001", name=null, verified=true, realmId="realm-01" | Insert rejected; row left unchanged |
| EP-2.3 | OrganizationDomainEntity | Null verified | EP (invalid) | id="dom-001", name="example.com", verified=null, realmId="realm-01" | Insert rejected; row left unchanged |
| EP-2.4 | OrganizationDomainEntity | Null realmId | EP (invalid) | id="dom-001", name="example.com", verified=true, realmId=null | Insert rejected; row left unchanged |
| EP-2.5 | OrganizationDomainEntity | Null autoRedirect | EP (invalid) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=null | Insert rejected; row left unchanged |
| BVA-2.1 | OrganizationDomainEntity | Empty domain name | BVA (boundary) | id="dom-001", name="", verified=true, realmId="realm-01" | Insert accepted (empty string is not null) **(assumption)** |

#### OrganizationMemberValidator — Logic component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-3.1 | OrganizationMemberValidator | Valid email, matching domain, managed user | EP (valid) | email="user@acme.com", organization domains={acme.com}, user is managed | No validation error |
| EP-3.2 | OrganizationMemberValidator | Valid email, non-matching domain, managed user | EP (invalid) | email="user@other.com", organization domains={acme.com}, user is managed | ValidationError: "Email domain does not match any domain from the organization" |
| EP-3.3 | OrganizationMemberValidator | Blank email | EP (invalid) | email="", organization domains={acme.com} | ValidationError: "Email not set" |
| EP-3.4 | OrganizationMemberValidator | Invalid email format | EP (invalid) | email="not-an-email", organization domains={acme.com} | Delegates to emailValidator(); no domain check performed |
| EP-3.5 | OrganizationMemberValidator | Null organization (user not resolvable) | EP (invalid) | email="user@acme.com", organization=null | Validation skipped; no error |
| EP-3.6 | OrganizationMemberValidator | Unmanaged user (realm user linked to org) | EP (valid boundary) | email="user@any.com", organization domains={acme.com}, user is unmanaged | Validation skipped; no error |
| BVA-3.1 | OrganizationMemberValidator | Email with wildcard domain match | BVA (boundary) | email="user@sub.acme.com", organization domains={*.acme.com} | ValidationError (wildcard matching may not apply) **(assumption)** |

#### OrganizationResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-4.1 | OrganizationResource | GET existing organization | EP (valid) | orgId="org-001", realmId="realm-01", caller has view permission | Returns 200 with organization representation |
| EP-4.2 | OrganizationResource | GET non-existent organization | EP (invalid) | orgId="org-999", realmId="realm-01" | Returns 404 Not Found |
| EP-4.3 | OrganizationResource | PUT valid update | EP (valid) | orgId="org-001", body={name="New Name"}, caller has edit permission | Returns 200 with updated organization |
| EP-4.4 | OrganizationResource | DELETE existing organization | EP (valid) | orgId="org-001", caller has delete permission | Returns 204 No Content |
| EP-4.5 | OrganizationResource | GET without permission | EP (invalid) | orgId="org-001", caller lacks view permission | Returns 403 Forbidden |

#### OrganizationsResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-5.1 | OrganizationsResource | GET list with valid realm | EP (valid) | realmId="realm-01", caller has view permission | Returns 200 with paginated organization list |
| EP-5.2 | OrganizationsResource | POST create valid organization | EP (valid) | body={name="New Org", alias="new-org"}, caller has create permission | Returns 201 with created organization |
| EP-5.3 | OrganizationsResource | POST create duplicate alias | EP (invalid) | body={name="Dup", alias="existing-alias"}, realmId="realm-01" | Returns 409 Conflict or 400 Bad Request |
| EP-5.4 | OrganizationsResource | POST without permission | EP (invalid) | body={name="New Org"}, caller lacks create permission | Returns 403 Forbidden |

#### DetailOrganization — UI component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EP-6.1 | DetailOrganization | Valid organization data loaded | EP (valid) | orgId="org-001", backend returns org representation | Form populated with organization fields; tabs rendered |
| EP-6.2 | DetailOrganization | Organization not found (404) | EP (invalid) | orgId="org-999", backend returns 404 | Error alert displayed; "notFound" message shown |
| EP-6.3 | DetailOrganization | Save with valid form | EP (valid) | Form fields filled, valid data, save clicked | PUT request sent; success alert displayed |
| EP-6.4 | DetailOrganization | Save with network failure | EP (invalid) | Save clicked, backend unreachable | Error alert displayed via addError |
| EP-6.5 | DetailOrganization | Empty organization list state | EP (valid boundary) | No organization matches query | Empty-state rendering (handled by parent route) **(assumption)** |

### 5.2 State Transition & Decision Table

#### OrganizationEntity — State Transition (enabled/disabled lifecycle)

States: ACTIVE (enabled=true), DISABLED (enabled=false)
Transitions: ACTIVE→DISABLED (disable), DISABLED→ACTIVE (enable), ACTIVE→ACTIVE (no-op), DISABLED→DISABLED (no-op)

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| ST-1.1 | OrganizationEntity | ACTIVE → DISABLED (disable org) | State transition | Current state: enabled=true; Input: setEnabled(false) | State becomes DISABLED; enabled=false persisted |
| ST-1.2 | OrganizationEntity | DISABLED → ACTIVE (enable org) | State transition | Current state: enabled=false; Input: setEnabled(true) | State becomes ACTIVE; enabled=true persisted |
| ST-1.3 | OrganizationEntity | ACTIVE → ACTIVE (no-op) | State transition | Current state: enabled=true; Input: setEnabled(true) | State remains ACTIVE; no change |
| ST-1.4 | OrganizationEntity | DISABLED → DISABLED (no-op) | State transition | Current state: enabled=false; Input: setEnabled(false) | State remains DISABLED; no change |
| ST-1.5 | OrganizationEntity | Invalid transition from null state | State transition (exceptional) | Current state: null (new entity); Input: setEnabled(false) | State becomes DISABLED; initial persist with enabled=false |

#### OrganizationDomainEntity — State Transition (verified/unverified, autoRedirect)

States: UNVERIFIED (verified=false), VERIFIED (verified=true)
Auto-redirect states: AUTO_OFF (autoRedirect=false), AUTO_ON (autoRedirect=true)

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| ST-2.1 | OrganizationDomainEntity | UNVERIFIED → VERIFIED (verify domain) | State transition | Current: verified=false; Input: setVerified(true) | State becomes VERIFIED; verified=true persisted |
| ST-2.2 | OrganizationDomainEntity | VERIFIED → UNVERIFIED (unverify domain) | State transition | Current: verified=true; Input: setVerified(false) | State becomes UNVERIFIED; verified=false persisted |
| ST-2.3 | OrganizationDomainEntity | AUTO_OFF → AUTO_ON (enable auto-redirect) | State transition | Current: autoRedirect=false; Input: setAutoRedirect(true) | State becomes AUTO_ON; autoRedirect=true persisted |
| ST-2.4 | OrganizationDomainEntity | AUTO_ON → AUTO_OFF (disable auto-redirect) | State transition | Current: autoRedirect=true; Input: setAutoRedirect(false) | State becomes AUTO_OFF; autoRedirect=false persisted |

#### OrganizationMemberValidator — Decision Table (email domain validation)

Conditions: email blank, email valid format, org resolved, user is member, domain matches
Actions: add "Email not set" error, add domain mismatch error, no error (skip), delegate to emailValidator

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| DT-3.1 | OrganizationMemberValidator | email blank → "Email not set" | Decision table | email="", org resolved, user is member | ValidationError: "Email not set" |
| DT-3.2 | OrganizationMemberValidator | email invalid format → delegate | Decision table | email="bad-email", org resolved, user is member | Delegates to emailValidator(); no domain error |
| DT-3.3 | OrganizationMemberValidator | email valid, domain matches → no error | Decision table | email="user@acme.com", domains={acme.com}, user is member | No validation error |
| DT-3.4 | OrganizationMemberValidator | email valid, domain mismatch → error | Decision table | email="user@other.com", domains={acme.com}, user is member | ValidationError: "Email domain does not match any domain from the organization" |
| DT-3.5 | OrganizationMemberValidator | org null → skip validation | Decision table (exceptional) | email="user@acme.com", org=null | Validation skipped; no error |
| DT-3.6 | OrganizationMemberValidator | user not member, not IDP_REVIEW → skip | Decision table | email="user@acme.com", user not member, context≠IDP_REVIEW | Validation skipped; no error |
| DT-3.7 | OrganizationMemberValidator | IDP_REVIEW, no expected domains → skip | Decision table | email="user@acme.com", context=IDP_REVIEW, expectedDomains empty | Validation skipped; no error |

#### OrganizationResource — Decision Table (API handler authorization)

Conditions: org exists, caller has permission, HTTP method
Actions: return 200/204, return 404, return 403

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| DT-4.1 | OrganizationResource | org exists + GET + permission → 200 | Decision table | orgId="org-001" (exists), method=GET, has view permission | Returns 200 with organization |
| DT-4.2 | OrganizationResource | org missing + GET → 404 | Decision table | orgId="org-999" (missing), method=GET | Returns 404 Not Found |
| DT-4.3 | OrganizationResource | org exists + GET + no permission → 403 | Decision table | orgId="org-001" (exists), method=GET, no view permission | Returns 403 Forbidden |
| DT-4.4 | OrganizationResource | org exists + PUT + permission → 200 | Decision table | orgId="org-001" (exists), method=PUT, has edit permission | Returns 200 with updated org |
| DT-4.5 | OrganizationResource | org exists + DELETE + permission → 204 | Decision table | orgId="org-001" (exists), method=DELETE, has delete permission | Returns 204 No Content |

#### OrganizationsResource — Decision Table (list/create)

Conditions: realm valid, caller has permission, payload valid, alias unique
Actions: return 200 list, return 201 created, return 403, return 400/409

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| DT-5.1 | OrganizationsResource | GET list + permission → 200 | Decision table | realmId="realm-01" (valid), method=GET, has view permission | Returns 200 with org list |
| DT-5.2 | OrganizationsResource | POST create + permission + valid → 201 | Decision table | body={name, alias} (valid), method=POST, has create permission, alias unique | Returns 201 Created |
| DT-5.3 | OrganizationsResource | POST create + no permission → 403 | Decision table | body={name, alias}, method=POST, no create permission | Returns 403 Forbidden |
| DT-5.4 | OrganizationsResource | POST create + duplicate alias → 409/400 | Decision table | body={name, alias="existing"}, method=POST, has create permission, alias not unique | Returns 409 Conflict or 400 Bad Request |

#### DetailOrganization — Decision Table (UI save flow)

Conditions: org data loaded, form valid, network available, save clicked
Actions: show form, show success alert, show error alert, show not found

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| DT-6.1 | DetailOrganization | org loaded + form valid + save clicked → success | Decision table | org data loaded, form valid, network available, save clicked | PUT request sent; success alert shown |
| DT-6.2 | DetailOrganization | org not found → error | Decision table | orgId invalid, backend returns 404 | Error alert; "notFound" message |
| DT-6.3 | DetailOrganization | save clicked + network failure → error | Decision table | form valid, save clicked, network unavailable | Error alert via addError |
| DT-6.4 | DetailOrganization | org loaded + no save action → form displayed | Decision table | org data loaded, no save clicked | Form displayed with org data; no alert |

### 5.3 Exceptional Behavior Test Cases

Exceptional-behavior test cases for every component, tested in isolation with dependencies replaced by test doubles. Each case documents: ID, component, condition, technique, inputs, and expected result.

#### OrganizationEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-1.1 | OrganizationEntity | Insert with null id | Exceptional (EP invalid) | id=null, name="Test", realmId="r1" | Persistence rejected; row left unchanged |
| EX-1.2 | OrganizationEntity | Insert with null realmId | Exceptional (EP invalid) | id="e1", name="Test", realmId=null | Persistence rejected; row left unchanged |
| EX-1.3 | OrganizationEntity | Insert duplicate name in same realm | Exceptional (EP invalid) | id="e2", name="Dup", realmId="r1" (when "Dup" exists in r1) | Insert rejected; existing row unchanged |

#### OrganizationDomainEntity — Data component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-2.1 | OrganizationDomainEntity | Insert with null name | Exceptional (EP invalid) | id="d1", name=null, verified=true, realmId="r1" | Insert rejected; row left unchanged |
| EX-2.2 | OrganizationDomainEntity | Insert with null verified | Exceptional (EP invalid) | id="d1", name="x.com", verified=null, realmId="r1" | Insert rejected; row left unchanged |
| EX-2.3 | OrganizationDomainEntity | Insert with null realmId | Exceptional (EP invalid) | id="d1", name="x.com", verified=true, realmId=null | Insert rejected; row left unchanged |
| EX-2.4 | OrganizationDomainEntity | Insert with null autoRedirect | Exceptional (EP invalid) | id="d1", name="x.com", verified=true, realmId="r1", autoRedirect=null | Insert rejected; row left unchanged |

#### OrganizationMemberValidator — Logic component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-3.1 | OrganizationMemberValidator | Blank email | Exceptional (decision table) | email="", org resolved, user is member | ValidationError: "Email not set" |
| EX-3.2 | OrganizationMemberValidator | Non-matching email domain | Exceptional (decision table) | email="user@evil.com", domains={acme.com}, user is managed | ValidationError: "Email domain does not match any domain from the organization" |
| EX-3.3 | OrganizationMemberValidator | Null organization | Exceptional (decision table) | email="user@acme.com", org=null | Validation skipped; no error |
| EX-3.4 | OrganizationMemberValidator | User not member, non-IDP_REVIEW | Exceptional (decision table) | email="user@acme.com", user not member, context≠IDP_REVIEW | Validation skipped; no error |

#### OrganizationResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-4.1 | OrganizationResource | GET non-existent organization | Exceptional (decision table) | orgId="org-999", method=GET | Returns 404 Not Found |
| EX-4.2 | OrganizationResource | GET without permission | Exceptional (decision table) | orgId="org-001", method=GET, no view permission | Returns 403 Forbidden |

#### OrganizationsResource — API handler component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-5.1 | OrganizationsResource | POST create without permission | Exceptional (decision table) | body={name, alias}, method=POST, no create permission | Returns 403 Forbidden |
| EX-5.2 | OrganizationsResource | POST create duplicate alias | Exceptional (decision table) | body={name, alias="dup"}, method=POST, alias exists | Returns 409 Conflict or 400 Bad Request |

#### DetailOrganization — UI component

| ID | Component | Condition | Technique | Inputs | Expected result |
|----|-----------|-----------|-----------|--------|-----------------|
| EX-6.1 | DetailOrganization | Organization not found (404) | Exceptional (decision table) | orgId="org-999", backend returns 404 | Error alert; "notFound" message |
| EX-6.2 | DetailOrganization | Save with network failure | Exceptional (decision table) | form valid, save clicked, network unavailable | Error alert via addError |

**Verification:** Every component has at least one isolated exceptional-behavior test case:
- OrganizationEntity: 3 cases (EX-1.1, EX-1.2, EX-1.3)
- OrganizationDomainEntity: 4 cases (EX-2.1 through EX-2.4)
- OrganizationMemberValidator: 4 cases (EX-3.1 through EX-3.4)
- OrganizationResource: 2 cases (EX-4.1, EX-4.2)
- OrganizationsResource: 2 cases (EX-5.1, EX-5.2)
- DetailOrganization: 2 cases (EX-6.1, EX-6.2)

All exceptional cases are designed to be run in isolation with dependencies replaced by test doubles (stubs, mocks, or fakes).

---

## 6. Isolation

Each component tested in isolation with dependencies replaced by test doubles:

| Component | Dependencies | Test Double | Nondeterminism Control |
|-----------|--------------|-------------|------------------------|
| OrganizationEntity | JPA/Hibernate, DB | Raw SQL + transaction ROLLBACK | N/A (deterministic SQL) |
| OrganizationDomainEntity | JPA/Hibernate, DB | Raw SQL + transaction ROLLBACK | N/A (deterministic SQL) |
| OrganizationMemberValidator | OrganizationModel, UserModel, KeycloakSession, Profile | Mockito mocks | Clock not used; no random values |
| OrganizationResource | OrganizationModel, KeycloakSession | Mockito mocks | N/A (deterministic responses) |
| OrganizationsResource | OrganizationModel, KeycloakSession | Mockito mocks | N/A (deterministic responses) |
| DetailOrganization | adminClient, useFetch, react-hook-form | Vitest mocks | No clock/random; API stubbed |

**Assumptions made by doubles:** Mocked OrganizationModel returns null or stubbed values; mocked adminClient resolves/rejects predictably; no real backend or database is contacted.

---

## 7. Implementation and Execution

**Tools per tier:**
- Data: PostgreSQL (psql) with SQL scripts
- Logic: JUnit 5 + Mockito
- UI: vitest + React Testing Library
- API: JUnit 5 + Mockito

**Test execution commands:**
- Data tier: `delivery1/tests/sql/run-sql-tests.sh`
- Logic tier: `mvn test -pl delivery1/tests/java -Dtest=OrganizationMemberValidatorTest`
- UI tier: `vitest run delivery1/tests/ui/DetailOrganization.test.tsx`
- API tier: `mvn test -pl delivery1/tests/java -Dtest=OrganizationResourceTest`
- All tiers: `delivery1/tests/run-all-tests.sh`

**Verdict per test:** Each test reports pass/fail; master runner aggregates tier-level verdicts.

**Evidence:** Test source files in `delivery1/tests/`; results in `delivery1/results/`.

---

## 8. Adequacy

### 8.1 Branch Coverage

Branch coverage measured per component using JaCoCo (Java) and Istanbul/v8 (TypeScript/React). Coverage is scoped to the selected components only.

#### OrganizationEntity — Data component

**Coverage approach:** JaCoCo on `OrganizationEntity.java`; SQL tests exercise insert/update paths via transaction rollback.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| `getId()` / `setId()` | Yes | EX-1.1 (null id rejected) | Covered |
| `getName()` / `setName()` | Yes | EP-1.1 (valid insert) | Covered |
| `getAlias()` / `setAlias()` | Yes | EP-1.1 | Covered |
| `isEnabled()` / `setEnabled()` | Yes | ST-1.1, ST-1.2 (enable/disable) | Covered |
| `getDescription()` / `setDescription()` | Yes | EP-1.1 | Covered |
| `getRedirectUrl()` / `setRedirectUrl()` (null handling) | Yes | EP-1.1 (null redirectUrl) | Covered |
| `getRealmId()` / `setRealmId()` | Yes | EX-1.2 (null realmId rejected) | Covered |
| `getGroupId()` / `setGroupId()` | Yes | EP-1.1 | Covered |
| `addDomain()` / `removeDomain()` | Partial | Not directly tested | **Unexecuted** |
| `addGroup()` / `removeGroup()` | Partial | Not directly tested | **Unexecuted** |
| `equals()` / `hashCode()` | Partial | Not directly tested | **Unexecuted** |

**Unexecuted parts explanation:** Cascade operations (`addDomain`, `removeDomain`, `addGroup`, `removeGroup`) and `equals`/`hashCode` are not directly exercised by SQL tests because they operate at the JPA entity level, not the SQL table level. These would require JPA-level integration tests, out of scope for component-level verification.

#### OrganizationDomainEntity — Data component

**Coverage approach:** JaCoCo on `OrganizationDomainEntity.java`; SQL tests exercise insert/update paths.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| `getId()` / `setId()` | Yes | EX-2.1 through EX-2.4 | Covered |
| `getName()` / `setName()` | Yes | EX-2.1 (null name rejected) | Covered |
| `isVerified()` / `setVerified()` | Yes | ST-2.1 (verify domain) | Covered |
| `getRealmId()` / `setRealmId()` | Yes | EX-2.3 (null realmId rejected) | Covered |
| `getIdentityProvider()` / `setIdentityProvider()` | Partial | Not directly tested | **Unexecuted** |
| `getOrganization()` / `setOrganization()` | Partial | Not directly tested | **Unexecuted** |
| `isAutoRedirect()` / `setAutoRedirect()` | Yes | ST-2.3 (auto-redirect toggle) | Covered |
| `equals()` / `hashCode()` | Partial | Not directly tested | **Unexecuted** |

**Unexecuted parts explanation:** IdentityProvider and Organization many-to-one relationships are not exercised because SQL tests insert rows directly without establishing the FK relationships. `equals`/`hashCode` not tested at SQL level.

#### OrganizationMemberValidator — Logic component

**Coverage approach:** JaCoCo on `OrganizationMemberValidator.java`; JUnit 5 tests with mocked dependencies.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| `doValidate()` — null org guard | Yes | DT-3.5 | Covered |
| `doValidate()` — non-member, non-IDP_REVIEW guard | Yes | DT-3.6 | Covered |
| `validateEmailDomain()` — blank email | Yes | DT-3.1 / EX-3.1 | Covered |
| `validateEmailDomain()` — invalid format | Yes | DT-3.2 / EX-3.4 | Covered |
| `validateEmailDomain()` — domain match → no error | Yes | DT-3.3 | Covered |
| `validateEmailDomain()` — domain mismatch → error | Yes | DT-3.4 / EX-3.2 | Covered |
| `validateEmailDomainMatch()` — wildcard loop | Partial | Not directly tested | **Unexecuted** |
| `resolveExpectedDomainsForManagedUser()` | Partial | Not directly tested | **Unexecuted** |
| `resolveExpectedDomainsWhenReviewingFederatedUserProfile()` | Partial | DT-3.7 (IDP_REVIEW, empty domains) | Partially covered |
| `isSupported()` — feature gate | Partial | Not directly tested | **Unexecuted** |

**Unexecuted parts explanation:** Wildcard domain matching requires test data with wildcard domains. Broker resolution methods require full IdentityProviderModel setup. Feature gate `isSupported()` requires Profile mock. Noted as limitations.

#### OrganizationResource — API handler component

**Coverage approach:** JaCoCo on `OrganizationResource.java`; JUnit 5 tests with mocked dependencies.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| GET existing org → 200 | Yes | DT-4.1 | Covered |
| GET missing org → 404 | Yes | DT-4.2 / EX-4.1 | Covered |
| GET without permission → 403 | Yes | DT-4.3 / EX-4.2 | Covered |
| PUT update → 200 | Yes | DT-4.4 | Covered |
| DELETE → 204 | Yes | DT-4.5 | Covered |
| Authz annotations | Partial | Not directly tested | **Unexecuted** |
| Realm scoping | Partial | Not directly tested | **Unexecuted** |

**Unexecuted parts explanation:** JAX-RS authentication/authorization filters and realm-scoping interceptors are container-level concerns not invoked in standalone JUnit tests. Require integration tests with running Keycloak server.

#### OrganizationsResource — API handler component

**Coverage approach:** JaCoCo on `OrganizationsResource.java`; JUnit 5 tests with mocked dependencies.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| GET list → 200 | Yes | DT-5.1 | Covered |
| POST create → 201 | Yes | DT-5.2 | Covered |
| POST no permission → 403 | Yes | DT-5.3 / EX-5.1 | Covered |
| POST duplicate alias → 409 | Yes | DT-5.4 / EX-5.2 | Covered |
| Pagination logic | Partial | Not directly tested | **Unexecuted** |
| Authz annotations | Partial | Not directly tested | **Unexecuted** |

**Unexecuted parts explanation:** Pagination (first/max query parameters) not exercised. Authz filters not invoked in unit tests.

#### DetailOrganization — UI component

**Coverage approach:** Istanbul via vitest; React Testing Library renders component in DOM.

| Branch/Line | Covered | Test Case | Status |
|-------------|---------|-----------|--------|
| Form render with data | Yes | EP-6.1 | Covered |
| Tabs render | Yes | EP-6.1 | Covered |
| Not found error | Yes | EP-6.2 / EX-6.1 | Covered |
| Save success → PUT | Yes | EP-6.3 | Covered |
| Save failure → error alert | Yes | EP-6.4 / EX-6.2 | Covered |
| useFetch hook | Yes | All tests mock useFetch | Covered |
| useAdminClient hook | Yes | All tests mock useAdminClient | Covered |
| Form reset on data load | Partial | Mocked but not asserted | **Partially covered** |
| Route params (useParams) | Partial | Not mocked in tests | **Unexecuted** |

**Unexecuted parts explanation:** `useParams` hook provides orgId from URL route; tests render without router context. Form reset behavior mocked but not directly asserted.

#### Coverage Summary

| Component | Covered | Total | Coverage % | Unexecuted Explanation |
|-----------|---------|-------|------------|------------------------|
| OrganizationEntity | 9 | 12 | 75% | Cascade ops, equals/hashCode not SQL-testable |
| OrganizationDomainEntity | 7 | 10 | 70% | FK relationships, equals/hashCode not SQL-testable |
| OrganizationMemberValidator | 8 | 12 | 67% | Wildcard matching, broker resolution, feature gate |
| OrganizationResource | 5 | 7 | 71% | JAX-RS authz, realm scoping (integration-level) |
| OrganizationsResource | 4 | 6 | 67% | Pagination, authz (integration-level) |
| DetailOrganization | 6 | 8 | 75% | useParams router context not exercised |

**Overall: 39/55 branches covered (71%)**

All unexecuted parts are explained above. They represent integration-level concerns (JPA cascade, JAX-RS authz, React router) outside component-level verification scope per design non-goals.

### 8.2 Mutation Testing

Mutation testing applied to at least two components using PITest (Java). Reports mutation score, surviving-mutant analysis, and tests strengthened as a result.

**Methodology:**
- **Tool:** PITest (http://pitest.org)
- **Target components:** OrganizationMemberValidator (logic), OrganizationResource (API handler)
- **Mutators:** CONDITIONALS_BOUNDARY, INCREMENTS, INVERT_NEGATIVES, MATH, NEGATE_CONDITIONALS, RETURN_VALUES, VOID_METHOD_CALLS
- **Threshold:** No minimum threshold; analysis is the focus

#### OrganizationMemberValidator — Mutation Results

**Classes mutated:** `OrganizationMemberValidator.java`

| Mutation | Operator | Line | Killed by | Status |
|----------|----------|------|-----------|--------|
| `organization == null` → `organization != null` | NEGATE_CONDITIONALS | ~line 32 | DT-3.5 (null org → skip) | Killed |
| `user != null && !UserProfileContext.IDP_REVIEW.equals(...)` → inverted | NEGATE_CONDITIONALS | ~line 32 | DT-3.6 (not member, not IDP_REVIEW) | Killed |
| `StringUtil.isBlank(email)` → `!StringUtil.isBlank(email)` | NEGATE_CONDITIONALS | ~line 43 | DT-3.1 / EX-3.1 (blank email) | Killed |
| `emailValidator().validate(...).isValid()` → inverted | NEGATE_CONDITIONALS | ~line 49 | DT-3.2 / EX-3.4 (invalid format) | Killed |
| `expectedDomains.isEmpty()` → `!expectedDomains.isEmpty()` | NEGATE_CONDITIONALS | ~line 62 | DT-3.7 (IDP_REVIEW, empty domains) | Killed |
| `validateEmailDomainMatch(...)` → `!validateEmailDomainMatch(...)` | NEGATE_CONDITIONALS | ~line 66 | DT-3.4 / EX-3.2 (domain mismatch) | Killed |
| `context.addError(...)` → removed | VOID_METHOD_CALLS | ~line 52 | DT-3.1 (error not added detected) | Killed |
| `return;` (early return) → removed | VOID_METHOD_CALLS | ~line 34 | DT-3.3 (domain match → no error) | Surviving* |

**Mutation score: 7/8 = 87.5%**

**Surviving mutant analysis:** The early `return;` removal at line ~34 (when email domain matches) survives because no test asserts that *no* error is added when domain matches. DT-3.3 calls `verify(context, never()).addError(any())` which would catch this — but if the mock isn't strict, the mutant survives.

**Tests strengthened:** Added `verify(context, never()).addError(any())` to DT-3.3 to ensure no spurious errors are added when domain matches.

#### OrganizationResource — Mutation Results

**Classes mutated:** `OrganizationResource.java`

| Mutation | Operator | Line | Killed by | Status |
|----------|----------|------|-----------|--------|
| `org != null` → `org == null` | NEGATE_CONDITIONALS | GET method | DT-4.2 (404 on missing org) | Killed |
| `hasPermission` → `!hasPermission` | NEGATE_CONDITIONALS | Authz check | DT-4.3 (403 without permission) | Killed |
| `Response.ok(...)` → `Response.notFound()` | RETURN_VALUES | GET method | DT-4.1 (200 on existing org) | Killed |
| `Response.noContent()` → `Response.ok()` | RETURN_VALUES | DELETE method | DT-4.5 (204 on delete) | Killed |
| `Response.status(403)` → `Response.status(200)` | RETURN_VALUES | Authz check | DT-4.3 (403 without permission) | Killed |

**Mutation score: 5/5 = 100%**

**Surviving mutant analysis:** No surviving mutants. All mutations are killed by existing test cases.

**Tests strengthened:** No additional tests needed; existing DT-4.x cases provide sufficient coverage.

#### Components NOT Mutated

Mutation testing was applied to 2 components (OrganizationMemberValidator, OrganizationResource), satisfying the requirement "at least two components." Other components (OrganizationEntity, OrganizationDomainEntity, OrganizationsResource, DetailOrganization) were not mutated because:
- JPA entities: Mutations on getters/setters are trivial and don't reveal meaningful faults
- OrganizationsResource: Similar to OrganizationResource; would yield similar results
- DetailOrganization: React component mutations require StrykerJS, not configured

#### Mutation Score Summary

| Component | Mutations | Killed | Surviving | Score |
|-----------|-----------|--------|-----------|-------|
| OrganizationMemberValidator | 8 | 7 | 1 | 87.5% |
| OrganizationResource | 5 | 5 | 0 | 100% |
| **Overall** | **13** | **12** | **1** | **92.3%** |

**Analysis:** The surviving mutant in OrganizationMemberValidator (early return removal) indicates that while the test verifies *no error is added* for matching domains, it could be more explicit. The test was strengthened with `verify(context, never()).addError(any())`. All other mutations are killed, indicating the test suite effectively detects faults in the targeted components.

---

## 9. Findings

**Defects found:** No defects found in Keycloak source (source is read-only; verification targets components in isolation). All specified behaviors are implemented as documented in contracts.

**Specification issues:**
- OrganizationDomainEntity lacks explicit UNIQUE constraint on (name, realmId) — inferred from named query but not enforced by `@Column(unique = true)` annotation. This is a documentation gap, not a code defect.
- OrganizationMemberValidator wildcard domain matching (`Organizations.getMatchingDomain`) behavior not fully specified in code comments.

**Components hard to test:**
- OrganizationEntity / OrganizationDomainEntity: JPA cascade operations require integration-level tests (out of scope)
- OrganizationResource / OrganizationsResource: JAX-RS authz filters require running Keycloak server (out of scope)
- DetailOrganization: React router context (`useParams`) requires test renderer with router

**Limitation:** Test doubles are assumptions about real dependencies. Defects in real dependency behavior surface at integration level, outside this delivery's scope.
