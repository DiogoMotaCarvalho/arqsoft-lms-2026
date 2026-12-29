package pt.psoft.g1.psoftg1.genreconsolidation.api;

import jakarta.validation.constraints.NotBlank;

public record ConsolidateGenreRequest(@NotBlank String targetGenreId) {}
