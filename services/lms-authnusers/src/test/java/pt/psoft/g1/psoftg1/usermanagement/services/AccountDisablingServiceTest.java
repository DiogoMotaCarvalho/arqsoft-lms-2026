package pt.psoft.g1.psoftg1.usermanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.usermanagement.model.Reader;
import pt.psoft.g1.psoftg1.usermanagement.model.User;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

@ExtendWith(MockitoExtension.class)
class AccountDisablingServiceTest {

    private static final String SAGA_ID = "saga-1";

    private static final String USERNAME = "manuel@gmail.com";

    @Mock private UserRepository userRepository;

    @Mock private Outbox outbox;

    @InjectMocks private AccountDisablingService service;

    @Test
    void ensureKnownAccountIsDisabled() {
        User user = Reader.newReader(USERNAME, "Manuelino123!", "Manuel Coives");
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.of(user));

        service.disable(SAGA_ID, new DisableUserCommand(USERNAME));

        assertThat(user.isEnabled()).isFalse();
        verify(userRepository).save(user);
        verify(outbox)
                .sendCommand(
                        AccountStatusMessages.REPLIES_KEY,
                        AccountStatusMessages.USER_DISABLED,
                        SAGA_ID,
                        new UserDisabledReply(USERNAME));
    }

    @Test
    void ensureUnknownAccountIsRejected() {
        when(userRepository.findByUsername(USERNAME)).thenReturn(Optional.empty());

        service.disable(SAGA_ID, new DisableUserCommand(USERNAME));

        verify(outbox)
                .sendCommand(
                        AccountStatusMessages.REPLIES_KEY,
                        AccountStatusMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new AccountCommandRejection(
                                AccountStatusMessages.DISABLE_USER,
                                "User manuel@gmail.com not found"));
    }
}
