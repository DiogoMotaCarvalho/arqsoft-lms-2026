package CDC.producer;

import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import pt.psoft.g1.psoftg1.bookmanagement.api.BookViewAMQP;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public class BookMessageBuilder {
    private ObjectMapper mapper = new ObjectMapper();
    private BookViewAMQP bookViewAMQP;

    public BookMessageBuilder withBook(BookViewAMQP bookViewAMQP) {
        this.bookViewAMQP = bookViewAMQP;
        return this;
    }

    public Message<String> build() throws JacksonException {
        return MessageBuilder.withPayload(this.mapper.writeValueAsString(this.bookViewAMQP))
                .setHeader("Content-Type", "application/json; charset=utf-8")
                .build();
    }
}
