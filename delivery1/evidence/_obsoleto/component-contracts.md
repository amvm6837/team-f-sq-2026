# Component Contracts — keycloak-component-verification

This document states the contract (preconditions, postconditions, invariants, exceptional behavior) for each selected component, with the source of each element. Items taken only from the code are marked as **(assumption)**.

## 1. OrganizationEntity — Data component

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

## 2. OrganizationDomainEntity — Data component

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

## 3. OrganizationMemberValidator — Logic component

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

## 4. OrganizationResource — API handler component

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

## 5. OrganizationsResource — API handler component

**Location:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java`

| Contract element | Statement | Source |
|---|---|---|
| Precondition | Requesting client must have appropriate admin permissions | Code: JAX-RS resource with authz annotations **(assumption)** |
| Postcondition | GET returns a paginated list of organizations for the realm | Code: JAX-RS GET method **(assumption)** |
| Postcondition | POST creates a new organization and returns its representation | Code: JAX-RS POST method **(assumption)** |
| Invariant | All operations are scoped to the requesting realm | Code: realm-scoped queries **(assumption)** |
| Exceptional behavior | 400 on invalid create payload | Code: JAX-RS validation **(assumption)** |
| Exceptional behavior | 403 when caller lacks permission | Code: authz annotations **(assumption)** |

## 6. DetailOrganization — UI component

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

## Verification

All 6 components have contracts stated with preconditions, postconditions, invariants, and exceptional behavior. Every contract element carries a source. All items taken only from code are marked as **(assumption)**.
