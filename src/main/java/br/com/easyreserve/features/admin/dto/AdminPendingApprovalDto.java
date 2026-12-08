package br.com.easyreserve.features.admin.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record AdminPendingApprovalDto(
        UUID userId,
        String userName,
        String username,
        String email,
        String phone,
        String cpf,
        String role,
        String userApprovalStatus,
        UUID workspaceId,
        String workspaceName,
        String workspaceSlug,
        String workspaceApprovalStatus,
        LocalDateTime requestedAt
) {
}
