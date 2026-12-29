package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "processed_message")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProcessedMessage {

  @Id
  @Column(name = "message_id", length = 64)
  private String messageId;

  @Column(nullable = false, length = 64)
  private String type;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;

  public ProcessedMessage(String messageId, String type, Instant processedAt) {
    this.messageId = messageId;
    this.type = type;
    this.processedAt = processedAt;
  }
}
