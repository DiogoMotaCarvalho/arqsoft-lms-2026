package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.repositories.impl;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;

public interface SpringDataBookCopyRepository
        extends BookCopyRepository, JpaRepository<BookCopy, Long> {

    @Override
    @Query("SELECT c FROM BookCopy c WHERE c.copyId = :copyId")
    Optional<BookCopy> findByCopyId(@Param("copyId") String copyId);

    @Override
    @Query("SELECT c FROM BookCopy c WHERE c.isbn.isbn = :isbn ORDER BY c.pk")
    List<BookCopy> findByIsbn(@Param("isbn") String isbn);

    @Override
    @Query("SELECT COUNT(c) FROM BookCopy c WHERE c.isbn.isbn = :isbn")
    int countByIsbn(@Param("isbn") String isbn);
}
