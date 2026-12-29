package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedMessageRepository extends JpaRepository<ProcessedMessage, String> {}
