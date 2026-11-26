-- ============================================================================
-- Data-tier test: OrganizationDomainEntity
-- Component: OrganizationDomainEntity (JPA entity, table ORG_DOMAIN)
-- Technique: SQL fixture inside a transaction with ROLLBACK teardown
-- ============================================================================

\set ON_ERROR_STOP off
\set ECHO all

-- ----------------------------------------------------------------------------
-- Test EX-2.1: Insert with null name should be rejected (NOT NULL constraint)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, IDP_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-001', NULL, true, 'realm-01', NULL, NULL, false);
-- Expected: ERROR (NAME is NOT NULL)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test EX-2.2: Insert with null verified should be rejected (NOT NULL constraint)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, IDP_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-002', 'example.com', NULL, 'realm-01', NULL, NULL, false);
-- Expected: ERROR (VERIFIED is NOT NULL)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test EX-2.3: Insert with null realmId should be rejected (NOT NULL constraint)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, IDP_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-003', 'example.com', true, NULL, NULL, NULL, false);
-- Expected: ERROR (REALM_ID is NOT NULL)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test EX-2.4: Insert with null autoRedirect should be rejected (NOT NULL)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, IDP_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-004', 'example.com', true, 'realm-01', NULL, NULL, NULL);
-- Expected: ERROR (AUTO_REDIRECT is NOT NULL)
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test ST-2.1: Verify domain (verified=false -> true)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-005', 'example.com', false, 'realm-01', NULL, false);
UPDATE ORG_DOMAIN SET VERIFIED = true WHERE ID = 'dom-test-005';
-- Expected: VERIFIED = true
SELECT VERIFIED FROM ORG_DOMAIN WHERE ID = 'dom-test-005';
ROLLBACK;

-- ----------------------------------------------------------------------------
-- Test ST-2.3: Enable auto-redirect (autoRedirect=false -> true)
-- ----------------------------------------------------------------------------
BEGIN;
INSERT INTO ORG_DOMAIN (ID, NAME, VERIFIED, REALM_ID, ORG_ID, AUTO_REDIRECT)
VALUES ('dom-test-006', 'example.com', true, 'realm-01', NULL, false);
UPDATE ORG_DOMAIN SET AUTO_REDIRECT = true WHERE ID = 'dom-test-006';
-- Expected: AUTO_REDIRECT = true
SELECT AUTO_REDIRECT FROM ORG_DOMAIN WHERE ID = 'dom-test-006';
ROLLBACK;
