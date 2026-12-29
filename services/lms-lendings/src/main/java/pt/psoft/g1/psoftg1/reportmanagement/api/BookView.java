package pt.psoft.g1.psoftg1.reportmanagement.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
@Schema(description = "A Book")
public class BookView {
    @NotNull private String title;

    @NotNull private List<String> authors;

    @NotNull private String genre;

    private String description;

    @NotNull private String isbn;

    @JsonProperty("_links")
    private Map<String, Object> _links = new HashMap<>();
}
