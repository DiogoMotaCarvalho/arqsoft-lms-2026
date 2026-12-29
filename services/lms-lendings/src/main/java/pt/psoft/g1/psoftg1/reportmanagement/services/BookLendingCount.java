package pt.psoft.g1.psoftg1.reportmanagement.services;

import java.util.List;

public record BookLendingCount(
        String isbn,
        String title,
        String genre,
        List<String> authors,
        String description,
        long lendingCount) {}
