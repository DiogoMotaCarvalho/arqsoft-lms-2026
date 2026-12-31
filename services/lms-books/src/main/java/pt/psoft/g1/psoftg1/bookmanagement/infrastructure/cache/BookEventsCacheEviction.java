package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.cache;

import com.github.benmanes.caffeine.cache.Cache;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;

@Component
@RequiredArgsConstructor
public class BookEventsCacheEviction {

    private final Cache<String, CachedResponse> bookReadCache;

    @RabbitListener(
            bindings =
                    @QueueBinding(
                            value = @Queue(exclusive = "true", autoDelete = "true"),
                            exchange =
                                    @Exchange(
                                            value = Exchanges.EVENTS,
                                            type = "topic",
                                            declare = "false"),
                            key = {"books.book.*", "books.genre.merged"}))
    public void onCatalogueEvent() {
        bookReadCache.invalidateAll();
    }
}
