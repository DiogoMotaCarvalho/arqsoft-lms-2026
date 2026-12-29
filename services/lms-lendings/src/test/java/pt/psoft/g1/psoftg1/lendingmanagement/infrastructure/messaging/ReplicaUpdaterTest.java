package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryCopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryReaderReplicaRepository;

class ReplicaUpdaterTest {

    private static final String COPY_ID = "9782826012092-1";

    private final InMemoryCopyReplicaRepository copyRepository =
            new InMemoryCopyReplicaRepository();

    private final InMemoryReaderReplicaRepository readerRepository =
            new InMemoryReaderReplicaRepository();

    private final ReplicaUpdater updater = new ReplicaUpdater(copyRepository, readerRepository);

    @Test
    void ensureUnknownCopyIsAddedToTheReplica() {
        updater.applyCopy(new CopyPayload(COPY_ID, "9782826012092", "Title", "AVAILABLE", 0L));

        Optional<CopyReplica> copy = copyRepository.findByCopyId(COPY_ID);
        assertThat(copy).isPresent();
        assertThat(copy.get().getStatus()).isEqualTo(CopyStatus.AVAILABLE);
        assertThat(copy.get().getSourceVersion()).isZero();
    }

    @Test
    void ensureKnownCopyTakesTheNewStatus() {
        copyRepository.save(
                new CopyReplica(COPY_ID, "9782826012092", "Title", CopyStatus.AVAILABLE));

        updater.applyCopy(new CopyPayload(COPY_ID, "9782826012092", "Title", "LENT", 1L));

        assertThat(copyRepository.findByCopyId(COPY_ID).get().getStatus())
                .isEqualTo(CopyStatus.LENT);
    }

    @Test
    void ensureUnknownReaderIsAddedToTheReplica() {
        updater.applyReader(
                new ReaderPayload("2026/9", "joana@gmail.com", "929292929", "ACTIVE", 0L));

        Optional<ReaderReplica> reader = readerRepository.findByReaderNumber("2026/9");
        assertThat(reader).isPresent();
        assertThat(reader.get().getUserId()).isEqualTo("joana@gmail.com");
        assertThat(reader.get().canBorrow()).isTrue();
    }

    @Test
    void ensureKnownReaderTakesTheNewStatus() {
        readerRepository.save(
                new ReaderReplica(
                        "2026/9", "joana@gmail.com", "929292929", MembershipStatus.ACTIVE));

        updater.applyReader(
                new ReaderPayload("2026/9", "joana@gmail.com", "929292929", "BLOCKED", 2L));

        assertThat(readerRepository.findByReaderNumber("2026/9").get().getStatus())
                .isEqualTo(MembershipStatus.BLOCKED);
    }
}
