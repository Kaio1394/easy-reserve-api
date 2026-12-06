package br.com.easyreserve.features.environment.dto;

public record PublicReservationSlotDto(
        String startTime,
        String endTime,
        String purpose,
        String responsibleName,
        boolean ongoingNow,
        boolean finished
) {
}
