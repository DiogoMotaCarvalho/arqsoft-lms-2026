package pt.psoft.g1.psoftg1.genreconsolidation.services;

import java.util.List;

public record GenreRevert(String sourceGenreId, String targetGenreId, List<String> isbns) {}
