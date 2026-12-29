package pt.psoft.g1.psoftg1.lostcopy.api;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;

@SpringBootTest
@AutoConfigureMockMvc
class LostCopyControllerTest {

    private static final String LOSS = "/api/v1/lendings/2025/7/loss";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private LostCopySaga lostCopy;

    @MockitoBean private SagaOutcomeAwaiter awaiter;

    @MockitoBean private SagaInstanceRepository sagaRepository;

    private final SagaInstance saga =
            SagaInstance.start(LostCopySaga.TYPE, "CloseLendingAsLost", "{}");

    @Test
    void ensureCompletedLossAnswersOk() throws Exception {
        saga.complete();
        when(lostCopy.start("2025/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(LOSS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value(LostCopySaga.TYPE))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void ensureLossOfAnInactiveLendingAnswersConflict() throws Exception {
        saga.compensate("Lending 2025/7 is not active");
        saga.markCompensated();
        when(lostCopy.start("2025/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(LOSS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.failureReason").value("Lending 2025/7 is not active"));
    }

    @Test
    void ensureRunningLossAnswersAcceptedWithTheOperation() throws Exception {
        when(lostCopy.start("2025/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(LOSS)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/operations/" + saga.getSagaId()));
    }

    @Test
    void ensureMalformedLendingNumberIsABadRequest() throws Exception {
        mockMvc.perform(asLibrarian(post("/api/v1/lendings/abc/7/loss")))
                .andExpect(status().isBadRequest());

        verify(lostCopy, never()).start(anyString());
    }

    @Test
    void ensureReaderCannotReportALoss() throws Exception {
        mockMvc.perform(
                        post(LOSS)
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_READER"))))
                .andExpect(status().isForbidden());
    }

    private static MockHttpServletRequestBuilder asLibrarian(
            MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_LIBRARIAN")));
    }
}
