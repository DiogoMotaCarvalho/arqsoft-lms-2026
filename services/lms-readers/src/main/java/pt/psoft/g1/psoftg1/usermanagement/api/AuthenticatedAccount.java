package pt.psoft.g1.psoftg1.usermanagement.api;

import org.springframework.security.core.Authentication;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

public record AuthenticatedAccount(String username, boolean librarian) {

    private static final String SUBJECT_SEPARATOR = ",";

    public static AuthenticatedAccount from(Authentication authentication) {
        return new AuthenticatedAccount(
                usernameOf(authentication.getName()), hasLibrarianRole(authentication));
    }

    private static String usernameOf(String subject) {
        int separator = subject.indexOf(SUBJECT_SEPARATOR);
        return separator < 0 ? subject : subject.substring(separator + 1);
    }

    private static boolean hasLibrarianRole(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + Role.LIBRARIAN).equals(authority.getAuthority()));
    }
}
