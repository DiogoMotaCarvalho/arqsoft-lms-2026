package pt.psoft.g1.psoftg1.readermanagement.services;

public record GenreInterestCommand(String sourceGenreId, String targetGenreId) {

    public boolean isValid() {
        return hasText(sourceGenreId) && hasText(targetGenreId) && !sourceGenreId.equals(targetGenreId);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
