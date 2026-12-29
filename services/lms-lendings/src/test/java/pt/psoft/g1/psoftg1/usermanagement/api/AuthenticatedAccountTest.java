package pt.psoft.g1.psoftg1.usermanagement.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class AuthenticatedAccountTest {

    @Test
    void ensureUsernameIsTakenFromTheIdAndUsernameSubject() {
        AuthenticatedAccount account =
                AuthenticatedAccount.from(
                        new TestingAuthenticationToken("7,manuel@gmail.com", null, "ROLE_READER"));

        assertEquals("manuel@gmail.com", account.username());
        assertFalse(account.librarian());
    }

    @Test
    void ensureSubjectWithoutIdIsTheUsername() {
        AuthenticatedAccount account =
                AuthenticatedAccount.from(
                        new TestingAuthenticationToken(
                                "maria@gmail.com",
                                null,
                                List.of(new SimpleGrantedAuthority("ROLE_LIBRARIAN"))));

        assertEquals("maria@gmail.com", account.username());
        assertTrue(account.librarian());
    }
}
