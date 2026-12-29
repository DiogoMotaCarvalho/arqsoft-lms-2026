package pt.psoft.g1.psoftg1.genreconsolidation.api;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationSaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;

@SpringBootTest
@AutoConfigureMockMvc
class GenreConsolidationControllerTest {

    private static final String BODY = "{\"targetGenreId\":\"Thriller\"}";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private GenreConsolidationSaga consolidation;

    @MockitoBean private SagaOutcomeAwaiter awaiter;

    @MockitoBean private SagaInstanceRepository sagaRepository;

    private final SagaInstance saga =
            SagaInstance.start(GenreConsolidationSaga.TYPE, "ConsolidateGenre", "{}");

    @Test
    void ensureCompletedConsolidationAnswersOk() throws Exception {
        saga.complete();
        when(consolidation.start("Romance", "Thriller")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(consolidate("Romance", BODY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationId").value(saga.getSagaId()))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void ensureCompensatedConsolidationAnswersConflict() throws Exception {
        saga.compensate("Genre Thriller is merged");
        saga.markCompensated();
        when(consolidation.start("Romance", "Thriller")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(consolidate("Romance", BODY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.failureReason").value("Genre Thriller is merged"));
    }

    @Test
    void ensureRunningConsolidationAnswersAcceptedWithTheOperation() throws Exception {
        when(consolidation.start("Romance", "Thriller")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(consolidate("Romance", BODY)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/operations/" + saga.getSagaId()));
    }

    @Test
    void ensureConsolidationIntoItselfIsABadRequest() throws Exception {
        mockMvc.perform(asLibrarian(consolidate("Thriller", BODY)))
                .andExpect(status().isBadRequest());

        verify(consolidation, never()).start("Thriller", "Thriller");
    }

    @Test
    void ensureMissingTargetIsABadRequest() throws Exception {
        mockMvc.perform(asLibrarian(consolidate("Romance", "{}")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ensureReaderCannotConsolidate() throws Exception {
        mockMvc.perform(
                        consolidate("Romance", BODY)
                                .with(
                                        jwt().authorities(
                                                        new SimpleGrantedAuthority(
                                                                "ROLE_READER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void ensureOperationIsFoundById() throws Exception {
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        mockMvc.perform(asLibrarian(get("/api/v1/operations/" + saga.getSagaId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("ConsolidateGenre"));
    }

    @Test
    void ensureUnknownOperationIsNotFound() throws Exception {
        when(sagaRepository.findBySagaId("unknown")).thenReturn(Optional.empty());

        mockMvc.perform(asLibrarian(get("/api/v1/operations/unknown")))
                .andExpect(status().isNotFound());
    }

    private static MockHttpServletRequestBuilder consolidate(String source, String body) {
        return post("/api/v1/genres/" + source + "/consolidation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder asLibrarian(
            MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_LIBRARIAN")));
    }
}
