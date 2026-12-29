package pt.psoft.g1.psoftg1.bookmanagement.api;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.configuration.SecurityConfig;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

@WebMvcTest(BookCopyController.class)
@Import({SecurityConfig.class, BookCopyViewMapperImpl.class})
class BookCopyControllerIntegrationTest {

    private static final String ISBN = "9789720706386";

    private static final String COPIES = "/api/books/" + ISBN + "/copies";

    @Autowired private MockMvc mockMvc;

    @MockitoBean private BookCopyService bookCopyService;

    @Test
    void ensureLibrarianRegistersAvailableCopy() throws Exception {
        when(bookCopyService.create(ISBN)).thenReturn(new BookCopy(ISBN, 1));

        mockMvc.perform(post(COPIES).with(librarian()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.copyId").value(ISBN + "-1"))
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void ensureReaderCannotRegisterCopy() throws Exception {
        mockMvc.perform(post(COPIES).with(reader())).andExpect(status().isForbidden());
    }

    @Test
    void ensureReaderListsCopies() throws Exception {
        when(bookCopyService.findByIsbn(ISBN)).thenReturn(List.of(new BookCopy(ISBN, 1)));

        mockMvc.perform(get(COPIES).with(reader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].isbn").value(ISBN));
    }

    @Test
    void ensureCopyOfUnknownBookIsNotFound() throws Exception {
        when(bookCopyService.create(ISBN)).thenThrow(new NotFoundException("Book not found"));

        mockMvc.perform(post(COPIES).with(librarian())).andExpect(status().isNotFound());
    }

    private static RequestPostProcessor librarian() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_LIBRARIAN"));
    }

    private static RequestPostProcessor reader() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_READER"));
    }
}
