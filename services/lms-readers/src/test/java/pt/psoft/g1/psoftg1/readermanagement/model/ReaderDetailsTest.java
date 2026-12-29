package pt.psoft.g1.psoftg1.readermanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;

class ReaderDetailsTest {

    private static final long PERSISTED_VERSION = 2L;

    private static final String USER_ID = "manuel@gmail.com";

    private ReaderDetails readerDetails;

    @BeforeEach
    void setUp() {
        readerDetails = newDetails("2000-01-01", "919191919", true, "reader.png", null);
        ReflectionTestUtils.setField(readerDetails, "version", PERSISTED_VERSION);
    }

    @Test
    void ensureConstructorSetsAllFields() {
        ReaderDetails details =
                new ReaderDetails(
                        new ReaderNumber(5),
                        USER_ID,
                        "Manuel Coives",
                        "2000-01-01",
                        "919191919",
                        true,
                        true,
                        false,
                        "reader.png",
                        null);

        assertEquals(USER_ID, details.getUserId());
        assertEquals("Manuel Coives", details.getFullName());
        assertEquals(LocalDate.now().getYear() + "/5", details.getReaderNumber());
        assertEquals("919191919", details.getPhoneNumber());
        assertEquals(LocalDate.of(2000, 1, 1), details.getBirthDate().getBirthDate());
        assertTrue(details.isGdprConsent());
        assertTrue(details.isMarketingConsent());
        assertFalse(details.isThirdPartySharingConsent());
        assertEquals("reader.png", details.getPhoto().getPhotoFile());
    }

    @Test
    void ensureNewMembershipIsActive() {
        assertEquals(MembershipStatus.ACTIVE, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureUserIdIsRequired() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new ReaderDetails(
                                new ReaderNumber(5),
                                " ",
                                "Manuel Coives",
                                "2000-01-01",
                                "919191919",
                                true,
                                false,
                                false,
                                null,
                                null));
    }

    @Test
    void ensurePhoneNumberIsRequired() {
        assertThrows(
                IllegalArgumentException.class,
                () -> newDetails("2000-01-01", null, true, null, null));
    }

    @Test
    void ensureReaderMustConsentToGdpr() {
        assertThrows(
                IllegalArgumentException.class,
                () -> newDetails("2000-01-01", "919191919", false, null, null));
    }

    @Test
    void ensureInvalidPhoneNumberIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> newDetails("2000-01-01", "123", true, null, null));
    }

    @Test
    void ensureInvalidBirthDateIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> newDetails("01-01-2000", "919191919", true, null, null));
    }

    @Test
    void ensureBirthDateCannotBeInTheFuture() {
        String tomorrow = LocalDate.now().plusDays(1).toString();
        assertThrows(
                AccessDeniedException.class,
                () -> newDetails(tomorrow, "919191919", true, null, null));
    }

    @Test
    void ensurePhotoIsOptional() {
        assertNull(newDetails("2000-01-01", "919191919", true, null, null).getPhoto());
    }

    @Test
    void ensureInterestListIsOptional() {
        assertTrue(
                newDetails("2000-01-01", "919191919", true, null, null)
                        .getInterestGenreIds()
                        .isEmpty());
    }

    @Test
    void ensureInterestListKeepsGenreIdsWithoutDuplicates() {
        List<String> genres = List.of("Fantasia", "Terror", "Fantasia");

        assertEquals(
                List.of("Fantasia", "Terror"),
                newDetails("2000-01-01", "919191919", true, null, genres).getInterestGenreIds());
    }

    @Test
    void ensurePatchWithStaleVersionFails() {
        assertThrows(
                ConflictException.class,
                () ->
                        readerDetails.applyPatch(
                                1L, null, null, "929292929", false, false, null, null));
        assertEquals("919191919", readerDetails.getPhoneNumber());
    }

    @Test
    void ensurePatchUpdatesDetails() {
        readerDetails.applyPatch(
                PERSISTED_VERSION,
                "Novo Nome",
                "1999-12-31",
                "929292929",
                true,
                true,
                "new.png",
                List.of("Fantasia"));

        assertEquals("Novo Nome", readerDetails.getFullName());
        assertEquals(LocalDate.of(1999, 12, 31), readerDetails.getBirthDate().getBirthDate());
        assertEquals("929292929", readerDetails.getPhoneNumber());
        assertTrue(readerDetails.isMarketingConsent());
        assertTrue(readerDetails.isThirdPartySharingConsent());
        assertEquals("new.png", readerDetails.getPhoto().getPhotoFile());
        assertEquals(List.of("Fantasia"), readerDetails.getInterestGenreIds());
    }

    @Test
    void ensurePatchKeepsValuesThatAreNotProvided() {
        readerDetails.applyPatch(PERSISTED_VERSION, null, null, null, false, false, null, null);

        assertEquals("Manuel Coives", readerDetails.getFullName());
        assertEquals(USER_ID, readerDetails.getUserId());
        assertEquals(LocalDate.of(2000, 1, 1), readerDetails.getBirthDate().getBirthDate());
        assertEquals("919191919", readerDetails.getPhoneNumber());
        assertEquals("reader.png", readerDetails.getPhoto().getPhotoFile());
        assertTrue(readerDetails.getInterestGenreIds().isEmpty());
    }

    @Test
    void ensurePatchWithInvalidPhoneNumberFails() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        readerDetails.applyPatch(
                                PERSISTED_VERSION, null, null, "123", false, false, null, null));
        assertEquals("919191919", readerDetails.getPhoneNumber());
    }

    @Test
    void ensurePatchWithInvalidNameFails() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        readerDetails.applyPatch(
                                PERSISTED_VERSION, "M@nuel", null, null, false, false, null, null));
        assertEquals("Manuel Coives", readerDetails.getFullName());
    }

    @Test
    void ensurePatchWithInvalidBirthDateFails() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        readerDetails.applyPatch(
                                PERSISTED_VERSION,
                                null,
                                "31/12/1999",
                                null,
                                false,
                                false,
                                null,
                                null));
        assertEquals(LocalDate.of(2000, 1, 1), readerDetails.getBirthDate().getBirthDate());
    }

    @Test
    void ensureRemovePhotoWithStaleVersionFails() {
        assertThrows(ConflictException.class, () -> readerDetails.removePhoto(1L));
        assertNotNull(readerDetails.getPhoto());
    }

    @Test
    void ensureRemovePhotoClearsPhoto() {
        readerDetails.removePhoto(PERSISTED_VERSION);
        assertNull(readerDetails.getPhoto());
    }

    @Test
    void ensureActiveMembershipCanBeClosed() {
        readerDetails.closeMembership();

        assertEquals(MembershipStatus.CLOSED, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureActiveMembershipCanBeBlocked() {
        readerDetails.block();

        assertEquals(MembershipStatus.BLOCKED, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureClosedMembershipCannotBeBlocked() {
        readerDetails.closeMembership();

        assertThrows(ConflictException.class, readerDetails::block);
        assertEquals(MembershipStatus.CLOSED, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureBlockedMembershipCannotBeClosed() {
        readerDetails.block();

        assertThrows(ConflictException.class, readerDetails::closeMembership);
    }

    @Test
    void ensureClosedMembershipCanBeReopened() {
        readerDetails.closeMembership();

        readerDetails.reopenMembership();

        assertEquals(MembershipStatus.ACTIVE, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureBlockedMembershipCannotBeReopened() {
        readerDetails.block();

        assertThrows(ConflictException.class, readerDetails::reopenMembership);
        assertEquals(MembershipStatus.BLOCKED, readerDetails.getMembershipStatus());
    }

    @Test
    void ensureInterestIsReplacedInPlace() {
        ReaderDetails details =
                newDetails("2000-01-01", "919191919", true, null, List.of("Romance", "Fantasia"));

        assertTrue(details.replaceInterest("Romance", "Thriller"));

        assertEquals(List.of("Thriller", "Fantasia"), details.getInterestGenreIds());
    }

    @Test
    void ensureReplacedInterestIsNotDuplicated() {
        ReaderDetails details =
                newDetails("2000-01-01", "919191919", true, null, List.of("Romance", "Thriller"));

        assertTrue(details.replaceInterest("Romance", "Thriller"));

        assertEquals(List.of("Thriller"), details.getInterestGenreIds());
    }

    @Test
    void ensureMissingInterestIsNotReplaced() {
        ReaderDetails details =
                newDetails("2000-01-01", "919191919", true, null, List.of("Fantasia"));

        assertFalse(details.replaceInterest("Romance", "Thriller"));

        assertEquals(List.of("Fantasia"), details.getInterestGenreIds());
    }

    private ReaderDetails newDetails(
            String birthDate, String phone, boolean gdpr, String photo, List<String> interests) {
        return new ReaderDetails(
                new ReaderNumber(5),
                USER_ID,
                "Manuel Coives",
                birthDate,
                phone,
                gdpr,
                false,
                false,
                photo,
                interests);
    }
}
