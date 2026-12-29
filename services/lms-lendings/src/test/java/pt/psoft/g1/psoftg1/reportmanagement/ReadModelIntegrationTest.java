package pt.psoft.g1.psoftg1.reportmanagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingService;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.LendingFactRepository;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.ReportQueries;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookLendingCount;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMergedPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMonthValue;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReadModelRebuilder;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        properties = {
            "lms.messaging.enabled=true",
            "lms.messaging.outbox.poll-delay-ms=100",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.datasource.driver-class-name=org.postgresql.Driver",
            "spring.rabbitmq.publisher-confirm-type=simple",
            "spring.rabbitmq.listener.simple.auto-startup=true",
            "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
            "spring.rabbitmq.listener.simple.retry.enabled=true",
            "spring.rabbitmq.listener.simple.retry.max-attempts=3",
            "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
        })
@DirtiesContext
class ReadModelIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private static final String ISBN = "9789897776090";

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Container @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7.0");

    @Autowired private CopyReplicaRepository copyReplicaRepository;

    @Autowired private ReaderReplicaRepository readerReplicaRepository;

    @Autowired private LendingService lendingService;

    @Autowired private LendingFactRepository lendingFactRepository;

    @Autowired private ReportQueries reportQueries;

    @Autowired private ReadModelRebuilder rebuilder;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Test
    void ensureLendingReachesTheReportsThroughEventsOnly() {
        copyReplicaRepository.save(
                new CopyReplica(ISBN + "-1", ISBN, "O Hobbit", CopyStatus.AVAILABLE));
        readerReplicaRepository.save(
                new ReaderReplica(
                        "2026/77", "rita@gmail.com", "949494949", MembershipStatus.ACTIVE));
        send(
                "books.book.created",
                "BookCreated",
                new BookPayload(ISBN, "O Hobbit", "Fantasia", List.of("Tolkien"), "D", 0L));

        Lending lending = lendingService.create(new CreateLendingRequest(ISBN, "2026/77"));

        await().atMost(TIMEOUT)
                .until(
                        () ->
                                lendingFactRepository
                                        .findByLendingNumber(lending.getLendingNumber())
                                        .map(fact -> "Fantasia".equals(fact.getGenre()))
                                        .orElse(false));
        List<BookLendingCount> top = reportQueries.topBooksLent(LocalDate.now().minusYears(1), 5);
        assertThat(top).extracting(BookLendingCount::isbn).contains(ISBN);
        List<GenreMonthValue> perMonth =
                reportQueries.lendingsPerMonthByGenre(
                        LocalDate.now().minusMonths(12), LocalDate.now());
        assertThat(perMonth).extracting(GenreMonthValue::genre).contains("Fantasia");

        send("books.genre.merged", "GenreMerged", new GenreMergedPayload("Fantasia", "Aventura"));

        await().atMost(TIMEOUT)
                .until(
                        () ->
                                lendingFactRepository
                                        .findByLendingNumber(lending.getLendingNumber())
                                        .map(fact -> "Aventura".equals(fact.getGenre()))
                                        .orElse(false));

        assertThat(rebuilder.rebuild()).isPositive();
        LendingFact rebuilt =
                lendingFactRepository.findByLendingNumber(lending.getLendingNumber()).orElseThrow();
        assertThat(rebuilt.getGenre()).isEqualTo("Aventura");
    }

    @Test
    void ensureAverageDurationIsGroupedByGenreAndMonth() {
        LendingFact first = new LendingFact("2025/901", "1", LocalDate.of(2025, 2, 3));
        first.returnedOn(LocalDate.of(2025, 2, 13));
        LendingFact second = new LendingFact("2025/902", "2", LocalDate.of(2025, 2, 10));
        second.returnedOn(LocalDate.of(2025, 2, 15));
        LendingFact open = new LendingFact("2025/903", "3", LocalDate.of(2025, 2, 11));
        first.reclassify("Romance");
        second.reclassify("Romance");
        open.reclassify("Romance");
        lendingFactRepository.save(first);
        lendingFactRepository.save(second);
        lendingFactRepository.save(open);

        List<GenreMonthValue> averages =
                reportQueries.averageDurationPerMonthByGenre(
                        LocalDate.of(2025, 1, 1), LocalDate.of(2025, 3, 31));

        assertThat(averages).hasSize(1);
        assertThat(averages.get(0).genre()).isEqualTo("Romance");
        assertThat(averages.get(0).month()).isEqualTo(2);
        assertThat(averages.get(0).value().doubleValue()).isEqualTo(7.5);
    }

    private void send(String routingKey, String type, Object payload) {
        MessageEnvelope envelope = codec.envelope(type, null, payload, Instant.now());
        rabbitTemplate.send(
                Exchanges.EVENTS,
                routingKey,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
