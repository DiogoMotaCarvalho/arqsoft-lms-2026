package pt.psoft.g1.psoftg1.usermanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import pt.psoft.g1.psoftg1.shared.repositories.ForbiddenNameRepository;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;
import pt.psoft.g1.psoftg1.usermanagement.model.User;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class UserServiceCreateTest {

    private static final String USERNAME = "manuel@gmail.com";

    private static final String PASSWORD = "Manuelino123!";

    @Mock private UserRepository userRepo;

    @Mock private EditUserMapper userEditMapper;

    @Mock private ForbiddenNameRepository forbiddenNameRepository;

    @InjectMocks private UserService service;

    @Test
    void ensureCreatedUserCanAuthenticateWithRawPassword() {
        when(userRepo.findByUsername(USERNAME)).thenReturn(Optional.empty());
        when(userRepo.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CreateUserRequest request = new CreateUserRequest(USERNAME, "Manuel Coives", PASSWORD);
        request.setRole(Role.READER);

        User created = service.create(request);

        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, created.getPassword())).isTrue();
    }
}
