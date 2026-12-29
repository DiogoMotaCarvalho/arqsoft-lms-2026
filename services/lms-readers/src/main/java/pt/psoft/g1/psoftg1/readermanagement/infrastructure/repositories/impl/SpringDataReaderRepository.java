package pt.psoft.g1.psoftg1.readermanagement.infrastructure.repositories.impl;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;

public interface SpringDataReaderRepository
        extends ReaderRepository, ReaderDetailsRepoCustom, JpaRepository<ReaderDetails, Long> {

    @Override
    @Query("SELECT r FROM ReaderDetails r WHERE r.readerNumber.readerNumber = :readerNumber")
    Optional<ReaderDetails> findByReaderNumber(@Param("readerNumber") String readerNumber);

    @Override
    @Query("SELECT r FROM ReaderDetails r WHERE r.phoneNumber.phoneNumber = :phoneNumber")
    List<ReaderDetails> findByPhoneNumber(@Param("phoneNumber") String phoneNumber);

    @Override
    @Query("SELECT r FROM ReaderDetails r WHERE r.userId = :userId")
    Optional<ReaderDetails> findByUserId(@Param("userId") String userId);

    @Override
    @Query(
            "SELECT r FROM ReaderDetails r WHERE LOWER(r.fullName.name) LIKE LOWER(CONCAT('%',"
                    + " :name, '%')) ORDER BY r.fullName.name")
    List<ReaderDetails> findByFullNameLike(@Param("name") String name);

    @Override
    @Query("SELECT DISTINCT r FROM ReaderDetails r JOIN r.interestGenreIds g WHERE g = :genreId")
    List<ReaderDetails> findByInterestGenreId(@Param("genreId") String genreId);
}
