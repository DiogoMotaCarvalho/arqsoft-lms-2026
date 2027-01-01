package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

import com.github.benmanes.caffeine.cache.Cache;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

@RequiredArgsConstructor
public class BookReadCacheFilter extends OncePerRequestFilter {

    private static final Pattern BOOK_BY_ISBN = Pattern.compile("^/api/books/[^/]+$");

    private static final Pattern CATALOGUE = Pattern.compile("^/api/(books|authors|genres)(/.*)?$");

    private static final String BOOKS = "/api/books";

    private static final Set<String> TITLE_ONLY = Set.of("title");

    private final Cache<String, CachedResponse> cache;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isCacheableRead(request)) {
            serveRead(request, response, chain);
        } else {
            chain.doFilter(request, response);
            evictAfterCatalogueWrite(request, response);
        }
    }

    private boolean isCacheableRead(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod())
                && (isBookByIsbn(request) || isBooksByTitle(request));
    }

    private boolean isBookByIsbn(HttpServletRequest request) {
        return BOOK_BY_ISBN.matcher(request.getRequestURI()).matches()
                && request.getQueryString() == null;
    }

    private boolean isBooksByTitle(HttpServletRequest request) {
        return BOOKS.equals(request.getRequestURI())
                && TITLE_ONLY.equals(request.getParameterMap().keySet());
    }

    private void serveRead(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getRequestURI() + "?" + request.getQueryString();
        CachedResponse cached = cache.getIfPresent(key);
        if (cached != null) {
            write(cached, response);
        } else {
            readThrough(key, request, response, chain);
        }
    }

    private void write(CachedResponse cached, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(cached.contentType());
        response.setContentLength(cached.body().length);
        Optional.ofNullable(cached.eTag())
                .ifPresent(eTag -> response.setHeader(HttpHeaders.ETAG, eTag));
        response.getOutputStream().write(cached.body());
    }

    private void readThrough(
            String key, HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        chain.doFilter(request, wrapper);
        if (wrapper.getStatus() == HttpStatus.OK.value()) {
            cache.put(
                    key,
                    new CachedResponse(
                            wrapper.getContentType(),
                            wrapper.getHeader(HttpHeaders.ETAG),
                            wrapper.getContentAsByteArray()));
        } else {
            cache.invalidate(key);
        }
        wrapper.copyBodyToResponse();
    }

    private void evictAfterCatalogueWrite(
            HttpServletRequest request, HttpServletResponse response) {
        if (isCatalogueWrite(request) && response.getStatus() < HttpStatus.BAD_REQUEST.value()) {
            cache.invalidateAll();
        } else {
            cache.cleanUp();
        }
    }

    private boolean isCatalogueWrite(HttpServletRequest request) {
        return !HttpMethod.GET.matches(request.getMethod())
                && !HttpMethod.HEAD.matches(request.getMethod())
                && CATALOGUE.matcher(request.getRequestURI()).matches();
    }
}
