package pt.psoft.g1.psoftg1.readermanagement.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class ReaderControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void ensureAnonymousRegistrationKeepsTheMonolithContract() throws Exception {
        mockMvc.perform(
                        multipart("/api/readers")
                                .param("username", "rita@gmail.com")
                                .param("password", "Ritinha123!")
                                .param("fullName", "Rita Sousa")
                                .param("birthDate", "2001-02-03")
                                .param("phoneNumber", "912345678")
                                .param("gdpr", "true")
                                .param("interestList", "Fantasia"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.email").value("rita@gmail.com"))
                .andExpect(jsonPath("$.fullName").value("Rita Sousa"))
                .andExpect(jsonPath("$.interestList[0]").value("Fantasia"))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));
    }

    @Test
    void ensureReaderSeesOwnData() throws Exception {
        mockMvc.perform(
                        multipart("/api/readers")
                                .param("username", "tiago@gmail.com")
                                .param("password", "Tiaguinho123!")
                                .param("fullName", "Tiago Costa")
                                .param("birthDate", "2001-02-03")
                                .param("phoneNumber", "913345678")
                                .param("gdpr", "true"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/readers").with(reader("9,tiago@gmail.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("tiago@gmail.com"));
    }

    @Test
    void ensureUnknownReaderOfTokenIsNotFound() throws Exception {
        mockMvc.perform(get("/api/readers").with(reader("9,nobody@gmail.com")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ensureListingRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/readers")).andExpect(status().isUnauthorized());
    }

    @Test
    void ensureReaderCannotSearchReaders() throws Exception {
        mockMvc.perform(
                        post("/api/readers/search")
                                .with(reader("9,tiago@gmail.com"))
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
    }

    private static RequestPostProcessor reader(String subject) {
        return jwt().jwt(token -> token.subject(subject))
                .authorities(new SimpleGrantedAuthority("ROLE_READER"));
    }
}
