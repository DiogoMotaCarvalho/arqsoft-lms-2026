package pt.psoft.g1.psoftg1.reportmanagement.repositories;

import java.time.LocalDate;
import java.util.List;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookLendingCount;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMonthValue;

public interface ReportQueries {

    List<BookLendingCount> topBooksLent(LocalDate after, int limit);

    List<GenreMonthValue> lendingsPerMonthByGenre(LocalDate from, LocalDate to);

    List<GenreMonthValue> averageDurationPerMonthByGenre(LocalDate from, LocalDate to);
}
