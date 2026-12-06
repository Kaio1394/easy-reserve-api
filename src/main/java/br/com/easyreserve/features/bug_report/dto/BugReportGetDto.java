package br.com.easyreserve.features.bug_report.dto;

import br.com.easyreserve.features.bug_report.entity.BugReportEntity;

import java.time.LocalDateTime;
import java.util.UUID;

public record BugReportGetDto(
        UUID id,
        UUID workspaceId,
        String workspaceName,
        String workspaceSlug,
        UUID userId,
        String userName,
        String userEmail,
        String title,
        String category,
        String severity,
        String description,
        String pageUrl,
        String status,
        String adminNotes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static BugReportGetDto fromEntity(BugReportEntity b) {
        if (b == null) return null;
        return new BugReportGetDto(
                b.getId(),
                b.getWorkspace() != null ? b.getWorkspace().getId() : null,
                b.getWorkspace() != null ? b.getWorkspace().getName() : null,
                b.getWorkspace() != null ? b.getWorkspace().getSlug() : null,
                b.getUser() != null ? b.getUser().getId() : null,
                b.getUser() != null ? b.getUser().getName() : null,
                b.getUser() != null ? b.getUser().getEmail() : null,
                b.getTitle(),
                b.getCategory(),
                b.getSeverity(),
                b.getDescription(),
                b.getPageUrl(),
                b.getStatus(),
                b.getAdminNotes(),
                b.getCreatedAt(),
                b.getUpdatedAt()
        );
    }
}
