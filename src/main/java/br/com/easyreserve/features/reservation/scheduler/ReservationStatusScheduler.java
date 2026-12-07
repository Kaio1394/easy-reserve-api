package br.com.easyreserve.features.reservation.scheduler;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.features.key.entity.KeyEntity;
import br.com.easyreserve.features.key.repository.KeyRepository;
import br.com.easyreserve.features.reservation.entity.ReservationEntity;
import br.com.easyreserve.features.reservation.enums.KeyCustodyStatus;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.reservation.repository.ReservationRepository;
import br.com.easyreserve.features.reservation_history.enums.ReservationHistoryAction;
import br.com.easyreserve.features.reservation_history.service.ReservationHistoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class ReservationStatusScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReservationStatusScheduler.class);

    private final ReservationRepository reservationRepository;
    private final KeyRepository keyRepository;
    private final ReservationHistoryService reservationHistoryService;
    private final EmailService emailService;

    public ReservationStatusScheduler(ReservationRepository reservationRepository,
                                     KeyRepository keyRepository,
                                     ReservationHistoryService reservationHistoryService,
                                     EmailService emailService) {
        this.reservationRepository = reservationRepository;
        this.keyRepository = keyRepository;
        this.reservationHistoryService = reservationHistoryService;
        this.emailService = emailService;
    }

    @Transactional
    @Scheduled(initialDelay = 10000, fixedRate = 60000)
    public void checkAndSyncReservationsAndKeys() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime reminderThreshold = now.plusMinutes(30);

        // 1. Busca todas as reservas
        List<ReservationEntity> allReservations = reservationRepository.findAllWithDetails();

        // 2. Conclui automaticamente reservas expiradas (ou marca OVERDUE no modo Portaria) e dispara lembrete 30 min antes
        for (ReservationEntity resv : allReservations) {
            if (!Boolean.TRUE.equals(resv.getActive()) || resv.getStatus() != ReservationStatus.ACTIVE) {
                continue;
            }

            boolean receptionMode = resv.getWorkspace() != null && resv.getWorkspace().isReceptionMode();
            LocalDateTime effectiveEnd = resv.getEndTime() != null
                    ? resv.getEndTime()
                    : (resv.getStartTime() != null ? resv.getStartTime().plusHours(1) : now);

            if (receptionMode) {
                // No modo Portaria, se a chave foi retirada e passou 15 min do término sem devolução física -> OVERDUE
                if (resv.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                        && now.isAfter(effectiveEnd.plusMinutes(15))) {
                    resv.setKeyCustodyStatus(KeyCustodyStatus.OVERDUE);
                    if (!Boolean.TRUE.equals(resv.getOverdueNotified())) {
                        resv.setOverdueNotified(Boolean.TRUE);
                        if (resv.getUser() != null && resv.getUser().getEmail() != null && !resv.getUser().getEmail().isBlank()) {
                            emailService.sendOverdueKeyAlert(
                                    resv.getUser().getEmail(),
                                    resv.getUser().getName(),
                                    resv.getWorkspace().getName(),
                                    resv.getEnvironment() != null ? resv.getEnvironment().getName() : null,
                                    resv.getKey() != null ? resv.getKey().getCode() : null,
                                    resv.getStartTime(),
                                    effectiveEnd
                            );
                        }
                    }
                    reservationRepository.save(resv);
                    log.warn("Chave atrasada detectada para reserva {} (usuário: {})",
                            resv.getId(), resv.getUser() != null ? resv.getUser().getName() : "—");
                    continue;
                }

                // Se já está atrasada ou ainda em posse física do usuário, NÃO conclui automaticamente
                if (resv.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE
                        || resv.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP) {
                    continue;
                }

                // Se era PENDING_PICKUP (usuário não retirou a chave) e o horário terminou -> encerra como no-show
                if (now.isAfter(effectiveEnd)) {
                    resv.setStatus(ReservationStatus.COMPLETED);
                    if (resv.getEndTime() == null) {
                        resv.setEndTime(effectiveEnd);
                    }
                    resv.setReminderSent(Boolean.TRUE);
                    reservationRepository.save(resv);

                    String keyInfo = resv.getKey() != null ? " — chave " + resv.getKey().getCode() : "";
                    reservationHistoryService.recordHistory(
                            resv,
                            ReservationHistoryAction.COMPLETED,
                            "Reserva encerrada automaticamente sem retirada física da chave na portaria" + keyInfo,
                            false
                    );
                    continue;
                }
            } else if (now.isAfter(effectiveEnd)) {
                resv.setStatus(ReservationStatus.COMPLETED);
                if (resv.getEndTime() == null) {
                    resv.setEndTime(effectiveEnd);
                }
                resv.setReminderSent(Boolean.TRUE);
                reservationRepository.save(resv);

                String keyInfo = resv.getKey() != null ? " — chave " + resv.getKey().getCode() : "";
                reservationHistoryService.recordHistory(
                        resv,
                        ReservationHistoryAction.COMPLETED,
                        "Reserva encerrada automaticamente pelo término do horário" + keyInfo,
                        false
                );

                log.info("Reserva {} encerrada automaticamente por término de horário ({})",
                        resv.getId(), effectiveEnd);
                continue;
            }

            // Envia lembrete automático quando faltarem 30 minutos ou menos para o início
            if (!Boolean.TRUE.equals(resv.getReminderSent())
                    && resv.getStartTime() != null
                    && resv.getStartTime().isAfter(now)
                    && !resv.getStartTime().isAfter(reminderThreshold)) {
                resv.setReminderSent(Boolean.TRUE);
                reservationRepository.save(resv);

                if (resv.getUser() != null && resv.getUser().getEmail() != null && !resv.getUser().getEmail().isBlank()) {
                    emailService.sendReservationReminder(
                            resv.getUser().getEmail(),
                            resv.getUser().getName(),
                            resv.getWorkspace() != null ? resv.getWorkspace().getName() : null,
                            resv.getEnvironment() != null ? resv.getEnvironment().getName() : null,
                            resv.getKey() != null ? resv.getKey().getCode() : null,
                            resv.getStartTime(),
                            resv.getEndTime(),
                            resv.getPurpose()
                    );
                    log.info("Lembrete de 30 min disparado para reserva {} ({})",
                            resv.getId(), resv.getUser().getEmail());
                }
            }
        }

        // 3. Recalcula e sincroniza o status de cada chave com base no modo do workspace (Automático vs Portaria)
        List<KeyEntity> allKeys = keyRepository.findAllWithDetails();
        for (KeyEntity key : allKeys) {
            if (!Boolean.TRUE.equals(key.getActive())) continue;

            boolean receptionMode = key.getEnvironment() != null
                    && key.getEnvironment().getWorkspace() != null
                    && key.getEnvironment().getWorkspace().isReceptionMode();

            boolean inUseNow;
            if (receptionMode) {
                inUseNow = allReservations.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getActive())
                                && r.getStatus() == ReservationStatus.ACTIVE
                                && r.getKey() != null
                                && r.getKey().getId().equals(key.getId()))
                        .anyMatch(r -> r.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                                || r.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE);
            } else {
                inUseNow = allReservations.stream()
                        .filter(r -> Boolean.TRUE.equals(r.getActive())
                                && r.getStatus() == ReservationStatus.ACTIVE
                                && r.getKey() != null
                                && r.getKey().getId().equals(key.getId()))
                        .anyMatch(r -> {
                            LocalDateTime start = r.getStartTime() != null ? r.getStartTime() : now;
                            LocalDateTime end = r.getEndTime() != null ? r.getEndTime() : start.plusHours(1);
                            return !now.isBefore(start) && now.isBefore(end);
                        });
            }

            boolean expectedAvailable = !inUseNow;
            if (expectedAvailable != Boolean.TRUE.equals(key.getAvailable())) {
                key.setAvailable(expectedAvailable);
                keyRepository.save(key);
                log.info("Chave {} ({}) sincronizada para available={}",
                        key.getCode(), key.getId(), expectedAvailable);
            }
        }
    }
}
