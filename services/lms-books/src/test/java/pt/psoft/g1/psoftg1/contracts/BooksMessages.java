package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.model.Title;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookAnnouncer;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyServiceImpl;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossCommand;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossServiceImpl;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class BooksMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final String SAGA_ID = "5d2c7a1e-3b4f-4e8a-9c6d-1f2e3a4b5c6d";

    private static final String ISBN = "9782826012092";

    private final BookRepository bookRepository = mock(BookRepository.class);

    private final BookCopyRepository bookCopyRepository = mock(BookCopyRepository.class);

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final Outbox outbox =
            new Outbox(
                    outboxRepository,
                    new MessageCodec(JsonMapper.builder().build()),
                    Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC));

    private final BookCopyServiceImpl bookCopyService =
            new BookCopyServiceImpl(bookRepository, bookCopyRepository, outbox);

    private final CopyLossServiceImpl copyLossService =
            new CopyLossServiceImpl(bookCopyRepository, bookRepository, outbox);

    private final BookAnnouncer bookAnnouncer =
            new BookAnnouncer(outbox, mock(EntityManager.class));

    @PactVerifyProvider("a CopyCreated event")
    public MessageAndMetadata copyCreated() {
        givenTheBook();
        when(bookCopyRepository.countByIsbn(ISBN)).thenReturn(0);
        when(bookCopyRepository.saveAndFlush(any(BookCopy.class)))
                .thenAnswer(call -> call.getArgument(0));

        bookCopyService.create(ISBN);

        return PublishedMessage.of(outboxRepository, "CopyCreated");
    }

    @PactVerifyProvider("a CopyStatusChanged event")
    public MessageAndMetadata copyStatusChanged() {
        givenTheBook();
        BookCopy copy = new BookCopy(ISBN, 1);
        when(bookCopyRepository.findByCopyId(copy.getCopyId())).thenReturn(Optional.of(copy));
        when(bookCopyRepository.saveAndFlush(copy))
                .thenAnswer(
                        call -> {
                            ReflectionTestUtils.setField(copy, "version", 1L);
                            return copy;
                        });

        bookCopyService.lend(copy.getCopyId(), "2026/1");

        return PublishedMessage.of(outboxRepository, "CopyStatusChanged");
    }

    @PactVerifyProvider("a BookCreated event")
    public MessageAndMetadata bookCreated() {
        bookAnnouncer.created(BookFixture.book());

        return PublishedMessage.of(outboxRepository, "BookCreated");
    }

    @PactVerifyProvider("a BookUpdated event")
    public MessageAndMetadata bookUpdated() {
        bookAnnouncer.updated(List.of(BookFixture.book()));

        return PublishedMessage.of(outboxRepository, "BookUpdated");
    }

    @PactVerifyProvider("a CopyMarkedLost reply")
    public MessageAndMetadata copyMarkedLost() {
        BookCopy copy = givenALentCopy();

        copyLossService.markLost(SAGA_ID, new CopyLossCommand(copy.getCopyId()));

        return PublishedMessage.of(outboxRepository, "CopyMarkedLost");
    }

    @PactVerifyProvider("a LostCopyRestored reply")
    public MessageAndMetadata lostCopyRestored() {
        BookCopy copy = givenALentCopy();
        copy.markLost();

        copyLossService.restoreLost(SAGA_ID, new CopyLossCommand(copy.getCopyId()));

        return PublishedMessage.of(outboxRepository, "LostCopyRestored");
    }

    private BookCopy givenALentCopy() {
        givenTheBook();
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");
        when(bookCopyRepository.findByCopyId(copy.getCopyId())).thenReturn(Optional.of(copy));
        when(bookCopyRepository.saveAndFlush(copy)).thenReturn(copy);
        return copy;
    }

    private void givenTheBook() {
        Book book = mock(Book.class);
        when(book.getTitle()).thenReturn(new Title("O Inspetor Max"));
        when(bookRepository.findByIsbn(ISBN)).thenReturn(Optional.of(book));
    }
}
