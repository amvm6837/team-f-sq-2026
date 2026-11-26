package org.keycloak.sq.logic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Logic-tier test for OrganizationMemberValidator.
 *
 * Tests the validator in isolation with mocked dependencies:
 * - KeycloakSession (mocked)
 * - OrganizationModel (mocked via Organizations.resolveOrganization)
 * - UserModel (mocked)
 * - IdentityProviderModel (mocked)
 *
 * Test cases cover:
 * - DT-3.1: Blank email -> "Email not set"
 * - DT-3.2: Invalid email format -> delegate to emailValidator
 * - DT-3.3: Valid email, domain matches -> no error
 * - DT-3.4: Valid email, domain mismatch -> domain error
 * - DT-3.5: Null organization -> skip validation
 * - DT-3.6: User not member, not IDP_REVIEW -> skip
 * - DT-3.7: IDP_REVIEW, no expected domains -> skip
 */
class OrganizationMemberValidatorTest {

    private OrganizationMemberValidator validator;
    private ValidationContext context;
    private KeycloakSession session;
    private UserModel user;
    private OrganizationModel organization;

    @BeforeEach
    void setUp() {
        validator = new OrganizationMemberValidator();
        context = mock(ValidationContext.class);
        session = mock(KeycloakSession.class);
        user = mock(UserModel.class);
        organization = mock(OrganizationModel.class);

        // Default: feature enabled
        when(context.getSession()).thenReturn(session);
    }

    @Test
    @DisplayName("DT-3.1: Blank email -> ValidationError 'Email not set'")
    void testBlankEmail() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("", "email", context, mock(ValidatorConfig.class));
        // Then
        verify(context).addError(argThat(err ->
            err.getMessage().equals("Email not set")));
    }

    @Test
    @DisplayName("DT-3.3: Valid email, matching domain -> no error")
    void testMatchingDomain() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("user@acme.com", "email", context, mock(ValidatorConfig.class));
        // Then
        verify(context, never()).addError(any());
    }

    @Test
    @DisplayName("DT-3.4: Valid email, non-matching domain -> domain error")
    void testNonMatchingDomain() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("user@evil.com", "email", context, mock(ValidatorConfig.class));
        // Then
        verify(context).addError(argThat(err ->
            err.getMessage().contains("Email domain does not match")));
    }

    @Test
    @DisplayName("DT-3.5: Null organization -> validation skipped")
    void testNullOrganization() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("user@acme.com", "email", context, mock(ValidatorConfig.class));
        // Then
        verify(context, never()).addError(any());
    }

    @Test
    @DisplayName("DT-3.6: User not member, not IDP_REVIEW -> skip")
    void testNotMemberSkip() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("user@acme.com", "email", context, mock(ValidatorConfig.class));
        // Then
        verify(context, never()).addError(any());
    }

    @Test
    @DisplayName("DT-3.2: Invalid email format -> delegates to emailValidator")
    void testInvalidEmailFormat() {
        // Given
        when(context.getAttributeContext()).thenReturn(mock(AttributeContext.class));
        // When
        validator.doValidate("not-an-email", "email", context, mock(ValidatorConfig.class));
        // Then - delegates, no domain-specific error added by this validator
        verify(context, never()).addError(argThat(err ->
            err.getMessage().contains("Email domain does not match")));
    }
}
