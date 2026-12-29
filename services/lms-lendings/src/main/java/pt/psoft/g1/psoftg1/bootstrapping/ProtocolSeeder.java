package pt.psoft.g1.psoftg1.bootstrapping;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Fine;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.FineRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;

@Component
@RequiredArgsConstructor
@Profile("seed")
@Order(2)
@PropertySource({"classpath:config/library.properties"})
public class ProtocolSeeder implements CommandLineRunner {

    static final int SEED_YEAR = 2025;

    static final int BOOKS = 1000;

    static final int COPIES_PER_BOOK = 2;

    static final int READERS = 500;

    static final int LENDINGS = 2000;

    private static final int LENDING_DURATION = 15;

    private static final LocalDate FIRST_DAY = LocalDate.of(SEED_YEAR, 1, 1);

    private final CopyReplicaRepository copyReplicaRepository;

    private final ReaderReplicaRepository readerReplicaRepository;

    private final LendingRepository lendingRepository;

    private final FineRepository fineRepository;

    @Value("${fineValuePerDayInCents}")
    private int fineValuePerDayInCents;

    @Override
    @Transactional
    public void run(final String... args) {
        if (lendingRepository.findByLendingNumber(SEED_YEAR + "/" + LENDINGS).isEmpty()) {
            for (int book = 1; book <= BOOKS; book++) {
                seedCopies(book);
            }
            for (int reader = 1; reader <= READERS; reader++) {
                seedReader(reader);
            }
            for (int lending = 1; lending <= LENDINGS; lending++) {
                seedLending(lending);
            }
        }
    }

    static String isbn(int index) {
        String body = "978" + (100000000 + index);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += Character.getNumericValue(body.charAt(i)) * (i % 2 == 0 ? 1 : 3);
        }
        return body + (10 - sum % 10) % 10;
    }

    static String copyId(int book, int copy) {
        return isbn(book) + "-" + copy;
    }

    static String readerNumber(int index) {
        return SEED_YEAR + "/" + index;
    }

    private void seedCopies(int book) {
        for (int copy = 1; copy <= COPIES_PER_BOOK; copy++) {
            if (copyReplicaRepository.findByCopyId(copyId(book, copy)).isEmpty()) {
                copyReplicaRepository.save(
                        new CopyReplica(
                                copyId(book, copy),
                                isbn(book),
                                String.format("Seed Book %04d", book),
                                CopyStatus.AVAILABLE));
            }
        }
    }

    private void seedReader(int index) {
        if (readerReplicaRepository.findByReaderNumber(readerNumber(index)).isEmpty()) {
            readerReplicaRepository.save(
                    new ReaderReplica(
                            readerNumber(index),
                            String.format("seed.reader%03d@example.org", index),
                            String.format("91%07d", index),
                            MembershipStatus.ACTIVE));
        }
    }

    private void seedLending(int index) {
        if (lendingRepository.findByLendingNumber(SEED_YEAR + "/" + index).isEmpty()) {
            int book = (index - 1) % BOOKS + 1;
            int copy = (index - 1) / BOOKS % COPIES_PER_BOOK + 1;
            int reader = (index - 1) % READERS + 1;
            LocalDate startDate = FIRST_DAY.plusDays(index * 7L % 330);
            Lending lending =
                    Lending.newBootstrappingLending(
                            copyReplicaRepository.findByCopyId(copyId(book, copy)).orElseThrow(),
                            readerReplicaRepository
                                    .findByReaderNumber(readerNumber(reader))
                                    .orElseThrow(),
                            SEED_YEAR,
                            index,
                            startDate,
                            startDate.plusDays(index % 20),
                            LENDING_DURATION,
                            fineValuePerDayInCents);
            Lending saved = lendingRepository.save(lending);
            if (saved.getDaysDelayed() > 0) {
                fineRepository.save(new Fine(saved));
            }
        }
    }
}
