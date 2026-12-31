package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BookReadCacheConfig {

    @Bean
    public Cache<String, CachedResponse> bookReadCache(
            @Value("${lms.books.read-cache.spec:maximumSize=20000,expireAfterWrite=60s}")
                    String spec) {
        return Caffeine.from(spec).build();
    }

    @Bean
    public FilterRegistrationBean<BookReadCacheFilter> bookReadCacheFilter(
            Cache<String, CachedResponse> bookReadCache) {
        FilterRegistrationBean<BookReadCacheFilter> registration =
                new FilterRegistrationBean<>(new BookReadCacheFilter(bookReadCache));
        registration.addUrlPatterns("/api/*");
        return registration;
    }
}
