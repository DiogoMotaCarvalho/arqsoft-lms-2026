package pt.psoft.g1.psoftg1.genreconsolidation.services;

import java.util.List;

public record GenreConsolidationData(
        String sourceGenreId,
        String targetGenreId,
        List<String> movedIsbns,
        int booksMoved,
        int readersUpdated) {

    public static GenreConsolidationData of(String sourceGenreId, String targetGenreId) {
        return new GenreConsolidationData(sourceGenreId, targetGenreId, List.of(), 0, 0);
    }

    public GenreConsolidationData withMovedIsbns(List<String> isbns) {
        return new GenreConsolidationData(
                sourceGenreId, targetGenreId, List.copyOf(isbns), isbns.size(), readersUpdated);
    }

    public GenreConsolidationData withReadersUpdated(int readers) {
        return new GenreConsolidationData(
                sourceGenreId, targetGenreId, movedIsbns, booksMoved, readers);
    }

    public GenrePair pair() {
        return new GenrePair(sourceGenreId, targetGenreId);
    }

    public GenreRevert revert() {
        return new GenreRevert(sourceGenreId, targetGenreId, movedIsbns);
    }
}
