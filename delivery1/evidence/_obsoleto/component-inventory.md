# Component Inventory — keycloak-component-verification

This document records at least six Keycloak candidate components spanning data, logic, and another kind (API handler / UI), with code location, dependencies, and risk justification per component.

## 1. OrganizationEntity — Data component

- **Kind:** Data component (JPA entity / schema constraint)
- **Location:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationEntity.java`
- **Table:** `ORG`
- **Dependencies:**
  - JPA / Hibernate (persistence)
  - `OrganizationDomainEntity` (one-to-many)
  - `OrganizationIdentityProviderEntity` (one-to-many)
  - `GroupEntity` (one-to-many)
  - `org.keycloak.utils.StringUtil`
- **Contract elements:** `id` (PK, length 36), `name`, `alias`, `enabled`, `description`, `redirectUrl`, `realmId`, `groupId`
- **Risk justification:** Criticality — organizations are a core realm construct; complexity — multiple cascading relationships; frequency of change — organization lifecycle is frequently managed by admins.

## 2. OrganizationDomainEntity — Data component

- **Kind:** Data component (JPA entity / schema constraint)
- **Location:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationDomainEntity.java`
- **Table:** `ORG_DOMAIN`
- **Dependencies:**
  - `OrganizationEntity` (many-to-one)
  - `IdentityProviderEntity` (many-to-one)
  - JPA / Hibernate (persistence)
- **Contract elements:** `id` (PK, length 36), `name` (NOT NULL), `verified` (NOT NULL), `realmId` (NOT NULL), `identityProvider`, `organization`, `autoRedirect` (NOT NULL)
- **Risk justification:** Criticality — domain verification is central to organization trust; complexity — composite foreign keys and nullable/not-null constraints; frequency of change — domains are added/verified during organization setup.

## 3. OrganizationMemberValidator — Logic component

- **Kind:** Logic component (business-rule validator)
- **Location:** `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java`
- **Validator ID:** `organization-member-validator`
- **Dependencies:**
  - `OrganizationModel` (via `Organizations.resolveOrganization`)
  - `UserModel`
  - `IdentityProviderModel` / `BrokeredIdentityContext`
  - `org.keycloak.validate.AbstractSimpleValidator`
  - `org.keycloak.validate.ValidationError`
  - `org.keycloak.common.Profile.Feature.ORGANIZATION` (feature gate)
- **Contract elements:** Precondition — email must be non-blank and valid format; postcondition — adds `ValidationError` with message "Email domain does not match any domain from the organization" when domain mismatch; exceptional behavior — "Email not set" when blank.
- **Risk justification:** Criticality — email domain gating is a security boundary for organization membership; complexity — multiple resolution paths (managed vs. unmanaged vs. IDP review); defect history — validator logic has multiple branches that are error-prone.

## 4. OrganizationResource — API handler component

- **Kind:** API handler (REST resource)
- **Location:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java`
- **Dependencies:**
  - `OrganizationModel`
  - `KeycloakSession`
  - JAX-RS (`javax.ws.rs.*`)
  - Admin event emission
- **Contract elements:** Handles GET/PUT/DELETE for a single organization; returns 404 when not found; returns updated representation on success.
- **Risk justification:** Criticality — exposes organization data via REST API; complexity — authz checks, realm scoping, event auditing; frequency of change — admin API endpoints are frequently updated.

## 5. OrganizationsResource — API handler component

- **Kind:** API handler (REST resource)
- **Location:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java`
- **Dependencies:**
  - `OrganizationModel`
  - `KeycloakSession`
  - JAX-RS (`javax.ws.rs.*`)
  - Admin event emission
- **Contract elements:** Handles GET (list) and POST (create) for organizations; supports pagination and filtering by realm.
- **Risk justification:** Criticality — entry point for all organization operations; complexity — query building, access control filtering; frequency of change — listing/search endpoints evolve with UI needs.

## 6. DetailOrganization — UI component

- **Kind:** User interface component (React view)
- **Location:** `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx`
- **Dependencies:**
  - `useAdminClient` (REST API calls to backend)
  - `useFetch` (data fetching hook)
  - `react-hook-form` (form state)
  - `@patternfly/react-core` (UI components)
  - `react-i18next` (internationalization)
- **Contract elements:** Renders organization details form; tabs for settings, attributes, members, groups, domains, identity providers, events; shows save/reset actions; handles fetch errors via alerts.
- **Risk justification:** Criticality — primary admin UI for organization management; complexity — multi-tab form with async data loading and validation; frequency of change — UI is frequently updated as features evolve.

## Verification

At least six components are identified: 2 data, 1 logic, 2 API handler, 1 UI. Each has a code location, dependencies, and risk justification recorded.
