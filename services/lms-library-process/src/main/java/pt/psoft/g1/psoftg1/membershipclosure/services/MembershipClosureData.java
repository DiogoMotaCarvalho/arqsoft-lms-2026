package pt.psoft.g1.psoftg1.membershipclosure.services;

import java.util.List;

public record MembershipClosureData(String readerNumber, String userId, List<String> activeLoans) {

    public static MembershipClosureData of(String readerNumber) {
        return new MembershipClosureData(readerNumber, null, List.of());
    }

    public MembershipClosureData withUserId(String user) {
        return new MembershipClosureData(readerNumber, user, activeLoans);
    }

    public MembershipClosureData withActiveLoans(List<String> loans) {
        return new MembershipClosureData(readerNumber, userId, List.copyOf(loans));
    }

    public ReaderCommand reader() {
        return new ReaderCommand(readerNumber);
    }

    public UserCommand user() {
        return new UserCommand(userId);
    }
}
