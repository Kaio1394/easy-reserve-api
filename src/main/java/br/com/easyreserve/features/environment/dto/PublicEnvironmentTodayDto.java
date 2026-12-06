package br.com.easyreserve.features.environment.dto;

import java.util.List;
import java.util.UUID;

public record PublicEnvironmentTodayDto(
        UUID environmentId,
        String environmentName,
        String description,
        Integer capacity,
        String workspaceName,
        String date,
        String currentTime,
        boolean occupiedNow,
        String currentStatusLabel,
        String nextStatusDetail,
        List<String> operationalResources,
        List<PublicReservationSlotDto> todayReservations
) {
}
