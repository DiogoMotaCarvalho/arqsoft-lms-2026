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

@Component
@RequiredArgsConstructor
@Profile("seed")
@Order(2)
public class ProtocolSeeder implements CommandLineRunner {

    static final int SEED_YEAR = 2025;

    static final int READERS = 500;

    static final List<String> GENRES =
            List.of("Fantasia", "Informação", "Romance", "Infantil", "Thriller");

    private final ReaderRepository readerRepository;

    @Override
    @Transactional
    public void run(final String... args) {
        if (readerRepository.findByReaderNumber(readerNumber(READERS)).isEmpty()) {
            for (int index = 1; index <= READERS; index++) {
                seedReader(index);
            }
        }
    }

    static String readerNumber(int index) {
        return SEED_YEAR + "/" + index;
    }

    static String readerName(int index) {
        return String.format("seed.reader%03d@example.org", index);
    }

    private void seedReader(int index) {
        if (readerRepository.findByReaderNumber(readerNumber(index)).isEmpty()) {
            readerRepository.save(
                    new ReaderDetails(
                            new ReaderNumber(SEED_YEAR, index),
                            readerName(index),
                            "Seed Reader " + index,
                            String.format("1990-%02d-%02d", index % 12 + 1, index % 28 + 1),
                            String.format("91%07d", index),
                            true,
                            index % 2 == 0,
                            index % 3 == 0,
                            null,
                            List.of(GENRES.get(index % GENRES.size()))));
        }
    }
}
