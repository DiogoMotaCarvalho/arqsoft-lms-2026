package pt.psoft.g1.psoftg1.shared.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
        name = "outbox",
        indexes = @Index(name = "ix_outbox_unpublished", columnList = "published_at, created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxMessage {

    @Id
    @Column(name = "message_id", length = 36)
    private String messageId;

    @Column(nullable = false, length = 64)
    private String exchange;

    @Column(name = "routing_key", nullable = false, length = 128)
    private String routingKey;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(nullable = false, length = 64)
    private String type;

    @Column(nullable = false, columnDefinition = "text")
    private String envelope;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    public OutboxMessage(
            String exchange, String routingKey, MessageEnvelope message, String envelope) {
        this.messageId = message.messageId();
        this.exchange = exchange;
        this.routingKey = routingKey;
        this.correlationId = message.correlationId();
        this.type = message.type();
        this.envelope = envelope;
        this.createdAt = message.occurredAt();
    }

    public void markPublished(Instant when) {
        this.publishedAt = when;
    }
}
