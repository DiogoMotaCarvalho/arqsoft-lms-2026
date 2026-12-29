package pt.psoft.g1.psoftg1.shared.messaging;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxMessage, String> {

    @Query(
            value =
                    "SELECT * FROM outbox WHERE published_at IS NULL ORDER BY created_at"
                            + " LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<OutboxMessage> lockUnpublished(@Param("batchSize") int batchSize);

    long countByPublishedAtIsNull();
}
