package pt.psoft.g1.psoftg1.bootstrapping;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.services.ForbiddenNameService;

@Component
@RequiredArgsConstructor
@Profile("bootstrap")
@Order(1)
public class ReaderBootstrapper implements CommandLineRunner {

    private static final String MANUEL = "manuel@gmail.com";

    private final ReaderRepository readerRepository;

    private final ForbiddenNameService forbiddenNameService;

    @Override
    @Transactional
    public void run(final String... args) {
        forbiddenNameService.loadDataFromFile("forbiddenNames.txt");
        if (readerRepository.findByUserId(MANUEL).isEmpty()) {
            readerRepository.save(
                    new ReaderDetails(
                            new ReaderNumber(readerRepository.nextReaderSequence()),
                            MANUEL,
                            "Manuel Sarapinto das Coives",
                            "2000-01-01",
                            "919191919",
                            true,
                            true,
                            true,
                            null,
                            List.of("Fantasia", "Infantil")));
        }
    }
}
