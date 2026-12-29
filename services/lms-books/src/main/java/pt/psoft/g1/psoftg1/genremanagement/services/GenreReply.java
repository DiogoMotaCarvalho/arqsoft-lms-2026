package pt.psoft.g1.psoftg1.genremanagement.services;

import java.util.List;

public record GenreReply(
        String sourceGenreId, String targetGenreId, List<String> movedIsbns, int booksMoved) {}
