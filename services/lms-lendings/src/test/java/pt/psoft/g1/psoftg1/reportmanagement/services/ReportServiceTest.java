package pt.psoft.g1.psoftg1.reportmanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.ReportQueries;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @Mock private ReportQueries queries;

    private ReportService service() {
        return new ReportService(
                queries, Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void ensureTopBooksAreTheFiveMostLentOfTheLastYear() {
        List<BookLendingCount> top =
                List.of(new BookLendingCount("1", "T", "G", List.of(), null, 3L));
        when(queries.topBooksLent(TODAY.minusYears(1), 5)).thenReturn(top);

        assertThat(service().topBooksLent()).isEqualTo(top);
    }

    @Test
    void ensureLendingsPerMonthAreGroupedByMonthOverTheLastTwelveMonths() {
        when(queries.lendingsPerMonthByGenre(TODAY.minusMonths(12), TODAY))
                .thenReturn(
                        List.of(
                                new GenreMonthValue("Acção", 2026, 11, 2L),
                                new GenreMonthValue("Infantil", 2026, 11, 1L),
                                new GenreMonthValue("Infantil", 2026, 12, 4L)));

        List<GenreMonthReport> report = service().lendingsPerMonthLastTwelveMonths();

        assertThat(report).hasSize(2);
        assertThat(report.get(0).year()).isEqualTo(2026);
        assertThat(report.get(0).month()).isEqualTo(11);
        assertThat(report.get(0).values())
                .containsExactly(new GenreValue("Acção", 2L), new GenreValue("Infantil", 1L));
        assertThat(report.get(1).month()).isEqualTo(12);
    }

    @Test
    void ensureEmptyLendingsPerMonthIsNotFound() {
        when(queries.lendingsPerMonthByGenre(TODAY.minusMonths(12), TODAY)).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service().lendingsPerMonthLastTwelveMonths());
    }

    @Test
    void ensureAverageDurationUsesTheGivenPeriod() {
        when(queries.averageDurationPerMonthByGenre(
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)))
                .thenReturn(List.of(new GenreMonthValue("Infantil", 2026, 2, 7.5)));

        List<GenreMonthReport> report =
                service().averageDurationPerMonth("2026-01-01", "2026-06-30");

        assertThat(report.get(0).values()).containsExactly(new GenreValue("Infantil", 7.5));
    }

    @Test
    void ensureMalformedDateIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service().averageDurationPerMonth("2026-13-01", "2026-06-30"));
    }

    @Test
    void ensureStartAfterEndIsRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service().averageDurationPerMonth("2026-07-01", "2026-06-30"));
    }

    @Test
    void ensureEmptyAverageDurationIsNotFound() {
        when(queries.averageDurationPerMonthByGenre(
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)))
                .thenReturn(List.of());

        assertThrows(
                NotFoundException.class,
                () -> service().averageDurationPerMonth("2026-01-01", "2026-06-30"));
    }
}
