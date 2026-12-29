package pt.psoft.g1.psoftg1.shared.api;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.mapstruct.Named;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;

public abstract class MapperInterface {

    public <T> String map(final T value) {
        return value == null ? null : value.toString();
    }

    public <T> T mapOpt(final Optional<T> i) {
        return i.orElse(null);
    }

    @Named(value = "lendingLink")
    protected Map<String, String> mapLendingLink(Lending lending) {
        return link("/api/lendings/", lending.getLendingNumber());
    }

    @Named(value = "bookLink")
    protected Map<String, String> mapBookLink(String isbn) {
        return link("/api/books/", isbn);
    }

    @Named(value = "readerLink")
    protected Map<String, String> mapReaderLink(String readerNumber) {
        return link("/api/readers/", readerNumber);
    }

    private static Map<String, String> link(String collection, String id) {
        Map<String, String> link = new HashMap<>();
        link.put(
                "href",
                ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path(collection)
                        .path(id)
                        .toUriString());
        return link;
    }
}
