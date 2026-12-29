package pt.psoft.g1.psoftg1.reportmanagement.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.ReportQueries;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookLendingCount;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMonthValue;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReadModelRebuilder;

@SpringBootTest
@AutoConfigureMockMvc
class ReportControllerIntegrationTest {

    private static final String ISBN = "9789720706386";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private ReportQueries queries;

    @MockitoBean private ReadModelRebuilder rebuilder;

    @Test
    void ensureTopBooksKeepTheMonolithShape() throws Exception {
        when(queries.topBooksLent(any(), any(Integer.class)))
                .thenReturn(
                        List.of(
                                new BookLendingCount(
                                        ISBN, "O País", "Infantil", List.of("Pina"), "D", 4L)));

        mockMvc.perform(get("/api/books/top5").with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].lendingCount").value(4))
                .andExpect(jsonPath("$.items[0].bookView.isbn").value(ISBN))
                .andExpect(jsonPath("$.items[0].bookView.title").value("O País"))
                .andExpect(jsonPath("$.items[0].bookView.genre").value("Infantil"))
                .andExpect(jsonPath("$.items[0].bookView.authors[0]").value("Pina"))
                .andExpect(
                        jsonPath("$.items[0].bookView._links.self")
                                .value("http://localhost/api/books/" + ISBN));
    }

    @Test
    void ensureLendingsPerMonthKeepTheMonolithShape() throws Exception {
        when(queries.lendingsPerMonthByGenre(any(), any()))
                .thenReturn(List.of(new GenreMonthValue("Infantil", 2026, 12, 3L)));

        mockMvc.perform(
                        get("/api/genres/lendingsPerMonthLastTwelveMonths")
                                .with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].year").value(2026))
                .andExpect(jsonPath("$.items[0].month").value(12))
                .andExpect(jsonPath("$.items[0].lendingsCount[0].genre").value("Infantil"))
                .andExpect(jsonPath("$.items[0].lendingsCount[0].value").value(3));
    }

    @Test
    void ensureAverageDurationKeepsTheMonolithShape() throws Exception {
        when(queries.averageDurationPerMonthByGenre(any(), any()))
                .thenReturn(List.of(new GenreMonthValue("Infantil", 2026, 2, 7.5)));

        mockMvc.perform(
                        get("/api/genres/lendingsAverageDurationPerMonth")
                                .param("startDate", "2026-01-01")
                                .param("endDate", "2026-06-30")
                                .with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].durationAverages[0].genre").value("Infantil"))
                .andExpect(jsonPath("$.items[0].durationAverages[0].value").value(7.5));
    }

    @Test
    void ensureMalformedPeriodIsABadRequest() throws Exception {
        mockMvc.perform(
                        get("/api/genres/lendingsAverageDurationPerMonth")
                                .param("startDate", "2026-07-01")
                                .param("endDate", "2026-06-30")
                                .with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ensureEmptyGenreReportIsNotFound() throws Exception {
        when(queries.lendingsPerMonthByGenre(any(), any())).thenReturn(List.of());

        mockMvc.perform(
                        get("/api/genres/lendingsPerMonthLastTwelveMonths")
                                .with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ensureReaderCannotSeeReports() throws Exception {
        mockMvc.perform(get("/api/books/top5").with(role("ROLE_READER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void ensureAdminRebuildsTheReadModel() throws Exception {
        when(rebuilder.rebuild()).thenReturn(7);

        mockMvc.perform(post("/api/lendings/read-model/rebuild").with(role("ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rebuiltLendings").value(7));
    }

    @Test
    void ensureLibrarianCannotRebuildTheReadModel() throws Exception {
        mockMvc.perform(post("/api/lendings/read-model/rebuild").with(role("ROLE_LIBRARIAN")))
                .andExpect(status().isForbidden());
    }

    private static RequestPostProcessor role(String role) {
        return jwt().jwt(token -> token.subject("1,maria@gmail.com"))
                .authorities(new SimpleGrantedAuthority(role));
    }
}
