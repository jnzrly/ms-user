package com.commercex.user.dto.request;

import com.commercex.user.entity.UserStatus;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The record constructors normalize input before validation and uniqueness checks see it.
 */
class UserRequestNormalizationTest {

    @Test
    void createRequest_trimsNamesAndLowerCasesIdentifiers() {
        var request = new CreateUserRequest("  Aysel ", " Mammadova  ", "  Aysel.M ", " Aysel@Example.COM ",
                "Str0ngPass!", " +994501234567 ");

        assertThat(request.firstName()).isEqualTo("Aysel");
        assertThat(request.lastName()).isEqualTo("Mammadova");
        assertThat(request.username()).isEqualTo("aysel.m");
        assertThat(request.email()).isEqualTo("aysel@example.com");
        assertThat(request.phoneNumber()).isEqualTo("+994501234567");
    }

    @Test
    void createRequest_neverChangesThePassword() {
        // Spaces and case are part of a password; normalizing it would lock users out
        var request = new CreateUserRequest("Aysel", "Mammadova", "aysel.m", "aysel@example.com",
                "  Str0ng Pass!  ", null);

        assertThat(request.password()).isEqualTo("  Str0ng Pass!  ");
    }

    @Test
    void createRequest_turnsBlankPhoneNumberIntoNull() {
        var request = new CreateUserRequest("Aysel", "Mammadova", "aysel.m", "aysel@example.com",
                "Str0ngPass!", "   ");

        assertThat(request.phoneNumber()).isNull();
    }

    @Test
    void createRequest_keepsMissingFieldsNull() {
        // Missing JSON fields arrive as null: they must reach validation ("must not be blank"),
        // not fail with a NullPointerException while normalizing
        var request = new CreateUserRequest(null, null, null, null, null, null);

        assertThat(request).isEqualTo(new CreateUserRequest(null, null, null, null, null, null));
        assertThat(request.firstName()).isNull();
        assertThat(request.lastName()).isNull();
        assertThat(request.username()).isNull();
        assertThat(request.email()).isNull();
        assertThat(request.phoneNumber()).isNull();
    }

    @Test
    void updateRequest_normalizesLikeCreateRequestAndKeepsStatus() {
        var request = new UpdateUserRequest("  Leyla ", " Aliyeva ", " Leyla.A ", " Leyla@Example.com ",
                "", UserStatus.BLOCKED);

        assertThat(request.firstName()).isEqualTo("Leyla");
        assertThat(request.lastName()).isEqualTo("Aliyeva");
        assertThat(request.username()).isEqualTo("leyla.a");
        assertThat(request.email()).isEqualTo("leyla@example.com");
        assertThat(request.phoneNumber()).isNull();
        assertThat(request.status()).isEqualTo(UserStatus.BLOCKED);
    }

    @Test
    void updateRequest_keepsMissingFieldsNull() {
        var request = new UpdateUserRequest(null, null, null, null, null, null);

        assertThat(request.firstName()).isNull();
        assertThat(request.lastName()).isNull();
        assertThat(request.username()).isNull();
        assertThat(request.email()).isNull();
        assertThat(request.phoneNumber()).isNull();
    }

    @Test
    void lowerCasingDoesNotDependOnTheServerLanguage() {
        // With a Turkish default locale, "I".toLowerCase() is the dotless "ı": "TIM" would
        // become "tım" and no longer match "tim". Normalization must use Locale.ROOT.
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            var request = new CreateUserRequest("Tim", "Smith", "TIM", "TIM@EXAMPLE.COM", "Str0ngPass!", null);

            assertThat(request.username()).isEqualTo("tim");
            assertThat(request.email()).isEqualTo("tim@example.com");
        } finally {
            Locale.setDefault(original);
        }
    }
}
