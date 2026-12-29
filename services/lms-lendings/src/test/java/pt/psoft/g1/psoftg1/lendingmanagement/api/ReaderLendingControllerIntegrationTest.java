package pt.psoft.g1.psoftg1.lendingmanagement.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;

@Transactional
@SpringBootTest
@AutoConfigureMockMvc
class ReaderLendingControllerIntegrationTest {

    private static final String ISBN = "9782826012092";

    private static final String READER_NUMBER = "2025/7";

    @Autowired private MockMvc mockMvc;

    @Autowired private CopyReplicaRepository copyRepository;

    @Autowired private ReaderReplicaRepository readerRepository;

    @Autowired private LendingRepository lendingRepository;

    @BeforeEach
    void setUp() {
        CopyReplica copy =
                copyRepository.save(
                        new CopyReplica(ISBN + "-9", ISBN, "O Inspetor Max", CopyStatus.AVAILABLE));
        ReaderReplica reader =
                readerRepository.save(
                        new ReaderReplica(
                                READER_NUMBER,
                                "ana@gmail.com",
                                "919191919",
                                MembershipStatus.ACTIVE));
        lendingRepository.save(
                Lending.newBootstrappingLending(
                        copy, reader, 2025, 4242, LocalDate.of(2025, 3, 1), null, 15, 200));
    }

    @Test
    void ensureReaderSeesOwnLendingsOfABook() throws Exception {
        mockMvc.perform(
                        get("/api/readers/" + READER_NUMBER + "/lendings")
                                .param("isbn", ISBN)
                                .with(reader("3,ana@gmail.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lendingNumber").value("2025/4242"))
                .andExpect(jsonPath("$[0].bookTitle").value("O Inspetor Max"))
                .andExpect(
                        jsonPath("$[0]._links.book.href")
                                .value("http://localhost/api/books/" + ISBN));
    }

    @Test
    void ensureReaderCannotSeeLendingsOfAnotherReader() throws Exception {
        mockMvc.perform(
                        get("/api/readers/" + READER_NUMBER + "/lendings")
                                .param("isbn", ISBN)
                                .with(reader("4,rui@gmail.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void ensureUnknownReaderIsNotFound() throws Exception {
        mockMvc.perform(
                        get("/api/readers/2025/9999/lendings")
                                .param("isbn", ISBN)
                                .with(reader("3,ana@gmail.com")))
                .andExpect(status().isNotFound());
    }

    private static RequestPostProcessor reader(String subject) {
        return jwt().jwt(token -> token.subject(subject))
                .authorities(new SimpleGrantedAuthority("ROLE_READER"));
    }
}
