package pt.psoft.g1.psoftg1.membershipclosure.api;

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
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureSaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;

@SpringBootTest
@AutoConfigureMockMvc
class MembershipClosureControllerTest {

    private static final String PATH = "/api/v1/readers/2026/7/membership-closure";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private MembershipClosureSaga closure;

    @MockitoBean private SagaOutcomeAwaiter awaiter;

    private final SagaInstance saga =
            SagaInstance.start(
                    MembershipClosureSaga.TYPE,
                    "SuspendLending",
                    "{\"readerNumber\":\"2026/7\",\"userId\":null,"
                            + "\"activeLoans\":[\"2026/10\"]}");

    @Test
    void ensureCompletedClosureAnswersOk() throws Exception {
        saga.complete();
        when(closure.start("2026/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationId").value(saga.getSagaId()))
                .andExpect(jsonPath("$.type").value("MembershipClosure"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void ensureReaderWithActiveLoansAnswersConflictWithTheLoans() throws Exception {
        saga.compensate("Reader 2026/7 has active loans");
        saga.markCompensated();
        when(closure.start("2026/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(PATH)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.failureReason").value("Reader 2026/7 has active loans"))
                .andExpect(jsonPath("$.result.activeLoans[0]").value("2026/10"));
    }

    @Test
    void ensureRunningClosureAnswersAcceptedWithTheOperation() throws Exception {
        when(closure.start("2026/7")).thenReturn(saga);
        when(awaiter.await(saga.getSagaId())).thenReturn(saga);

        mockMvc.perform(asLibrarian(post(PATH)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/operations/" + saga.getSagaId()));
    }

    @Test
    void ensureReaderCannotCloseAMembership() throws Exception {
        mockMvc.perform(
                        post(PATH)
                                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_READER"))))
                .andExpect(status().isForbidden());

        verify(closure, never()).start(anyString());
    }

    @Test
    void ensureMalformedReaderNumberIsABadRequest() throws Exception {
        mockMvc.perform(asLibrarian(post("/api/v1/readers/2026/x/membership-closure")))
                .andExpect(status().isBadRequest());

        verify(closure, never()).start(anyString());
    }

    private static MockHttpServletRequestBuilder asLibrarian(
            MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_LIBRARIAN")));
    }
}
