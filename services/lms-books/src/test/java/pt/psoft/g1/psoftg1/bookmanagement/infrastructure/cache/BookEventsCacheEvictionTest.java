package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookEventsCacheEvictionTest {

    @Spy private Cache<String, CachedResponse> cache = Caffeine.newBuilder().build();

    @InjectMocks private BookEventsCacheEviction eviction;

    @Test
    void clearsTheCacheWhenACatalogueEventArrives() {
        cache.put("/api/books/1", new CachedResponse("application/json", null, new byte[0]));

        eviction.onCatalogueEvent();

        assertEquals(0, cache.estimatedSize());
    }
}
