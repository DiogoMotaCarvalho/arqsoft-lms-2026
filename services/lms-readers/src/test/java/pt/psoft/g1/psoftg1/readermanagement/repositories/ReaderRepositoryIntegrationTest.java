package pt.psoft.g1.psoftg1.readermanagement.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.services.SearchReadersQuery;
import pt.psoft.g1.psoftg1.shared.services.Page;

@DataJpaTest
class ReaderRepositoryIntegrationTest {

    @Autowired private ReaderRepository readerRepository;

    @Test
    void ensureReaderIsFoundByUserIdWithItsGenreInterests() {
        readerRepository.save(reader(1, "manuel@gmail.com", "Manuel Coives"));

        ReaderDetails found = readerRepository.findByUserId("manuel@gmail.com").orElseThrow();

        assertThat(found.getReaderNumber()).isEqualTo("2025/1");
        assertThat(found.getInterestGenreIds()).containsExactly("Fantasia", "Infantil");
    }

    @Test
    void ensureReadersAreFoundByPartOfTheName() {
        readerRepository.save(reader(2, "joao@gmail.com", "Joao Ratao"));
        readerRepository.save(reader(3, "pedro@gmail.com", "Pedro Cenas"));

        assertThat(readerRepository.findByFullNameLike("ratao"))
                .extracting(ReaderDetails::getUserId)
                .containsExactly("joao@gmail.com");
    }

    @Test
    void ensureSearchMatchesEmail() {
        readerRepository.save(reader(4, "ana@gmail.com", "Ana Silva"));

        List<ReaderDetails> found =
                readerRepository.searchReaderDetails(
                        new Page(1, 10), new SearchReadersQuery("", "", "ana@gmail.com"));

        assertThat(found).extracting(ReaderDetails::getUserId).containsExactly("ana@gmail.com");
    }

    @Test
    void ensureReaderSequenceIsIncreasing() {
        int first = readerRepository.nextReaderSequence();

        assertThat(readerRepository.nextReaderSequence()).isEqualTo(first + 1);
    }

    @Test
    void ensureReadersAreFoundByGenreInterest() {
        readerRepository.save(reader(4, "ana@gmail.com", "Ana Sousa"));
        readerRepository.save(
                new ReaderDetails(
                        new ReaderNumber(2025, 5),
                        "rui@gmail.com",
                        "Rui Silva",
                        "2000-01-01",
                        "919191919",
                        true,
                        false,
                        false,
                        null,
                        List.of("Romance")));

        assertThat(readerRepository.findByInterestGenreId("Infantil"))
                .extracting(ReaderDetails::getUserId)
                .containsExactly("ana@gmail.com");
    }

    private static ReaderDetails reader(int seq, String userId, String name) {
        return new ReaderDetails(
                new ReaderNumber(2025, seq),
                userId,
                name,
                "2000-01-01",
                "919191919",
                true,
                false,
                false,
                null,
                List.of("Fantasia", "Infantil"));
    }
}
