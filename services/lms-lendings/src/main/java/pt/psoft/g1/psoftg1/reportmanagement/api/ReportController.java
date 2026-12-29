package pt.psoft.g1.psoftg1.reportmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReportService;
import pt.psoft.g1.psoftg1.shared.api.ListResponse;

@Tag(name = "Reports", description = "Reports served by the read model")
@RestController
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    private final ReportViewMapper reportViewMapper;

    @Operation(summary = "Gets the five books most lent in the last year")
    @GetMapping("/api/books/top5")
    public ListResponse<BookCountView> getTop5BooksLent() {
        return new ListResponse<>(reportViewMapper.toBookCountView(reportService.topBooksLent()));
    }

    @Operation(summary = "Gets the lendings per month and genre of the last twelve months")
    @GetMapping("/api/genres/lendingsPerMonthLastTwelveMonths")
    public ListResponse<GenreLendingsCountPerMonthView> getLendingsPerMonthLastYearByGenre() {
        return new ListResponse<>(
                reportViewMapper.toGenreLendingsCountPerMonthView(
                        reportService.lendingsPerMonthLastTwelveMonths()));
    }

    @Operation(summary = "Gets the average lending duration per month and genre in a period")
    @GetMapping("/api/genres/lendingsAverageDurationPerMonth")
    public ListResponse<GenreLendingsAvgPerMonthView> getLendingsAverageDurationPerMonth(
            @RequestParam("startDate") final String start,
            @RequestParam("endDate") final String end) {
        return new ListResponse<>(
                reportViewMapper.toGenreLendingsAvgPerMonthView(
                        reportService.averageDurationPerMonth(start, end)));
    }
}
