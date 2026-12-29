package pt.psoft.g1.psoftg1.readermanagement.model;

import jakarta.persistence.Basic;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.shared.model.EntityWithPhoto;
import pt.psoft.g1.psoftg1.shared.model.Name;

@Entity
@Table(
        name = "READER_DETAILS",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uc_reader_details_user_id",
                    columnNames = {"USER_ID"}),
            @UniqueConstraint(
                    name = "uc_reader_details_reader_number",
                    columnNames = {"READER_NUMBER"})
        })
public class ReaderDetails extends EntityWithPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private Long pk;

    @Getter
    @Column(name = "USER_ID", nullable = false, updatable = false)
    private String userId;

    @Embedded private Name fullName;

    private ReaderNumber readerNumber;

    @Embedded @Getter private BirthDate birthDate;

    @Embedded private PhoneNumber phoneNumber;

    @Basic @Getter private boolean gdprConsent;

    @Basic @Getter private boolean marketingConsent;

    @Basic @Getter private boolean thirdPartySharingConsent;

    @Getter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MembershipStatus membershipStatus;

    @Version @Getter private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "READER_GENRE_INTEREST",
            joinColumns = @JoinColumn(name = "READER_DETAILS_PK"))
    @OrderColumn(name = "POSITION")
    @Column(name = "GENRE_ID", nullable = false)
    private List<String> interestGenreIds = new ArrayList<>();

    protected ReaderDetails() {}

    public ReaderDetails(
            ReaderNumber readerNumber,
            String userId,
            String fullName,
            String birthDate,
            String phoneNumber,
            boolean gdpr,
            boolean marketing,
            boolean thirdParty,
            String photoURI,
            List<String> interestGenreIds) {
        boolean complete = readerNumber != null && hasText(userId) && phoneNumber != null;
        if (complete && gdpr) {
            this.readerNumber = readerNumber;
            this.userId = userId;
            this.fullName = new Name(fullName);
            this.phoneNumber = new PhoneNumber(phoneNumber);
            this.birthDate = new BirthDate(birthDate);
            this.gdprConsent = true;
            this.marketingConsent = marketing;
            this.thirdPartySharingConsent = thirdParty;
            this.membershipStatus = MembershipStatus.ACTIVE;
            setPhotoInternal(photoURI);
            replaceInterests(interestGenreIds);
        } else {
            throw new IllegalArgumentException(rejectionReason(complete));
        }
    }

    public void applyPatch(
            final long currentVersion,
            final String fullName,
            final String birthDate,
            final String phoneNumber,
            final boolean marketing,
            final boolean thirdParty,
            final String photoURI,
            final List<String> interestGenreIds) {
        if (currentVersion == this.version) {
            patchProfile(fullName, birthDate, phoneNumber);
            this.marketingConsent = marketing;
            this.thirdPartySharingConsent = thirdParty;
            if (photoURI != null) {
                setPhotoInternal(photoURI);
            }
            if (interestGenreIds != null) {
                replaceInterests(interestGenreIds);
            }
        } else {
            throw staleVersion();
        }
    }

    public void removePhoto(long desiredVersion) {
        if (desiredVersion == this.version) {
            setPhotoInternal(null);
        } else {
            throw staleVersion();
        }
    }

    public void closeMembership() {
        this.membershipStatus = leaveActive(MembershipStatus.CLOSED);
    }

    public void block() {
        this.membershipStatus = leaveActive(MembershipStatus.BLOCKED);
    }

    public void reopenMembership() {
        if (this.membershipStatus == MembershipStatus.CLOSED) {
            this.membershipStatus = MembershipStatus.ACTIVE;
        } else {
            throw new ConflictException(
                    "Membership of reader "
                            + getReaderNumber()
                            + " is "
                            + this.membershipStatus
                            + " and cannot be reopened");
        }
    }

    public boolean replaceInterest(String sourceGenreId, String targetGenreId) {
        if (this.interestGenreIds.contains(sourceGenreId)) {
            replaceInterests(
                    this.interestGenreIds.stream()
                            .map(genreId -> genreId.equals(sourceGenreId) ? targetGenreId : genreId)
                            .toList());
            return true;
        } else {
            return false;
        }
    }

    public String getReaderNumber() {
        return this.readerNumber.toString();
    }

    public String getPhoneNumber() {
        return this.phoneNumber.toString();
    }

    public String getFullName() {
        return this.fullName.toString();
    }

    public List<String> getInterestGenreIds() {
        return List.copyOf(this.interestGenreIds);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String rejectionReason(boolean complete) {
        if (complete) {
            return "Readers must agree with the GDPR rules";
        } else {
            return "Provided argument resolves to null object";
        }
    }

    private void patchProfile(String fullName, String birthDate, String phoneNumber) {
        if (fullName != null) {
            this.fullName = new Name(fullName);
        }
        if (birthDate != null) {
            this.birthDate = new BirthDate(birthDate);
        }
        if (phoneNumber != null) {
            this.phoneNumber = new PhoneNumber(phoneNumber);
        }
    }

    private void replaceInterests(List<String> genreIds) {
        this.interestGenreIds.clear();
        if (genreIds != null) {
            genreIds.stream().distinct().forEach(this.interestGenreIds::add);
        }
    }

    private MembershipStatus leaveActive(MembershipStatus target) {
        if (this.membershipStatus == MembershipStatus.ACTIVE) {
            return target;
        } else {
            throw new ConflictException(
                    "Membership of reader "
                            + getReaderNumber()
                            + " is "
                            + this.membershipStatus
                            + " and cannot become "
                            + target);
        }
    }

    private ConflictException staleVersion() {
        return new ConflictException(
                "Provided version does not match latest version of this object");
    }
}
