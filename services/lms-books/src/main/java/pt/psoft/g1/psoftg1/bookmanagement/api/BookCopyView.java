package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "A physical copy of a Book")
public class BookCopyView {
    private String copyId;
    private String isbn;
    private String status;
}
