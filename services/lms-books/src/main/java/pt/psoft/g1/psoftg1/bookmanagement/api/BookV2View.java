package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

@Data
@Schema(description = "A Book, version 2: the genre field is named genreName")
public class BookV2View {
    @NotNull private String title;

    @NotNull private List<String> authors;

    @NotNull private String genreName;

    private String description;

    @NotNull private String isbn;

    private Map<String, Object> _links = new HashMap<>();
}
