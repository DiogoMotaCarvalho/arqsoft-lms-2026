package pt.psoft.g1.psoftg1.lendingmanagement.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

@Data
@Schema(description = "A Lending")
public class LendingView {

    @NotNull private String lendingNumber;

    @NotNull private String bookTitle;

    @NotNull private LocalDate startDate;

    @NotNull private LocalDate limitDate;

    private LocalDate returnedDate;

    private int renewalCount;

    private String outcome;

    private Integer daysUntilReturn;

    private Integer daysOverdue;

    private Integer fineValueInCents;

    @JsonProperty("_links")
    @Setter
    @Getter
    private LendingLinksView _links;
}

/*>
A: a ambos deve ser facultado:
>- lending number
>- book title
>- lending date
>- return date
>- number of days till return date (if applicable)
>- number of days in overdue (if applicable)
>- fine amount (if applicable)
*/
