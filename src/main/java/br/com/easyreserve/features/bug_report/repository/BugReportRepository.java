package br.com.easyreserve.features.bug_report.repository;

import br.com.easyreserve.features.bug_report.entity.BugReportEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BugReportRepository extends JpaRepository<BugReportEntity, UUID> {

    @Query("SELECT b FROM BugReportEntity b JOIN FETCH b.workspace JOIN FETCH b.user WHERE b.active = true ORDER BY b.createdAt DESC")
    List<BugReportEntity> findAllWithDetails();

    @Query("SELECT b FROM BugReportEntity b JOIN FETCH b.workspace JOIN FETCH b.user WHERE b.user.id = :userId AND b.active = true ORDER BY b.createdAt DESC")
    List<BugReportEntity> findByUserIdWithDetails(@Param("userId") UUID userId);

    @Query("SELECT b FROM BugReportEntity b JOIN FETCH b.workspace JOIN FETCH b.user WHERE b.id = :id")
    Optional<BugReportEntity> findByIdWithDetails(@Param("id") UUID id);
}
