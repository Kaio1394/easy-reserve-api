package br.com.easyreserve.features.reservation.service;

import br.com.easyreserve.common.service.BaseService;
import br.com.easyreserve.features.reservation.dto.KeyPickupRequestDto;
import br.com.easyreserve.features.reservation.dto.KeyScanResponseDto;
import br.com.easyreserve.features.reservation.dto.ReservationBatchCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationBatchResponseDto;
import br.com.easyreserve.features.reservation.dto.ReservationCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationDeleteDto;
import br.com.easyreserve.features.reservation.dto.ReservationGetDto;
import br.com.easyreserve.features.reservation.dto.ReservationUpdateDto;

import java.util.UUID;

public interface ReservationService extends BaseService<ReservationCreateDto, ReservationUpdateDto, ReservationGetDto, ReservationDeleteDto> {
    ReservationBatchResponseDto addBatch(ReservationBatchCreateDto dto);
    ReservationGetDto confirmKeyPickup(UUID reservationId, KeyPickupRequestDto dto);
    ReservationGetDto confirmKeyReturn(UUID reservationId);
    KeyScanResponseDto scanKey(UUID keyId);
    ReservationGetDto approve(UUID reservationId);
    ReservationGetDto reject(UUID reservationId, String reason);
}
