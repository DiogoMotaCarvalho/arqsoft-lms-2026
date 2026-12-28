package pt.psoft.g1.psoftg1.genremanagement.services;

import java.util.Optional;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

public interface GenreService {
    Iterable<Genre> findAll();

    Genre save(Genre genre);

    Optional<Genre> findByString(String name);

    //    List<GenreBookCountDTO> findTopGenreByBooks();

    //    List<GenreLendingsDTO> getAverageLendings(GetAverageLendingsQuery query, Page page);

    //    List<GenreLendingsPerMonthDTO> getLendingsPerMonthLastYearByGenre();

    //    List<GenreLendingsPerMonthDTO> getLendingsAverageDurationPerMonth(String startDate, String
    // endDate);
}
