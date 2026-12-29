package pt.psoft.g1.psoftg1.reportmanagement.services;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.ReportQueries;

@Service
@RequiredArgsConstructor
public class ReportService {

    private static final int TOP_BOOKS = 5;

    private final ReportQueries queries;

    private final Clock clock;

    public List<BookLendingCount> topBooksLent() {
        return queries.topBooksLent(LocalDate.now(clock).minusYears(1), TOP_BOOKS);
    }

    public List<GenreMonthReport> lendingsPerMonthLastTwelveMonths() {
        LocalDate today = LocalDate.now(clock);
        List<GenreMonthValue> values =
                queries.lendingsPerMonthByGenre(today.minusMonths(12), today);
        if (!values.isEmpty()) {
            return byMonth(values);
        } else {
            throw new NotFoundException("No genres to show");
        }
    }

    public List<GenreMonthReport> averageDurationPerMonth(String start, String end) {
        LocalDate startDate = parse(start);
        LocalDate endDate = parse(end);
        if (!startDate.isAfter(endDate)) {
            return averageDurationPerMonth(startDate, endDate);
        } else {
            throw new IllegalArgumentException("Start date cannot be after end date");
        }
    }

    private static LocalDate parse(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Expected format is YYYY-MM-DD", e);
        }
    }

    private List<GenreMonthReport> averageDurationPerMonth(LocalDate startDate, LocalDate endDate) {
        List<GenreMonthValue> values = queries.averageDurationPerMonthByGenre(startDate, endDate);
        if (!values.isEmpty()) {
            return byMonth(values);
        } else {
            throw new NotFoundException("No objects match the provided criteria");
        }
    }

    private static List<GenreMonthReport> byMonth(List<GenreMonthValue> values) {
        Map<YearMonth, List<GenreValue>> months =
                values.stream()
                        .collect(
                                Collectors.groupingBy(
                                        value -> YearMonth.of(value.year(), value.month()),
                                        LinkedHashMap::new,
                                        Collectors.mapping(
                                                value ->
                                                        new GenreValue(
                                                                value.genre(), value.value()),
                                                Collectors.toList())));
        return months.entrySet().stream()
                .map(
                        month ->
                                new GenreMonthReport(
                                        month.getKey().getYear(),
                                        month.getKey().getMonthValue(),
                                        month.getValue()))
                .toList();
    }
}
