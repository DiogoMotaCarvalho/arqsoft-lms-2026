package pt.psoft.g1.psoftg1.usermanagement.model;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PasswordTest {

    @Test
    void ensureValidPasswordIsAccepted() {
        assertDoesNotThrow(() -> new Password("Secret123"));
    }

    @Test
    void ensureSpecialCharacterReplacesDigit() {
        assertDoesNotThrow(() -> new Password("Secret!pw"));
    }

    @Test
    void ensurePasswordWithExactlyEightCharactersIsAccepted() {
        assertDoesNotThrow(() -> new Password("Secret12"));
    }

    @Test
    void ensurePasswordMustNotBeNull() {
        assertThrows(IllegalArgumentException.class, () -> new Password(null));
    }

    @Test
    void ensurePasswordMustNotBeEmpty() {
        assertThrows(IllegalArgumentException.class, () -> new Password(""));
    }

    @Test
    void ensurePasswordMustHaveAtLeastEightCharacters() {
        assertThrows(IllegalArgumentException.class, () -> new Password("Secr1"));
    }

    @Test
    void ensurePasswordMustHaveUpperCaseLetter() {
        assertThrows(IllegalArgumentException.class, () -> new Password("secret123"));
    }

    @Test
    void ensurePasswordMustHaveLowerCaseLetter() {
        assertThrows(IllegalArgumentException.class, () -> new Password("SECRET123"));
    }

    @Test
    void ensurePasswordMustHaveDigitOrSpecialCharacter() {
        assertThrows(IllegalArgumentException.class, () -> new Password("SecretPassword"));
    }

    @Test
    void ensureUpdateRejectsInvalidPassword() {
        final var password = new Password("Secret123");

        assertThrows(IllegalArgumentException.class, () -> password.updatePassword("weak"));
    }

    @Test
    void ensureUpdateAcceptsValidPassword() {
        final var password = new Password("Secret123");

        assertDoesNotThrow(() -> password.updatePassword("Another456"));
    }
}
