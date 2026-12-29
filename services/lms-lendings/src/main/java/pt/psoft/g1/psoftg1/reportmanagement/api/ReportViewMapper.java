package pt.psoft.g1.psoftg1.reportmanagement.api;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookLendingCount;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMonthReport;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreValue;
import pt.psoft.g1.psoftg1.shared.api.MapperInterface;

@Mapper(componentModel = "spring")
public abstract class ReportViewMapper extends MapperInterface {

    @Mapping(target = "bookView", source = ".")
    public abstract BookCountView toBookCountView(BookLendingCount count);

    public abstract List<BookCountView> toBookCountView(List<BookLendingCount> counts);

    @Mapping(target = "_links", expression = "java(bookLinks(count.isbn()))")
    public abstract BookView toBookView(BookLendingCount count);

    public abstract GenreLendingsView toGenreLendingsView(GenreValue value);

    @Mapping(target = "lendingsCount", source = "values")
    public abstract GenreLendingsCountPerMonthView toGenreLendingsCountPerMonthView(
            GenreMonthReport report);

    public abstract List<GenreLendingsCountPerMonthView> toGenreLendingsCountPerMonthView(
            List<GenreMonthReport> reports);

    @Mapping(target = "durationAverages", source = "values")
    public abstract GenreLendingsAvgPerMonthView toGenreLendingsAvgPerMonthView(
            GenreMonthReport report);

    public abstract List<GenreLendingsAvgPerMonthView> toGenreLendingsAvgPerMonthView(
            List<GenreMonthReport> reports);

    protected Map<String, Object> bookLinks(String isbn) {
        Map<String, Object> links = new HashMap<>();
        links.put(
                "self",
                ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path("/api/books/")
                        .path(isbn)
                        .toUriString());
        return links;
    }
}
