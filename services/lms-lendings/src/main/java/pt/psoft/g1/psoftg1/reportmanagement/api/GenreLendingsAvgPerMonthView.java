package pt.psoft.g1.psoftg1.reportmanagement.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Data;

@Data
@Schema(description = "A Genre and its lending duration averages per month.")
public class GenreLendingsAvgPerMonthView {
    private Integer year;

    private Integer month;

    private List<GenreLendingsView> durationAverages;
}
