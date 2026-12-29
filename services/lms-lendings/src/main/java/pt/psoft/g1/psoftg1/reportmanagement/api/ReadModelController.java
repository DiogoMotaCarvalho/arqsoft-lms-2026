package pt.psoft.g1.psoftg1.reportmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReadModelRebuilder;

@Tag(name = "Reports", description = "Reports served by the read model")
@RestController
@RequiredArgsConstructor
public class ReadModelController {

    private final ReadModelRebuilder rebuilder;

    @Operation(summary = "Rebuilds the lending facts of the read model from the write model")
    @PostMapping("/api/lendings/read-model/rebuild")
    public Map<String, Integer> rebuild() {
        return Map.of("rebuiltLendings", rebuilder.rebuild());
    }
}
