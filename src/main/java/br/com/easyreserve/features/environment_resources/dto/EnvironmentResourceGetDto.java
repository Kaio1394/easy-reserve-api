package br.com.easyreserve.features.environment_resources.dto;

import br.com.easyreserve.features.environment_resources.entity.EnvironmentResourceEntity;
import br.com.easyreserve.features.environment_resources.entity.ResourceEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public record EnvironmentResourceGetDto(
        UUID id,
        UUID resourceId,
        UUID workspaceId,
        UUID environmentId,
        String environmentName,
        String name,
        Integer quantity,
        Double weight,
        Boolean operational,
        Boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static EnvironmentResourceGetDto fromResource(ResourceEntity resource) {
        if (resource == null) {
            return null;
        }
        return new EnvironmentResourceGetDto(
                resource.getId(),
                resource.getId(),
                resource.getWorkspace() != null ? resource.getWorkspace().getId() : null,
                null,
                null,
                resource.getName(),
                null,
                resource.getWeight() != null ? resource.getWeight() : 1.0,
                Boolean.TRUE,
                resource.getActive(),
                resource.getCreatedAt(),
                resource.getUpdatedAt()
        );
    }

    public static EnvironmentResourceGetDto fromEntity(EnvironmentResourceEntity entity) {
        if (entity == null) {
            return null;
        }
        return new EnvironmentResourceGetDto(
                entity.getId(),
                entity.getResource() != null ? entity.getResource().getId() : null,
                entity.getWorkspace() != null ? entity.getWorkspace().getId() : null,
                entity.getEnvironment() != null ? entity.getEnvironment().getId() : null,
                entity.getEnvironment() != null ? entity.getEnvironment().getName() : null,
                entity.getName(),
                entity.getQuantity(),
                entity.getWeight(),
                entity.getOperational(),
                entity.getActive(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
