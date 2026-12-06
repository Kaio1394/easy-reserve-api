package br.com.easyreserve.features.admin.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record AdminWorkspaceSummaryDto(
        UUID id,
        String name,
        String slug,
        Boolean active,
        LocalDateTime createdAt,
        long userCount,
        long activeUserCount,
        long environmentCount,
        long keyCount,
        long resourceCount,
        long activeReservations,
        long totalReservations,
        long openBugs
) {
}
