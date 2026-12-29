package pt.psoft.g1.psoftg1.readermanagement.services;

import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;

public record ReaderPayload(
        String readerNumber,
        String userId,
        String fullName,
        String phoneNumber,
        String status,
        long version) {

    public static ReaderPayload of(ReaderDetails reader) {
        return new ReaderPayload(
                reader.getReaderNumber(),
                reader.getUserId(),
                reader.getFullName(),
                reader.getPhoneNumber(),
                reader.getMembershipStatus().name(),
                versionOf(reader));
    }

    private static long versionOf(ReaderDetails reader) {
        if (reader.getVersion() != null) {
            return reader.getVersion();
        } else {
            return 0L;
        }
    }
}
