package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.repositories.impl;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;

public interface SpringDataLendingRepository
        extends LendingRepository, LendingRepoCustom, CrudRepository<Lending, Long> {
    @Override
    @Query("SELECT l " + "FROM Lending l " + "WHERE l.lendingNumber.lendingNumber = :lendingNumber")
    Optional<Lending> findByLendingNumber(String lendingNumber);

    @Override
    @Query("SELECT l FROM Lending l ORDER BY l.startDate")
    List<Lending> listAll();

    // http://www.h2database.com/html/commands.html

    @Override
    @Query(
            "SELECT l "
                    + "FROM Lending l "
                    + "WHERE l.isbn = :isbn "
                    + "AND l.readerNumber = :readerNumber ")
    List<Lending> listByReaderNumberAndIsbn(String readerNumber, String isbn);

    @Override
    @Query(
            "SELECT l "
                    + "FROM Lending l "
                    + "WHERE l.readerNumber = :readerNumber "
                    + "AND l.returnedDate IS NULL")
    List<Lending> listOutstandingByReaderNumber(@Param("readerNumber") String readerNumber);

    @Override
    @Query(
            "SELECT l "
                    + "FROM Lending l "
                    + "WHERE l.readerNumber = :readerNumber "
                    + "AND l.returnedDate IS NOT NULL "
                    + "AND l.returnedDate >= :since")
    List<Lending> listCompletedByReaderNumberSince(
            @Param("readerNumber") String readerNumber, @Param("since") LocalDate since);

    @Override
    @Query(
            "SELECT l "
                    + "FROM Lending l "
                    + "WHERE l.returnedDate IS NULL "
                    + "AND l.limitDate < :today "
                    + "AND l.overdueNotifiedAt IS NULL")
    List<Lending> listOverdueNotNotified(@Param("today") LocalDate today);

    @Override
    @Query(
            "SELECT AVG((l.returnedDate - l.startDate) by day) "
                    + "FROM Lending l "
                    + "WHERE l.returnedDate IS NOT NULL")
    Double getAverageDuration();
}
