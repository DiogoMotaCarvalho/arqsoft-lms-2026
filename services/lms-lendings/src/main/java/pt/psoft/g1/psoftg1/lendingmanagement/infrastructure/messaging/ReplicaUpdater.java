package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;

@Service
@RequiredArgsConstructor
public class ReplicaUpdater {

    private final CopyReplicaRepository copyReplicaRepository;

    private final ReaderReplicaRepository readerReplicaRepository;

    @Transactional
    public void applyCopy(CopyPayload copy) {
        CopyStatus status = CopyStatus.valueOf(copy.status());
        CopyReplica replica =
                copyReplicaRepository
                        .findByCopyId(copy.copyId())
                        .map(
                                known -> {
                                    known.refresh(copy.title(), status, copy.version());
                                    return known;
                                })
                        .orElseGet(
                                () ->
                                        new CopyReplica(
                                                copy.copyId(),
                                                copy.isbn(),
                                                copy.title(),
                                                status,
                                                copy.version()));
        copyReplicaRepository.save(replica);
    }

    @Transactional
    public void applyReader(ReaderPayload reader) {
        MembershipStatus status = MembershipStatus.valueOf(reader.status());
        ReaderReplica replica =
                readerReplicaRepository
                        .findByReaderNumber(reader.readerNumber())
                        .map(
                                known -> {
                                    known.refresh(
                                            reader.userId(),
                                            reader.phoneNumber(),
                                            status,
                                            reader.version());
                                    return known;
                                })
                        .orElseGet(
                                () ->
                                        new ReaderReplica(
                                                reader.readerNumber(),
                                                reader.userId(),
                                                reader.phoneNumber(),
                                                status,
                                                reader.version()));
        readerReplicaRepository.save(replica);
    }
}
