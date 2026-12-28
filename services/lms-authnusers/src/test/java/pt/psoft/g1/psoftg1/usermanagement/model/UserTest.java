package pt.psoft.g1.psoftg1.usermanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class UserTest {

    private static final String USERNAME = "maria@mail.com";
    private static final String RAW_PASSWORD = "Secret123";

    @Test
    void ensureUsernameIsSet() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertEquals(USERNAME, user.getUsername());
    }

    @Test
    void ensurePasswordIsNotStoredInPlainText() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertNotEquals(RAW_PASSWORD, user.getPassword());
    }

    @Test
    void ensureStoredPasswordMatchesRawPassword() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(new BCryptPasswordEncoder().matches(RAW_PASSWORD, user.getPassword()));
    }

    @Test
    void ensureInvalidPasswordIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new User(USERNAME, "weak"));
    }

    @Test
    void ensureChangedPasswordReplacesOldPassword() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.setPassword("Another456");

        assertTrue(new BCryptPasswordEncoder().matches("Another456", user.getPassword()));
    }

    @Test
    void ensureNewUserIsEnabled() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(user.isEnabled());
    }

    @Test
    void ensureNewUserIsAccountNonExpired() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(user.isAccountNonExpired());
    }

    @Test
    void ensureNewUserIsAccountNonLocked() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(user.isAccountNonLocked());
    }

    @Test
    void ensureNewUserIsCredentialsNonExpired() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(user.isCredentialsNonExpired());
    }

    @Test
    void ensureDisabledUserIsNotEnabled() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.setEnabled(false);

        assertFalse(user.isEnabled());
    }

    @Test
    void ensureDisabledUserIsAccountExpired() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.setEnabled(false);

        assertFalse(user.isAccountNonExpired());
    }

    @Test
    void ensureDisabledUserIsAccountLocked() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.setEnabled(false);

        assertFalse(user.isAccountNonLocked());
    }

    @Test
    void ensureDisabledUserIsCredentialsExpired() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.setEnabled(false);

        assertFalse(user.isCredentialsNonExpired());
    }

    @Test
    void ensureNewUserHasNoAuthorities() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        assertTrue(user.getAuthorities().isEmpty());
    }

    @Test
    void ensureFactoryWithoutRoleSetsName() {
        final var user = User.newUser(USERNAME, RAW_PASSWORD, "Maria Silva");

        assertEquals("Maria Silva", user.getName().toString());
    }

    @Test
    void ensureFactoryWithRoleAddsAuthority() {
        final var user = User.newUser(USERNAME, RAW_PASSWORD, "Maria Silva", Role.LIBRARIAN);

        assertTrue(user.getAuthorities().contains(new Role(Role.LIBRARIAN)));
    }

    @Test
    void ensureFactoryWithRoleSetsName() {
        final var user = User.newUser(USERNAME, RAW_PASSWORD, "Maria Silva", Role.LIBRARIAN);

        assertEquals("Maria Silva", user.getName().toString());
    }

    @Test
    void ensureAddedAuthorityIsKept() {
        final var user = new User(USERNAME, RAW_PASSWORD);

        user.addAuthority(new Role(Role.READER));

        assertEquals(1, user.getAuthorities().size());
    }

    @Test
    void ensureInvalidNameIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> User.newUser(USERNAME, RAW_PASSWORD, "Maria!"));
    }
}
