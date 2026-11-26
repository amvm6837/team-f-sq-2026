-- ============================================================================
-- Data-tier test: OrganizationEntity
-- Component: OrganizationEntity (JPA entity, table ORG)
-- Technique: SQL fixture inside a transaction with ROLLBACK teardown
-- Each test runs in its own transaction and rolls back, keeping the DB clean.
-- ============================================================================

\set ON_ERROR_STOP off
\set ECHO all

-- Helper: run a test block inside a transaction that always rolls back
-- Usage: \ir organization-entity-test.sql (from a psql session)

-- ----------------------------------------------------------------------------
-- Test EX-1.1: Insert with null id should be rejected
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG (ID, NAME, ALIAS, ENABLED, DESCRIPTION, REDIRECT_URL, REALM_ID, GROUP_ID)
VALUES (NULL, 'Test Org', 'test-org', true, 'description', 'https://example.com', 'realm-01', NULL);
-- Expected: ERROR (null violates NOT NULL / PK constraint)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test EX-1.2: Insert with null realmId should be rejected
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG (ID, NAME, ALIAS, ENABLED, DESCRIPTION, REDIRECT_URL, REALM_ID, GROUP_ID)
VALUES ('org-test-001', 'Test Org', 'test-org', true, 'description', 'https://example.com', NULL, NULL);
-- Expected: ERROR (realmId is used in all queries; treated as required)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test EX-1.3: Insert with valid data should succeed
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG (ID, NAME, ALIAS, ENABLED, DESCRIPTION, REDIRECT_URL, REALM_ID, GROUP_ID)
VALUES ('org-test-002', 'Valid Org', 'valid-org', true, 'valid description', NULL, 'realm-01', NULL);
-- Expected: 1 row inserted
SELECT COUNT(*) AS rows_inserted FROM ORG WHERE ID = 'org-test-002';
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test ST-1.1: Disable an organization (enabled=true -> false)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG (ID, NAME, ALIAS, ENABLED, REALM_ID) VALUES ('org-test-003', 'To Disable', 'disable', true, 'realm-01');
UPDATE ORG SET ENABLED = false WHERE ID = 'org-test-003';
-- Expected: ENABLED = false
SELECT ENABLED FROM ORG WHERE ID = 'org-test-003';
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test ST-1.2: Enable an organization (enabled=false -> true)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG (ID, NAME, ALIAS, ENABLED, REALM_ID) VALUES ('org-test-004', 'To Enable', 'enable', false, 'realm-01');
UPDATE ORG SET ENABLED = true WHERE ID = 'org-test-004';
-- Expected: ENABLED = true
SELECT ENABLED FROM ORG WHERE ID = 'org-test-004';
ROLLBACK;
