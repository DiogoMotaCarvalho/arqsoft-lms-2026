package pt.psoft.g1.psoftg1.reportmanagement.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "A Genre and its value in one month.")
public class GenreLendingsView {
    @NotNull private String genre;

    private Number value;
}
