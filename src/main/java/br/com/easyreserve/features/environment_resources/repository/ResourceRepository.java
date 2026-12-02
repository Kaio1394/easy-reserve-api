package br.com.easyreserve.features.environment_resources.repository;

import br.com.easyreserve.features.environment_resources.entity.ResourceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResourceRepository extends JpaRepository<ResourceEntity, UUID> {

    @Query("SELECT r FROM ResourceEntity r JOIN FETCH r.workspace WHERE r.active = true")
    List<ResourceEntity> findAllActiveWithWorkspace();

    @Query("SELECT r FROM ResourceEntity r JOIN FETCH r.workspace WHERE r.workspace.id = :workspaceId AND r.active = true ORDER BY r.name ASC")
    List<ResourceEntity> findByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT r FROM ResourceEntity r JOIN FETCH r.workspace WHERE r.id = :id")
    Optional<ResourceEntity> findByIdWithWorkspace(@Param("id") UUID id);

    @Query("SELECT r FROM ResourceEntity r JOIN FETCH r.workspace WHERE r.workspace.id = :workspaceId AND LOWER(TRIM(r.name)) = LOWER(TRIM(:name)) AND r.active = true")
    Optional<ResourceEntity> findActiveByWorkspaceIdAndName(
            @Param("workspaceId") UUID workspaceId,
            @Param("name") String name
    );

    @Query("SELECT r FROM ResourceEntity r JOIN FETCH r.workspace WHERE r.workspace.id = :workspaceId AND LOWER(TRIM(r.name)) = LOWER(TRIM(:name)) ORDER BY r.active DESC, r.updatedAt DESC")
    List<ResourceEntity> findAllByWorkspaceIdAndName(
            @Param("workspaceId") UUID workspaceId,
            @Param("name") String name
    );
}

