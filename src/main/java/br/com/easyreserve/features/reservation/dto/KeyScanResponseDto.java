package br.com.easyreserve.features.reservation.dto;

import java.util.List;
import java.util.UUID;

public record KeyScanResponseDto(
        UUID keyId,
        String keyCode,
        UUID environmentId,
        String environmentName,
        Boolean keyAvailable,
        String keyControlMode,
        Boolean requirePickupPin,
        ReservationGetDto activeCustodyReservation,
        List<ReservationGetDto> pendingPickupReservations
) {
}
