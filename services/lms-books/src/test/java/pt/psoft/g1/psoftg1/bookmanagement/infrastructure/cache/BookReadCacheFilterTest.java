package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(MockitoExtension.class)
class BookReadCacheFilterTest {

    private static final String BOOK = "/api/books/9782826012092";

    private static final String BODY = "{\"isbn\":\"9782826012092\"}";

    @Spy private Cache<String, CachedResponse> cache = Caffeine.newBuilder().build();

    @InjectMocks private BookReadCacheFilter filter;

    private final AtomicInteger calls = new AtomicInteger();

    @Test
    void servesARepeatedBookReadFromTheCache() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(200));
        MockHttpServletResponse second = new MockHttpServletResponse();

        filter.doFilter(get(BOOK), second, chain(200));

        assertEquals(1, calls.get());
        assertEquals(200, second.getStatus());
        assertEquals(BODY, second.getContentAsString());
        assertEquals("\"3\"", second.getHeader("ETag"));
        assertEquals("application/json", second.getContentType());
    }

    @Test
    void returnsTheBodyOfTheFirstRead() throws Exception {
        MockHttpServletResponse first = new MockHttpServletResponse();

        filter.doFilter(get(BOOK), first, chain(200));

        assertEquals(BODY, first.getContentAsString());
    }

    @Test
    void doesNotCacheAFailedRead() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(404));

        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(404));

        assertEquals(2, calls.get());
    }

    @Test
    void cachesASearchByTitlePerTitle() throws Exception {
        filter.doFilter(byTitle("Encantos"), new MockHttpServletResponse(), chain(200));
        filter.doFilter(byTitle("Encantos"), new MockHttpServletResponse(), chain(200));

        filter.doFilter(byTitle("Outro"), new MockHttpServletResponse(), chain(200));

        assertEquals(2, calls.get());
    }

    @Test
    void doesNotCacheASearchWithOtherCriteria() throws Exception {
        MockHttpServletRequest request = byTitle("Encantos");
        request.addParameter("genre", "Fantasia");
        request.setQueryString("title=Encantos&genre=Fantasia");

        filter.doFilter(request, new MockHttpServletResponse(), chain(200));
        filter.doFilter(request, new MockHttpServletResponse(), chain(200));

        assertEquals(2, calls.get());
    }

    @Test
    void doesNotCacheOtherBookResources() throws Exception {
        filter.doFilter(get(BOOK + "/photo"), new MockHttpServletResponse(), chain(200));

        filter.doFilter(get(BOOK + "/photo"), new MockHttpServletResponse(), chain(200));

        assertEquals(2, calls.get());
    }

    @Test
    void clearsTheCacheAfterASuccessfulCatalogueWrite() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(200));

        filter.doFilter(write("PATCH", BOOK), new MockHttpServletResponse(), chain(200));

        assertEquals(0, cache.estimatedSize());
    }

    @Test
    void clearsTheCacheAfterASuccessfulAuthorWrite() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(200));

        filter.doFilter(
                write("PATCH", "/api/authors/1"), new MockHttpServletResponse(), chain(200));

        assertEquals(0, cache.estimatedSize());
    }

    @Test
    void keepsTheCacheAfterARejectedWrite() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(200));

        filter.doFilter(write("PATCH", BOOK), new MockHttpServletResponse(), chain(409));

        assertEquals(1, cache.estimatedSize());
    }

    @Test
    void keepsTheCacheAfterAWriteOutsideTheCatalogue() throws Exception {
        filter.doFilter(get(BOOK), new MockHttpServletResponse(), chain(200));

        filter.doFilter(write("POST", "/api/other"), new MockHttpServletResponse(), chain(200));

        assertEquals(1, cache.estimatedSize());
    }

    private MockHttpServletRequest get(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }

    private MockHttpServletRequest byTitle(String title) {
        MockHttpServletRequest request = get("/api/books");
        request.addParameter("title", title);
        request.setQueryString("title=" + title);
        return request;
    }

    private MockHttpServletRequest write(String method, String uri) {
        return new MockHttpServletRequest(method, uri);
    }

    private FilterChain chain(int status) {
        return (request, response) -> {
            calls.incrementAndGet();
            HttpServletResponse http = (HttpServletResponse) response;
            http.setStatus(status);
            http.setContentType("application/json");
            http.setHeader("ETag", "\"3\"");
            http.getOutputStream().write(BODY.getBytes(StandardCharsets.UTF_8));
        };
    }
}
