package pt.psoft.g1.psoftg1.lendingmanagement.services;

import java.util.List;

public record LendingSuspensionRejection(
        String command, String reason, String readerNumber, List<String> activeLoans) {}
