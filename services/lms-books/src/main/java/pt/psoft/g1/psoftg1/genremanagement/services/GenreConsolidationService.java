package pt.psoft.g1.psoftg1.genremanagement.services;

public interface GenreConsolidationService {

    void consolidate(String sagaId, GenreCommand command);

    void finalizeMerge(String sagaId, GenreCommand command);

    void revert(String sagaId, GenreCommand command);
}
