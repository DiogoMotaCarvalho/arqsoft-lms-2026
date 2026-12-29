package pt.psoft.g1.psoftg1.genremanagement.services;

import java.util.List;

public record GenreCommand(String sourceGenreId, String targetGenreId, List<String> isbns) {}
