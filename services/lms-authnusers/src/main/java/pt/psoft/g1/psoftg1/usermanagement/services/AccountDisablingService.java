package pt.psoft.g1.psoftg1.usermanagement.services;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.usermanagement.model.User;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

@Service
@RequiredArgsConstructor
public class AccountDisablingService {

    private final UserRepository userRepository;

    private final Outbox outbox;

    @Transactional
    public void disable(String sagaId, DisableUserCommand command) {
        Optional<User> user = userRepository.findByUsername(command.username());
        if (user.isPresent()) {
            user.get().setEnabled(false);
            userRepository.save(user.get());
            outbox.sendCommand(
                    AccountStatusMessages.REPLIES_KEY,
                    AccountStatusMessages.USER_DISABLED,
                    sagaId,
                    new UserDisabledReply(command.username()));
        } else {
            outbox.sendCommand(
                    AccountStatusMessages.REPLIES_KEY,
                    AccountStatusMessages.COMMAND_REJECTED,
                    sagaId,
                    new AccountCommandRejection(
                            AccountStatusMessages.DISABLE_USER,
                            "User " + command.username() + " not found"));
        }
    }
}
