package com.commercex.user.dto.request;

import com.commercex.user.entity.UserStatus;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bean Validation rules of the request DTOs, tested on both sides of every limit
 * (the last valid value and the first invalid one), so changing a limit breaks a test.
 */
class UserRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    // Names of the fields that failed validation
    private static Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    private static Set<String> messagesFor(Object request, String field) {
        return validator.validate(request).stream()
                .filter(violation -> violation.getPropertyPath().toString().equals(field))
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    private static CreateUserRequest withFirstName(String value) {
        return new CreateUserRequest(value, "Mammadova", "aysel.m", "aysel@example.com", "Str0ngPass!", null);
    }

    private static CreateUserRequest withLastName(String value) {
        return new CreateUserRequest("Aysel", value, "aysel.m", "aysel@example.com", "Str0ngPass!", null);
    }

    private static CreateUserRequest withUsername(String value) {
        return new CreateUserRequest("Aysel", "Mammadova", value, "aysel@example.com", "Str0ngPass!", null);
    }

    private static CreateUserRequest withEmail(String value) {
        return new CreateUserRequest("Aysel", "Mammadova", "aysel.m", value, "Str0ngPass!", null);
    }

    private static CreateUserRequest withPassword(String value) {
        return new CreateUserRequest("Aysel", "Mammadova", "aysel.m", "aysel@example.com", value, null);
    }

    private static CreateUserRequest withPhone(String value) {
        return new CreateUserRequest("Aysel", "Mammadova", "aysel.m", "aysel@example.com", "Str0ngPass!", value);
    }

    // An email of exactly the given length (local part 64, the most @Email allows)
    private static String emailOfLength(int length) {
        return "a".repeat(64) + "@" + "b".repeat(length - 64 - 1 - 4) + ".com";
    }

    // --- create: valid ----------------------------------------------------------------

    @Test
    void validCreateRequest_hasNoViolations() {
        assertThat(invalidFields(new CreateUserRequest(
                        "Aysel", "Mammadova", "aysel.m", "aysel@example.com", "Str0ngPass!", "+994501234567")))
                .isEmpty();
    }

    @Test
    void missingRequiredFields_areAllReported() {
        assertThat(invalidFields(new CreateUserRequest(null, null, null, null, null, null)))
                .containsExactlyInAnyOrder("firstName", "lastName", "username", "email", "password");
    }

    // --- names ------------------------------------------------------------------------

    @Test
    void names_allow50CharactersAfterTrimming() {
        String fifty = "A".repeat(50);

        assertThat(invalidFields(withFirstName("  " + fifty + "  "))).isEmpty();
        assertThat(invalidFields(withLastName(fifty))).isEmpty();
    }

    @Test
    void names_reject51Characters() {
        assertThat(invalidFields(withFirstName("A".repeat(51)))).containsExactly("firstName");
        assertThat(invalidFields(withLastName("A".repeat(51)))).containsExactly("lastName");
    }

    @Test
    void names_rejectWhitespaceOnly() {
        assertThat(invalidFields(withFirstName("   "))).containsExactly("firstName");
    }

    // --- username ---------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"abc", "john.doe", "john_doe-99", "JohnDoe", "  johndoe  "})
    void username_acceptsAllowedCharactersAndLengths(String username) {
        assertThat(invalidFields(withUsername(username))).isEmpty();
    }

    @Test
    void username_accepts50Characters() {
        assertThat(invalidFields(withUsername("a".repeat(50)))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "john doe", "john@doe", "jöhn", "john+doe"})
    void username_rejectsTooShortOrDisallowedCharacters(String username) {
        assertThat(invalidFields(withUsername(username))).containsExactly("username");
    }

    @Test
    void username_rejects51Characters() {
        assertThat(invalidFields(withUsername("a".repeat(51)))).containsExactly("username");
    }

    @Test
    void username_patternErrorHasReadableMessage() {
        assertThat(messagesFor(withUsername("john doe"), "username"))
                .containsExactly("may contain only letters, digits, '.', '_' and '-'");
    }

    // --- email ------------------------------------------------------------------------

    @Test
    void email_accepts100Characters() {
        assertThat(emailOfLength(100)).hasSize(100);
        assertThat(invalidFields(withEmail(emailOfLength(100)))).isEmpty();
    }

    @Test
    void email_rejects101Characters() {
        assertThat(invalidFields(withEmail(emailOfLength(101)))).containsExactly("email");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", "a@b@c.com", "   "})
    void email_rejectsMalformedAddresses(String email) {
        assertThat(invalidFields(withEmail(email))).containsExactly("email");
    }

    // --- password ---------------------------------------------------------------------

    @Test
    void password_rejects7CharactersWithReadableMessage() {
        assertThat(messagesFor(withPassword("Abcdef1"), "password"))
                .containsExactly("must be at least 8 characters long");
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 72})
    void password_acceptsLengthsWithinLimits(int length) {
        assertThat(invalidFields(withPassword("p".repeat(length)))).isEmpty();
    }

    @Test
    void password_rejects73Bytes() {
        assertThat(messagesFor(withPassword("p".repeat(73)), "password"))
                .containsExactly("must be at most 72 bytes long (UTF-8)");
    }

    @Test
    void password_limitCountsBytesNotCharacters() {
        // "ü" is 2 bytes in UTF-8: 36 of them are exactly 72 bytes, 37 are 74
        assertThat(invalidFields(withPassword("ü".repeat(36)))).isEmpty();
        assertThat(invalidFields(withPassword("ü".repeat(37)))).containsExactly("password");
    }

    @Test
    void password_rejectsBlank() {
        assertThat(invalidFields(withPassword("        "))).containsExactly("password");
    }

    // --- phone number -----------------------------------------------------------------

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "1234567", "+1234567", "123456789012345", "+123456789012345"})
    void phoneNumber_acceptsMissingOr7To15Digits(String phone) {
        assertThat(invalidFields(withPhone(phone))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456", "1234567890123456", "++1234567", "12-345678", "123 4567", "phone123"})
    void phoneNumber_rejectsOtherFormats(String phone) {
        assertThat(messagesFor(withPhone(phone), "phoneNumber"))
                .containsExactly("must be 7-15 digits, optionally starting with '+'");
    }

    // --- update -----------------------------------------------------------------------

    @Test
    void validUpdateRequest_hasNoViolations() {
        assertThat(invalidFields(new UpdateUserRequest(
                        "Leyla", "Aliyeva", "leyla.a", "leyla@example.com", null, UserStatus.ACTIVE)))
                .isEmpty();
    }

    @Test
    void updateRequest_requiresEveryFieldExceptPhoneNumber() {
        assertThat(invalidFields(new UpdateUserRequest(null, null, null, null, null, null)))
                .containsExactlyInAnyOrder("firstName", "lastName", "username", "email", "status");
    }

    @Test
    void updateRequest_appliesTheSameFieldRulesAsCreate() {
        var request =
                new UpdateUserRequest("A".repeat(51), "Aliyeva", "ab", "not-an-email", "123456", UserStatus.ACTIVE);

        assertThat(invalidFields(request)).containsExactlyInAnyOrder("firstName", "username", "email", "phoneNumber");
    }
}
