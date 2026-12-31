package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

public record CachedResponse(String contentType, String eTag, byte[] body) {}
