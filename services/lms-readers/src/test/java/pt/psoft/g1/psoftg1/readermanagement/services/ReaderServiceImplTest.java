package pt.psoft.g1.psoftg1.readermanagement.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.readermanagement.model.MembershipStatus;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.model.ForbiddenName;
import pt.psoft.g1.psoftg1.shared.repositories.ForbiddenNameRepository;
import pt.psoft.g1.psoftg1.shared.repositories.PhotoRepository;

@ExtendWith(MockitoExtension.class)
class ReaderServiceImplTest {

    private static final String CURRENT_YEAR = String.valueOf(LocalDate.now().getYear());

    @Mock private ReaderRepository readerRepository;

    @Mock private ForbiddenNameRepository forbiddenNameRepository;

    @Mock private PhotoRepository photoRepository;

    @Mock(answer = Answers.RETURNS_MOCKS)
    private Outbox outbox;

    @InjectMocks private ReaderServiceImpl service;

    @Captor private ArgumentCaptor<ReaderPayload> readerPayload;

    @Captor private ArgumentCaptor<AccountPayload> accountPayload;

    @Test
    void ensureRegisteredReaderIsAnnouncedAndItsAccountIsRequested() {
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(7);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));
        when(outbox.publishEvent(eq("readers.reader.registered"), eq("ReaderRegistered"), any()))
                .thenReturn(
                        new MessageEnvelope(
                                "event-1", "event-1", "ReaderRegistered", 1, null, null));

        service.create(registration("manuel@gmail.com", "Manuel Coives"), null);

        verify(outbox)
                .publishEvent(
                        eq("readers.reader.registered"),
                        eq("ReaderRegistered"),
                        readerPayload.capture());
        assertEquals(CURRENT_YEAR + "/7", readerPayload.getValue().readerNumber());
        assertEquals("manuel@gmail.com", readerPayload.getValue().userId());
        assertEquals("919191919", readerPayload.getValue().phoneNumber());
        assertEquals("ACTIVE", readerPayload.getValue().status());
        verify(outbox)
                .sendCommand(
                        eq("users.account.create"),
                        eq("CreateReaderAccount"),
                        eq("event-1"),
                        accountPayload.capture());
        assertEquals(
                new AccountPayload("manuel@gmail.com", "Manuelino123!", "Manuel Coives"),
                accountPayload.getValue());
    }

    @Test
    void ensureRejectedRegistrationSendsNoMessage() {
        when(readerRepository.findByUserId("manuel@gmail.com"))
                .thenReturn(Optional.of(org.mockito.Mockito.mock(ReaderDetails.class)));

        assertThrows(
                ConflictException.class,
                () -> service.create(registration("manuel@gmail.com", "Manuel Coives"), null));
        verifyNoInteractions(outbox);
    }

    @Test
    void ensureUpdatedReaderIsAnnounced() {
        ReaderDetails reader = existingReader(null);
        when(readerRepository.findByUserId("maria@gmail.com")).thenReturn(Optional.of(reader));
        when(readerRepository.saveAndFlush(reader)).thenReturn(reader);
        UpdateReaderRequest request = new UpdateReaderRequest();
        request.setPhoneNumber("929292929");

        service.update("maria@gmail.com", request, 0L, null);

        verify(outbox)
                .publishEvent(
                        eq("readers.reader.updated"), eq("ReaderUpdated"), readerPayload.capture());
        assertEquals("929292929", readerPayload.getValue().phoneNumber());
    }

    @Test
    void ensureReaderIsRegisteredWithAccountReferenceAndActiveMembership() {
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(7);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));

        ReaderDetails reader =
                service.create(registration("manuel@gmail.com", "Manuel Coives"), null);

        assertEquals("manuel@gmail.com", reader.getUserId());
        assertEquals(CURRENT_YEAR + "/7", reader.getReaderNumber());
        assertEquals("Manuel Coives", reader.getFullName());
        assertEquals(MembershipStatus.ACTIVE, reader.getMembershipStatus());
    }

    @Test
    void ensureUsernameMustBeUnique() {
        when(readerRepository.findByUserId("manuel@gmail.com"))
                .thenReturn(Optional.of(existingReader(null)));

        assertThrows(
                ConflictException.class,
                () -> service.create(registration("manuel@gmail.com", "Manuel Coives"), null));
        verify(readerRepository, never()).save(any(ReaderDetails.class));
    }

    @Test
    void ensureNameCannotContainForbiddenWords() {
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(forbiddenNameRepository.findByForbiddenNameIsContained(anyString()))
                .thenReturn(List.of());
        when(forbiddenNameRepository.findByForbiddenNameIsContained("Idiota"))
                .thenReturn(List.of(new ForbiddenName("Idiota")));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.create(registration("manuel@gmail.com", "Manuel Idiota"), null));
    }

    @Test
    void ensureInterestsAreKeptAsGenreIds() {
        CreateReaderRequest request = registration("manuel@gmail.com", "Manuel Coives");
        request.setInterestList(List.of("Fantasia", "Infantil"));
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(1);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));

        ReaderDetails reader = service.create(request, null);

        assertEquals(List.of("Fantasia", "Infantil"), reader.getInterestGenreIds());
    }

    @Test
    void ensurePhotoIsStoredOnlyWhenFileAndUriAreProvided() {
        CreateReaderRequest request = registration("manuel@gmail.com", "Manuel Coives");
        request.setPhoto(new MockMultipartFile("photo", "photo.png", "image/png", new byte[] {1}));
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(1);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));

        assertEquals("photo.png", service.create(request, "photo.png").getPhoto().getPhotoFile());
    }

    @Test
    void ensureUriWithoutFileIsIgnored() {
        when(readerRepository.findByUserId("manuel@gmail.com")).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(1);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));

        assertNull(
                service.create(registration("manuel@gmail.com", "Manuel Coives"), "photo.png")
                        .getPhoto());
    }

    @Test
    void ensureUpdateAppliesChangesToDetails() {
        ReaderDetails reader = existingReader(null);
        UpdateReaderRequest request = new UpdateReaderRequest();
        request.setPhoneNumber("939393939");
        request.setInterestList(List.of("Romance"));
        when(readerRepository.findByUserId("maria@gmail.com")).thenReturn(Optional.of(reader));
        when(readerRepository.saveAndFlush(reader)).thenReturn(reader);

        ReaderDetails updated = service.update("maria@gmail.com", request, 0L, null);

        assertEquals("939393939", updated.getPhoneNumber());
        assertEquals(List.of("Romance"), updated.getInterestGenreIds());
    }

    @Test
    void ensureCannotUpdateUnknownReader() {
        when(readerRepository.findByUserId("ghost@gmail.com")).thenReturn(Optional.empty());

        assertThrows(
                NotFoundException.class,
                () -> service.update("ghost@gmail.com", new UpdateReaderRequest(), 0L, null));
    }

    @Test
    void ensureCannotUpdateWithStaleVersion() {
        ReaderDetails reader = existingReader(null);
        when(readerRepository.findByUserId("maria@gmail.com")).thenReturn(Optional.of(reader));

        assertThrows(
                ConflictException.class,
                () -> service.update("maria@gmail.com", new UpdateReaderRequest(), 5L, null));
    }

    @Test
    void ensureRemovingPhotoAlsoDeletesTheFile() {
        ReaderDetails reader = existingReader("photo.png");
        when(readerRepository.findByReaderNumber(reader.getReaderNumber()))
                .thenReturn(Optional.of(reader));
        when(readerRepository.save(reader)).thenReturn(reader);

        service.removeReaderPhoto(reader.getReaderNumber(), 0L);

        assertNull(reader.getPhoto());
        verify(photoRepository).deleteByPhotoFile("photo.png");
    }

    @Test
    void ensurePhotoIsKeptWhenRemovingWithStaleVersion() {
        ReaderDetails reader = existingReader("photo.png");
        when(readerRepository.findByReaderNumber(reader.getReaderNumber()))
                .thenReturn(Optional.of(reader));

        assertThrows(
                ConflictException.class,
                () -> service.removeReaderPhoto(reader.getReaderNumber(), 3L));
        verify(photoRepository, never()).deleteByPhotoFile(anyString());
    }

    @Test
    void ensureEmptySearchIsNotFound() {
        when(readerRepository.searchReaderDetails(any(), any())).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service.searchReaders(null, null));
    }

    private static CreateReaderRequest registration(String username, String fullName) {
        CreateReaderRequest request = new CreateReaderRequest();
        request.setUsername(username);
        request.setPassword("Manuelino123!");
        request.setFullName(fullName);
        request.setBirthDate("2000-01-01");
        request.setPhoneNumber("919191919");
        request.setGdpr(true);
        return request;
    }

    private static ReaderDetails existingReader(String photoUri) {
        ReaderDetails reader =
                new ReaderDetails(
                        new ReaderNumber(1),
                        "maria@gmail.com",
                        "Maria Silva",
                        "1990-05-10",
                        "929292929",
                        true,
                        false,
                        false,
                        photoUri,
                        null);
        ReflectionTestUtils.setField(reader, "version", 0L);
        return reader;
    }
}
