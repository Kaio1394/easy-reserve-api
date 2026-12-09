package br.com.easyreserve.features.reservation.service;

import br.com.easyreserve.features.reservation.entity.ReservationEntity;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.reservation.repository.ReservationRepository;
import br.com.easyreserve.features.reservation_history.entity.ReservationHistoryEntity;
import br.com.easyreserve.features.reservation_history.enums.ReservationHistoryAction;
import br.com.easyreserve.features.reservation_history.repository.ReservationHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Job periódico que verifica reservas pendentes de aprovação cujo horário de início
 * já foi atingido sem aprovação de um ADMIN/OWNER, cancelando-as automaticamente
 * para liberar o ambiente novamente.
 */
@Component
public class ReservationApprovalExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReservationApprovalExpirationScheduler.class);

    private final ReservationRepository reservationRepository;
    private final ReservationHistoryRepository reservationHistoryRepository;

    public ReservationApprovalExpirationScheduler(
            ReservationRepository reservationRepository,
            ReservationHistoryRepository reservationHistoryRepository
    ) {
        this.reservationRepository = reservationRepository;
        this.reservationHistoryRepository = reservationHistoryRepository;
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void expireUnapprovedReservations() {
        LocalDateTime now = LocalDateTime.now();
        List<ReservationEntity> expired = reservationRepository.findExpiredByStatus(
                ReservationStatus.PENDING_APPROVAL,
                now
        );

        if (expired.isEmpty()) {
            return;
        }

        for (ReservationEntity r : expired) {
            r.setStatus(ReservationStatus.CANCELLED);
            reservationRepository.save(r);

            ReservationHistoryEntity history = new ReservationHistoryEntity();
            history.setWorkspace(r.getWorkspace());
            history.setReservation(r);
            history.setEnvironment(r.getEnvironment());
            history.setKey(r.getKey());
            history.setUser(r.getUser());
            history.setAction(ReservationHistoryAction.CANCELLED);
            history.setPurpose(r.getPurpose());
            history.setStartTime(r.getStartTime());
            history.setEndTime(r.getEndTime());
            history.setStatus(ReservationStatus.CANCELLED);
            history.setNotes("Reserva cancelada automaticamente: horário de início atingido sem aprovação do administrador.");
            reservationHistoryRepository.save(history);

            log.info("Reserva {} (ambiente '{}') expirada automaticamente por falta de aprovação.",
                    r.getId(), r.getEnvironment() != null ? r.getEnvironment().getName() : "N/A");
        }
    }
}
