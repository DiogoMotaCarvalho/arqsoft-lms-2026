package pt.psoft.g1.psoftg1.bootstrapping;

import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;

@Component
@RequiredArgsConstructor
@Profile("bootstrap")
@Order(1)
public class ReplicaBootstrapper implements CommandLineRunner {

    private static final Map<String, String> BOOTSTRAP_BOOKS =
            Map.of(
                    "9789720706386", "O País das Pessoas de Pernas Para o Ar ",
                    "9789723716160", "Como se Desenha Uma Casa",
                    "9789895612864", "C e Algoritmos",
                    "9782722203402", "Introdução ao Desenvolvimento Moderno para a Web",
                    "9789722328296", "O Principezinho",
                    "9789895702756", "A Criada Está a Ver",
                    "9789897776090", "O Hobbit",
                    "9789896379636", "Histórias de Vigaristas e Canalhas",
                    "9789896378905", "Histórias de Aventureiros e Patifes",
                    "9789896375225", "Windhaven");

    private final CopyReplicaRepository copyReplicaRepository;

    private final ReaderReplicaRepository readerReplicaRepository;

    @Override
    @Transactional
    public void run(final String... args) {
        BOOTSTRAP_BOOKS.forEach(this::replicateFirstCopy);
        String manuel = LocalDate.now().getYear() + "/1";
        if (readerReplicaRepository.findByReaderNumber(manuel).isEmpty()) {
            readerReplicaRepository.save(
                    new ReaderReplica(
                            manuel, "manuel@gmail.com", "919191919", MembershipStatus.ACTIVE));
        }
    }

    private void replicateFirstCopy(String isbn, String title) {
        String copyId = isbn + "-1";
        if (copyReplicaRepository.findByCopyId(copyId).isEmpty()) {
            copyReplicaRepository.save(new CopyReplica(copyId, isbn, title, CopyStatus.AVAILABLE));
        }
    }
}
