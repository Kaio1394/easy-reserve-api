package br.com.easyreserve.features.reservation.dto;

import java.util.List;

public record ReservationBatchResponseDto(
        int totalRequested,
        int totalCreated,
        int totalSkipped,
        List<String> skippedDates,
        List<ReservationGetDto> createdReservations
) {
}
