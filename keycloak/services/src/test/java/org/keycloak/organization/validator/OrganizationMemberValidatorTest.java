package org.keycloak.organization.validator;

import java.util.List;
import java.util.stream.Stream;

import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.common.Profile;
import org.keycloak.common.Profile.Feature;
import org.keycloak.models.IdentityProviderModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.OrganizationDomainModel;
import org.keycloak.models.OrganizationModel;
import org.keycloak.models.UserModel;
import org.keycloak.organization.utils.Organizations;
import org.keycloak.userprofile.AttributeContext;
import org.keycloak.userprofile.UserProfileAttributeValidationContext;
import org.keycloak.userprofile.UserProfileContext;
import org.keycloak.validate.BuiltinValidators;
import org.keycloak.validate.ValidationContext;
import org.keycloak.validate.ValidationError;
import org.keycloak.validate.ValidatorConfig;
import org.keycloak.validate.validators.EmailValidator;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * REQ-03 · Componente de lógica: {@link OrganizationMemberValidator} (Equipo F, SQ 2026-II).
 *
 * <p>Estímulo: el punto de entrada público {@code validate(valor, "email", contexto, config)}, igual que lo invoca
 * {@code AttributeValidatorMetadata} del user profile. Oráculo: el conjunto REAL de errores del contexto (número
 * exacto, id del validador, inputHint y mensaje). No basta con "se llamó a addError".
 *
 * <p>Dobles (todos se crean en {@link #setUp()} y los estáticos se cierran en {@link #tearDown()}):
 * <ul>
 *   <li>{@code UserProfileAttributeValidationContext}: objeto REAL. Su única lógica es acumular errores en un
 *       LinkedHashSet, así que no hace falta suponer nada sobre addError.</li>
 *   <li>{@code AttributeContext}, {@code KeycloakSession}, {@code UserModel}, {@code OrganizationModel},
 *       {@code BrokeredIdentityContext}: mocks/stubs.</li>
 *   <li>{@code Organizations.resolveOrganization / resolveHomeBroker / getMatchingDomain}: mockStatic.
 *       Suposición: getMatchingDomain devuelve el dominio de la org que corresponde al dominio del email
 *       (o null si ninguno corresponde).</li>
 *   <li>{@code BuiltinValidators.emailValidator()}: mockStatic que entrega un EmailValidator falso. Suposición:
 *       con un email inválido el validador de formato agrega su propio error (id "email") al contexto.</li>
 *   <li>{@code Profile.isFeatureEnabled}: mockStatic (solo en EP-3.2/EP-3.3).</li>
 * </ul>
 *
 * <p>Arranque base de los casos: miembro, contexto UPDATE_PROFILE, no gestionado. Org con dominios
 * {@code acme.com → idp-a} y {@code globex.com → idp-b}. Cada caso cambia exactamente la condición que prueba.
 * Los casos de "omisión" parten del arranque de DT-3.7 (que SÍ produce error) y cambian una sola condición:
 * así el test falla si el validador deja de omitir.
 */
class OrganizationMemberValidatorTest {

    private static final String EMAIL = UserModel.EMAIL;
    private static final String MSG_BLANK = "Email not set";
    private static final String MSG_DOMAIN = "Email domain does not match any domain from the organization";

    private final OrganizationMemberValidator validator = new OrganizationMemberValidator();

    private KeycloakSession session;
    private AttributeContext attributeContext;
    private UserModel user;
    private OrganizationModel org;
    private EmailValidator emailValidator;
    private MockedStatic<Organizations> organizations;
    private MockedStatic<BuiltinValidators> builtinValidators;

    private final OrganizationDomainModel acme = new OrganizationDomainModel("acme.com", true, "idp-a");
    private final OrganizationDomainModel globex = new OrganizationDomainModel("globex.com", true, "idp-b");

    @BeforeEach
    void setUp() {
        session = mock(KeycloakSession.class);
        user = mock(UserModel.class);
        org = mock(OrganizationModel.class);

        attributeContext = mock(AttributeContext.class);
        when(attributeContext.getSession()).thenReturn(session);
        when(attributeContext.getUser()).thenReturn(user);
        when(attributeContext.getContext()).thenReturn(UserProfileContext.UPDATE_PROFILE);

        when(org.isMember(user)).thenReturn(true);
        when(org.isManaged(user)).thenReturn(false);
        orgDomains(acme, globex);
        orgIdentityProviders("idp-a", "idp-b");

        organizations = mockStatic(Organizations.class);
        organizations.when(() -> Organizations.resolveOrganization(session, user)).thenReturn(org);
        organizations.when(() -> Organizations.resolveHomeBroker(any(), any())).thenReturn(List.of());
        organizations.when(() -> Organizations.getMatchingDomain("acme.com", org)).thenReturn(acme);
        organizations.when(() -> Organizations.getMatchingDomain("globex.com", org)).thenReturn(globex);

        emailValidator = mock(EmailValidator.class);
        emailFormatIs(true);
        builtinValidators = mockStatic(BuiltinValidators.class);
        builtinValidators.when(BuiltinValidators::emailValidator).thenReturn(emailValidator);
    }

    @AfterEach
    void tearDown() {
        organizations.close();
        builtinValidators.close();
    }

    // ------------------------------------------------------------------ omisiones (sin validación)

    @Test
    @DisplayName("DT-3.1 org no resuelta: 0 errores y el validador de email no se invoca")
    void orgNotResolved() {
        arrangeManagedMismatch();
        organizations.when(() -> Organizations.resolveOrganization(session, user)).thenReturn(null);

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
        verifyNoInteractions(emailValidator);
    }

    @Test
    @DisplayName("DT-3.2 usuario no miembro y contexto distinto de IDP_REVIEW: 0 errores")
    void notMemberOutsideIdpReview() {
        arrangeManagedMismatch();
        when(org.isMember(user)).thenReturn(false);

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
        verifyNoInteractions(emailValidator);
    }

    @Test
    @DisplayName("DT-3.3 inputHint distinto de 'email': 0 errores aunque el valor sea un email de otro dominio")
    void inputHintIsNotEmail() {
        arrangeManagedMismatch();

        ValidationContext ctx = validate("ana@globex.com", "firstName");

        assertErrors(ctx);
        verifyNoInteractions(emailValidator);
    }

    // ------------------------------------------------------------------ email en blanco (EP / BVA)

    @Test
    @DisplayName("EP-3.1 email null: exactamente 1 error 'Email not set'")
    void nullEmail() {
        ValidationContext ctx = validate(null);

        assertErrors(ctx, MSG_BLANK);
        verifyNoInteractions(emailValidator);
    }

    @Test
    @DisplayName("BV-3.1 email vacío \"\" (longitud 0): exactamente 1 error 'Email not set'")
    void emptyEmail() {
        ValidationContext ctx = validate("");

        assertErrors(ctx, MSG_BLANK);
    }

    @Test
    @DisplayName("BV-3.2 email de solo espacios \"   \": exactamente 1 error 'Email not set'")
    void whitespaceEmail() {
        ValidationContext ctx = validate("   ");

        assertErrors(ctx, MSG_BLANK);
    }

    @Test
    @DisplayName("BV-3.3 lista de valores vacía (List.of()): 0 errores, doValidate no se ejecuta [caracterización]")
    void emptyValueList() {
        ValidationContext ctx = validate(List.of());

        assertErrors(ctx);
        verifyNoInteractions(emailValidator);
    }

    @Test
    @DisplayName("EX-3.1 formato inválido: 0 errores del validador de organización; solo el del validador de email")
    void invalidFormatDelegatesToEmailValidator() {
        arrangeManagedMismatch();
        emailFormatIs(false);

        ValidationContext ctx = validate("ana.globex.com");

        assertEquals(1, ctx.getErrors().size(), "errores totales");
        ValidationError only = ctx.getErrors().iterator().next();
        assertEquals("email", only.getValidatorId());
        assertEquals(0, ctx.getErrors().stream().filter(e -> OrganizationMemberValidator.ID.equals(e.getValidatorId())).count());
        verify(emailValidator, times(1)).validate(any(), anyString(), any(ValidationContext.class));
    }

    // ------------------------------------------------------------------ miembro fuera de IDP_REVIEW

    @Test
    @DisplayName("DT-3.4 miembro no gestionado (unmanaged): 0 errores y no se buscan sus IdP home")
    void unmanagedMemberIsNotValidated() {
        // arranque base: isManaged=false. Dominio que NO es de la org.
        ValidationContext ctx = validate("ana@other.com");

        assertErrors(ctx);
        organizations.verify(() -> Organizations.resolveHomeBroker(any(), any()), never());
    }

    @Test
    @DisplayName("DT-3.5 miembro gestionado sin IdP home: 0 errores")
    void managedWithoutHomeBroker() {
        arrangeManagedMismatch();
        organizations.when(() -> Organizations.resolveHomeBroker(session, user)).thenReturn(List.of());

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.6 gestionado, dominio del email vinculado a su IdP home: 0 errores")
    void managedDomainMatches() {
        arrangeManagedMismatch();

        ValidationContext ctx = validate("ana@acme.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.7 gestionado, dominio de la org pero de OTRO IdP: exactamente 1 error de dominio")
    void managedDomainOfAnotherBroker() {
        arrangeManagedMismatch();

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx, MSG_DOMAIN);
    }

    @Test
    @DisplayName("DT-3.12 gestionado, dominio ajeno a la org: exactamente 1 error de dominio")
    void managedForeignDomain() {
        arrangeManagedMismatch();

        ValidationContext ctx = validate("ana@other.com");

        assertErrors(ctx, MSG_DOMAIN);
    }

    @Test
    @DisplayName("DT-3.13 gestionado, IdP home sin dominios vinculados: 0 errores (sin dominios no hay restricción)")
    void managedHomeBrokerWithoutDomains() {
        arrangeManagedMismatch();
        organizations.when(() -> Organizations.resolveHomeBroker(session, user)).thenReturn(List.of(idp("idp-c")));

        ValidationContext ctx = validate("ana@other.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.16 gestionado, email en un dominio de la org SIN IdP: 1 error de dominio [caracterización; ver hallazgo]")
    void managedDomainWithoutRouting() {
        arrangeManagedMismatch();
        OrganizationDomainModel plain = new OrganizationDomainModel("plain.com", true, null);
        orgDomains(acme, globex, plain);
        organizations.when(() -> Organizations.getMatchingDomain("plain.com", org)).thenReturn(plain);

        ValidationContext ctx = validate("ana@plain.com");

        assertErrors(ctx, MSG_DOMAIN);
    }

    // ------------------------------------------------------------------ IDP_REVIEW (flujo de broker)

    @Test
    @DisplayName("DT-3.8 IDP_REVIEW sin contexto de broker en la sesión: 0 errores")
    void idpReviewWithoutBrokerContext() {
        arrangeIdpReviewMismatch();
        when(session.getAttribute(BrokeredIdentityContext.class.getName())).thenReturn(null);

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.9 IDP_REVIEW con un IdP no vinculado a la org: 0 errores")
    void idpReviewBrokerNotLinked() {
        arrangeIdpReviewMismatch();
        orgIdentityProviders("idp-b");

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.10 IDP_REVIEW, IdP vinculado y dominio coincide: 0 errores")
    void idpReviewDomainMatches() {
        arrangeIdpReviewMismatch();

        ValidationContext ctx = validate("ana@acme.com");

        assertErrors(ctx);
    }

    @Test
    @DisplayName("DT-3.11 IDP_REVIEW, IdP vinculado y dominio no coincide (usuario aún no miembro): 1 error de dominio")
    void idpReviewDomainDoesNotMatch() {
        arrangeIdpReviewMismatch();

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx, MSG_DOMAIN);
    }

    @Test
    @DisplayName("DT-3.14 IDP_REVIEW, IdP vinculado pero sin dominios para ese IdP: 0 errores")
    void idpReviewLinkedBrokerWithoutDomains() {
        arrangeIdpReviewMismatch();
        orgDomains(globex);

        ValidationContext ctx = validate("ana@globex.com");

        assertErrors(ctx);
    }

    // ------------------------------------------------------------------ usuario nulo (p. ej. registro)

    @Test
    @DisplayName("DT-3.15 usuario null (registro), org resuelta, dominio ajeno: 0 errores (no se valida dominio)")
    void nullUserForeignDomain() {
        arrangeNullUser();

        ValidationContext ctx = validate("ana@other.com");

        assertErrors(ctx);
        verify(emailValidator, times(1)).validate(any(), anyString(), any(ValidationContext.class));
    }

    @Test
    @DisplayName("EP-3.4 usuario null (registro), org resuelta, email en blanco: 1 error 'Email not set'")
    void nullUserBlankEmail() {
        arrangeNullUser();

        ValidationContext ctx = validate("");

        assertErrors(ctx, MSG_BLANK);
    }

    // ------------------------------------------------------------------ isSupported (feature flag)

    @Test
    @DisplayName("EP-3.2 feature ORGANIZATION deshabilitada: isSupported es false")
    void notSupportedWhenFeatureDisabled() {
        try (MockedStatic<Profile> profile = mockStatic(Profile.class)) {
            profile.when(() -> Profile.isFeatureEnabled(Feature.ORGANIZATION)).thenReturn(false);
            assertFalse(validator.isSupported(null));
        }
    }

    @Test
    @DisplayName("EP-3.3 feature ORGANIZATION habilitada: isSupported es true")
    void supportedWhenFeatureEnabled() {
        try (MockedStatic<Profile> profile = mockStatic(Profile.class)) {
            profile.when(() -> Profile.isFeatureEnabled(Feature.ORGANIZATION)).thenReturn(true);
            assertTrue(validator.isSupported(null));
        }
    }

    @Test
    @DisplayName("EP-3.5 getId identifica al validador como 'organization-member-validator' (el mismo id que llevan sus errores)")
    void idOfTheValidator() {
        assertEquals("organization-member-validator", validator.getId());
        assertEquals(OrganizationMemberValidator.ID, validator.getId());
    }

    // ================================================================== arranques

    /** Gestionado con IdP home idp-a: un email @globex.com (dominio de idp-b) produce el error de dominio. */
    private void arrangeManagedMismatch() {
        when(org.isManaged(user)).thenReturn(true);
        organizations.when(() -> Organizations.resolveHomeBroker(session, user)).thenReturn(List.of(idp("idp-a")));
    }

    /** IDP_REVIEW por idp-a, usuario aún NO miembro: un email @globex.com produce el error de dominio. */
    private void arrangeIdpReviewMismatch() {
        when(attributeContext.getContext()).thenReturn(UserProfileContext.IDP_REVIEW);
        when(org.isMember(user)).thenReturn(false);
        BrokeredIdentityContext brokerContext = mock(BrokeredIdentityContext.class);
        when(brokerContext.getIdpConfig()).thenReturn(idp("idp-a"));
        when(session.getAttribute(BrokeredIdentityContext.class.getName())).thenReturn(brokerContext);
    }

    /** Registro: no hay usuario todavía; la org se resuelve por la sesión. */
    private void arrangeNullUser() {
        when(attributeContext.getUser()).thenReturn(null);
        when(attributeContext.getContext()).thenReturn(UserProfileContext.REGISTRATION);
        organizations.when(() -> Organizations.resolveOrganization(session, null)).thenReturn(org);
    }

    private void orgDomains(OrganizationDomainModel... domains) {
        when(org.getDomains()).thenAnswer(i -> Stream.of(domains));
    }

    private void orgIdentityProviders(String... aliases) {
        when(org.getIdentityProviders()).thenAnswer(i -> Stream.of(aliases).map(OrganizationMemberValidatorTest::idp));
    }

    private void emailFormatIs(boolean valid) {
        when(emailValidator.validate(any(), anyString(), any(ValidationContext.class))).thenAnswer(inv -> {
            ValidationContext ctx = inv.getArgument(2);
            if (!valid) {
                ctx.addError(new ValidationError(EmailValidator.ID, inv.getArgument(1), EmailValidator.MESSAGE_INVALID_EMAIL));
            }
            return ctx;
        });
    }

    private static IdentityProviderModel idp(String alias) {
        IdentityProviderModel model = new IdentityProviderModel();
        model.setAlias(alias);
        return model;
    }

    // ================================================================== estímulo y oráculo

    private ValidationContext validate(Object value) {
        return validate(value, EMAIL);
    }

    private ValidationContext validate(Object value, String inputHint) {
        UserProfileAttributeValidationContext ctx = new UserProfileAttributeValidationContext(attributeContext);
        validator.validate(value, inputHint, ctx, ValidatorConfig.EMPTY);
        return ctx;
    }

    /**
     * Oráculo: el contexto tiene EXACTAMENTE los errores indicados (en orden), todos del validador de organización
     * y sobre el atributo email. Sin mensajes = ningún error.
     */
    private static void assertErrors(ValidationContext ctx, String... expectedMessages) {
        List<String> actual = ctx.getErrors().stream()
                .map(e -> e.getValidatorId() + "|" + e.getInputHint() + "|" + e.getMessage())
                .toList();
        List<String> expected = Stream.of(expectedMessages)
                .map(m -> OrganizationMemberValidator.ID + "|" + EMAIL + "|" + m)
                .toList();
        assertEquals(expected, actual, "errores del contexto de validación");
    }
}
