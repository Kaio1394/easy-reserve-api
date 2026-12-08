package br.com.easyreserve.features.admin.dto;

import java.util.List;

public record AdminOverviewDto(
        long totalWorkspaces,
        long activeWorkspaces,
        long inactiveWorkspaces,
        long totalUsers,
        long activeUsers,
        long ownersCount,
        long adminsCount,
        long commonUsersCount,
        long totalEnvironments,
        long totalKeys,
        long totalResources,
        long totalReservations,
        long activeReservations,
        long completedReservations,
        long cancelledReservations,
        long reservationsLast7Days,
        long reservationsLast30Days,
        long totalBugReports,
        long openBugReports,
        long inProgressBugReports,
        long resolvedBugReports,
        long pendingApprovalsCount,
        List<AdminWorkspaceSummaryDto> workspaces
) {
}
