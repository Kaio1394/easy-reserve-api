package br.com.easyreserve.features.auth.repository;

import br.com.easyreserve.features.auth.entity.PasswordResetTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetTokenEntity, UUID> {

    @Query("SELECT t FROM PasswordResetTokenEntity t JOIN FETCH t.user u JOIN FETCH u.workspace WHERE t.token = :token")
    Optional<PasswordResetTokenEntity> findByTokenWithUser(@Param("token") String token);

    @Modifying
    @Query("UPDATE PasswordResetTokenEntity t SET t.used = true WHERE t.user.id = :userId AND t.used = false")
    void invalidateAllUnusedForUser(@Param("userId") UUID userId);
}

