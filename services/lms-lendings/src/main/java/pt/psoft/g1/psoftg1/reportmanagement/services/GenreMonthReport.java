package pt.psoft.g1.psoftg1.reportmanagement.services;

import java.util.List;

public record GenreMonthReport(int year, int month, List<GenreValue> values) {}
