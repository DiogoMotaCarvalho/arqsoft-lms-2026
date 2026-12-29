package pt.psoft.g1.psoftg1.membershipclosure.services;

import java.util.List;

public record LendingSuspensionRejectedReply(String reason, List<String> activeLoans) {}
