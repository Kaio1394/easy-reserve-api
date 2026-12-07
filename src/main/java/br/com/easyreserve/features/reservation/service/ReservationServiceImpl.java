package br.com.easyreserve.features.reservation.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.environment.entity.EnvironmentEntity;
import br.com.easyreserve.features.environment.repository.EnvironmentRepository;
import br.com.easyreserve.features.key.entity.KeyEntity;
import br.com.easyreserve.features.key.repository.KeyRepository;
import br.com.easyreserve.features.reservation.dto.ReservationCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationDeleteDto;
import br.com.easyreserve.features.reservation.dto.ReservationGetDto;
import br.com.easyreserve.features.reservation.dto.ReservationUpdateDto;
import br.com.easyreserve.features.reservation.entity.ReservationEntity;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.reservation.repository.ReservationRepository;
import br.com.easyreserve.features.reservation_history.enums.ReservationHistoryAction;
import br.com.easyreserve.features.reservation_history.service.ReservationHistoryService;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.repository.UserRepository;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class ReservationServiceImpl implements ReservationService {

    private final ReservationRepository reservationRepository;
    private final WorkspaceRepository workspaceRepository;
    private final EnvironmentRepository environmentRepository;
    private final KeyRepository keyRepository;
    private final UserRepository userRepository;
    private final ReservationHistoryService reservationHistoryService;
    private final EmailService emailService;

    public ReservationServiceImpl(ReservationRepository reservationRepository,
            WorkspaceRepository workspaceRepository,
            EnvironmentRepository environmentRepository,
            KeyRepository keyRepository,
            UserRepository userRepository,
            ReservationHistoryService reservationHistoryService,
            EmailService emailService) {
        this.reservationRepository = reservationRepository;
        this.workspaceRepository = workspaceRepository;
        this.environmentRepository = environmentRepository;
        this.keyRepository = keyRepository;
        this.userRepository = userRepository;
        this.reservationHistoryService = reservationHistoryService;
        this.emailService = emailService;
    }

    @Transactional
    @Override
    public ReservationGetDto add(ReservationCreateDto dto) {
        SecurityUtils.assertSameWorkspace(dto.workspaceId());

        WorkspaceEntity workspace = workspaceRepository.findById(dto.workspaceId())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        // Lock pessimista no ambiente para impedir reservas simultâneas sobrepostas (race condition)
        EnvironmentEntity environment = environmentRepository.findByIdForUpdate(dto.environmentId())
                .orElseThrow(() -> new RuntimeException("Ambiente não encontrado"));

        if (!Boolean.TRUE.equals(environment.getActive())) {
            throw new RuntimeException("O ambiente selecionado está inativo e não pode ser reservado");
        }

        SecurityUtils.assertSameWorkspace(environment.getWorkspace().getId());
        if (!environment.getWorkspace().getId().equals(workspace.getId())) {
            throw new AccessDeniedException("O ambiente selecionado não pertence ao workspace informado");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime newStart = dto.startTime() != null ? dto.startTime() : now;
        LocalDateTime newEnd = dto.endTime() != null ? dto.endTime() : newStart.plusHours(1);

        if (!newEnd.isAfter(newStart)) {
            throw new RuntimeException("O horário de término deve ser posterior ao horário de início da reserva");
        }

        List<ReservationEntity> activeEnvReservations = reservationRepository.findActiveByEnvironmentId(
                environment.getId(),
                ReservationStatus.ACTIVE);
        assertNoOverlap(environment.getName(), activeEnvReservations, newStart, newEnd, null);

        KeyEntity key = keyRepository.findById(dto.keyId())
                .orElseThrow(() -> new RuntimeException("Chave não encontrada"));

        if (!Boolean.TRUE.equals(key.getActive())) {
            throw new RuntimeException("A chave selecionada está inativa e não pode ser utilizada em reservas");
        }

        if (!key.getEnvironment().getId().equals(environment.getId())) {
            throw new RuntimeException("A chave selecionada não pertence ao ambiente informado");
        }

        UserEntity currentAuthUser = SecurityUtils.getCurrentUser().orElse(null);
        UserEntity user;
        if (currentAuthUser != null && currentAuthUser.getRole() == Role.COMMON) {
            if (dto.userId() != null && !dto.userId().equals(currentAuthUser.getId())) {
                throw new AccessDeniedException("Usuários comuns só podem realizar reservas para si mesmos");
            }
            user = userRepository.findByIdWithWorkspace(currentAuthUser.getId())
                    .orElse(currentAuthUser);
        } else if (dto.userId() != null) {
            user = userRepository.findByIdWithWorkspace(dto.userId())
                    .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));
            SecurityUtils.assertSameWorkspace(user.getWorkspace().getId());
        } else if (currentAuthUser != null) {
            user = currentAuthUser;
        } else {
            throw new RuntimeException("Usuário responsável pela reserva não identificado");
        }

        // A chave passa para o status EM USO (available = false) SOMENTE se a reserva
        // está ocorrendo neste momento exato
        boolean isOngoingNow = !now.isBefore(newStart) && now.isBefore(newEnd);
        if (isOngoingNow) {
            key.setAvailable(Boolean.FALSE);
            keyRepository.save(key);
        } else {
            // Se a reserva é para outro horário (ex: futuro), a chave só estará EM USO se
            // houver outra reserva ocorrendo agora
            boolean otherOngoingNow = activeEnvReservations.stream()
                    .filter(r -> r.getKey() != null && r.getKey().getId().equals(key.getId()))
                    .anyMatch(r -> {
                        LocalDateTime start = r.getStartTime() != null ? r.getStartTime() : now;
                        LocalDateTime end = r.getEndTime() != null ? r.getEndTime() : start.plusHours(1);
                        return !now.isBefore(start) && now.isBefore(end);
                    });
            key.setAvailable(!otherOngoingNow);
            keyRepository.save(key);
        }

        ReservationEntity entity = dto.toEntity(workspace, environment, key, user);
        // Persiste explicitamente newStart e newEnd consistentes (evita endTime nulo e dupla leitura de LocalDateTime.now())
        entity.setStartTime(newStart);
        entity.setEndTime(newEnd);
        // Se a reserva começa agora ou em menos de 30 minutos, evita enviar lembrete duplicado logo após a confirmação
        if (isOngoingNow || !newStart.isAfter(now.plusMinutes(30))) {
            entity.setReminderSent(Boolean.TRUE);
        }
        entity = reservationRepository.save(entity);

        String historyNotes = isOngoingNow
                ? "Reserva confirmada — chave " + key.getCode() + " retirada (EM USO no momento)"
                : "Reserva agendada — chave " + key.getCode()
                        + " permanece DISPONÍVEL na portaria até o horário agendado";

        reservationHistoryService.recordHistory(
                entity,
                ReservationHistoryAction.CREATED,
                historyNotes,
                false);

        emailService.sendReservationConfirmation(
                entity.getId(),
                user.getEmail(),
                user.getName(),
                workspace.getName(),
                environment.getName(),
                key.getCode(),
                entity.getStartTime(),
                entity.getEndTime(),
                entity.getPurpose(),
                isOngoingNow);

        return ReservationGetDto.fromEntity(entity);
    }

    @Transactional(readOnly = true)
    @Override
    public List<ReservationGetDto> findAll() {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.getCurrentWorkspaceId();
        List<ReservationEntity> reservations = wsId != null
                ? reservationRepository.findByWorkspaceId(wsId)
                : reservationRepository.findAllWithDetails();
        return reservations.stream()
                .filter(r -> Boolean.TRUE.equals(r.getActive()))
                .map(ReservationGetDto::fromEntity)
                .toList();
    }

    @Transactional
    @Override
    public ReservationGetDto update(ReservationUpdateDto dto) {
        ReservationEntity entity = reservationRepository.findByIdWithDetails(dto.id())
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));

        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());
        assertCanManageReservation(entity);

        // Lock pessimista no ambiente para evitar conflitos concorrentes em atualizações de horário/reativação
        if (entity.getEnvironment() != null) {
            environmentRepository.findByIdForUpdate(entity.getEnvironment().getId());
        }

        boolean scheduleChanged = dto.startTime() != null || dto.endTime() != null;
        ReservationStatus previousStatus = entity.getStatus();

        if (dto.purpose() != null) {
            entity.setPurpose(dto.purpose());
        }
        if (dto.startTime() != null) {
            entity.setStartTime(dto.startTime());
        }
        if (dto.endTime() != null) {
            entity.setEndTime(dto.endTime());
        }

        ReservationHistoryAction historyAction = ReservationHistoryAction.UPDATED;
        String historyNotes = "Dados da reserva atualizados";
        boolean sendCancellationEmail = false;
        boolean statusChanged = dto.status() != null && dto.status() != previousStatus;

        KeyEntity key = entity.getKey();

        if (statusChanged) {
            entity.setStatus(dto.status());
            if (dto.status() == ReservationStatus.COMPLETED || dto.status() == ReservationStatus.CANCELLED) {
                if (entity.getEndTime() == null) {
                    entity.setEndTime(LocalDateTime.now());
                }

                if (dto.status() == ReservationStatus.COMPLETED) {
                    historyAction = ReservationHistoryAction.COMPLETED;
                    historyNotes = "Reserva encerrada — chave " + key.getCode() + " devolvida à portaria";
                } else {
                    historyAction = ReservationHistoryAction.CANCELLED;
                    historyNotes = "Reserva cancelada — chave " + key.getCode() + " liberada";
                    sendCancellationEmail = true;
                }
            } else if (dto.status() == ReservationStatus.ACTIVE) {
                if (!Boolean.TRUE.equals(entity.getEnvironment().getActive())) {
                    throw new RuntimeException("O ambiente vinculado está inativo e a reserva não pode ser reativada");
                }
                if (key == null || !Boolean.TRUE.equals(key.getActive())) {
                    throw new RuntimeException("A chave vinculada está inativa e a reserva não pode ser reativada");
                }
                historyAction = ReservationHistoryAction.UPDATED;
                historyNotes = "Reserva reativada — chave " + key.getCode() + " verificada";
            }
        }

        if (dto.active() != null) {
            entity.setActive(dto.active());
        }

        // Sempre revalida horários e conflitos se a reserva estiver ACTIVE após as alterações
        if (entity.getStatus() == ReservationStatus.ACTIVE && Boolean.TRUE.equals(entity.getActive())
                && (scheduleChanged || statusChanged)) {
            LocalDateTime checkStart = entity.getStartTime() != null ? entity.getStartTime() : LocalDateTime.now();
            LocalDateTime checkEnd = entity.getEndTime() != null ? entity.getEndTime() : checkStart.plusHours(1);
            if (!checkEnd.isAfter(checkStart)) {
                throw new RuntimeException("O horário de término deve ser posterior ao horário de início da reserva");
            }
            entity.setStartTime(checkStart);
            entity.setEndTime(checkEnd);

            List<ReservationEntity> activeEnvReservations = reservationRepository.findActiveByEnvironmentId(
                    entity.getEnvironment().getId(),
                    ReservationStatus.ACTIVE);
            assertNoOverlap(entity.getEnvironment().getName(), activeEnvReservations, checkStart, checkEnd, entity.getId());
        }

        entity = reservationRepository.save(entity);

        if (key != null && (statusChanged || scheduleChanged || dto.active() != null)) {
            java.util.UUID ignoreId = (entity.getStatus() != ReservationStatus.ACTIVE || !Boolean.TRUE.equals(entity.getActive()))
                    ? entity.getId()
                    : null;
            syncKeyAvailabilityAtNow(key, ignoreId);
        }

        reservationHistoryService.recordHistory(entity, historyAction, historyNotes, false);

        if (sendCancellationEmail && entity.getUser() != null) {
            emailService.sendReservationCancellation(
                    entity.getId(),
                    entity.getUser().getEmail(),
                    entity.getUser().getName(),
                    entity.getWorkspace() != null ? entity.getWorkspace().getName() : null,
                    entity.getEnvironment() != null ? entity.getEnvironment().getName() : null,
                    entity.getKey() != null ? entity.getKey().getCode() : null,
                    entity.getStartTime(),
                    entity.getEndTime(),
                    entity.getPurpose());
        }

        return ReservationGetDto.fromEntity(entity);
    }

    @Transactional
    @Override
    public void delete(ReservationDeleteDto dto) {
        ReservationEntity entity = reservationRepository.findByIdWithDetails(dto.id())
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));

        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());
        assertCanManageReservation(entity);

        boolean wasActive = entity.getStatus() == ReservationStatus.ACTIVE;
        java.util.UUID deletedId = entity.getId();
        String userEmail = entity.getUser() != null ? entity.getUser().getEmail() : null;
        String userName = entity.getUser() != null ? entity.getUser().getName() : null;
        String workspaceName = entity.getWorkspace() != null ? entity.getWorkspace().getName() : null;
        String environmentName = entity.getEnvironment() != null ? entity.getEnvironment().getName() : null;
        String keyCode = entity.getKey() != null ? entity.getKey().getCode() : "";
        LocalDateTime startTime = entity.getStartTime();
        LocalDateTime endTime = entity.getEndTime();
        String purpose = entity.getPurpose();

        // Se a reserva estava ativa ao ser excluída, recalcula a disponibilidade da
        // chave para o momento atual
        if (entity.getKey() != null) {
            syncKeyAvailabilityAtNow(entity.getKey(), dto.id());
        }

        reservationHistoryService.recordHistory(
                entity,
                ReservationHistoryAction.DELETED,
                "Reserva excluída — chave " + keyCode + " liberada",
                true);

        reservationRepository.delete(entity);

        if (wasActive && userEmail != null && !userEmail.isBlank()) {
            emailService.sendReservationCancellation(
                    deletedId,
                    userEmail,
                    userName,
                    workspaceName,
                    environmentName,
                    keyCode,
                    startTime,
                    endTime,
                    purpose);
        }
    }

    private void assertCanManageReservation(ReservationEntity reservation) {
        UserEntity current = SecurityUtils.getCurrentUser().orElse(null);
        if (current != null && current.getRole() == Role.COMMON) {
            if (reservation.getUser() == null || !reservation.getUser().getId().equals(current.getId())) {
                throw new AccessDeniedException(
                        "Você só tem permissão para alterar ou cancelar suas próprias reservas");
            }
        }
    }

    private void syncKeyAvailabilityAtNow(KeyEntity key, java.util.UUID ignoreReservationId) {
        if (key == null || key.getId() == null)
            return;
        LocalDateTime now = LocalDateTime.now();
        List<ReservationEntity> activeEnvReservations = reservationRepository.findActiveByEnvironmentId(
                key.getEnvironment().getId(),
                ReservationStatus.ACTIVE);
        boolean inUseNow = activeEnvReservations.stream()
                .filter(r -> (ignoreReservationId == null || !r.getId().equals(ignoreReservationId))
                        && r.getKey() != null
                        && r.getKey().getId().equals(key.getId()))
                .anyMatch(r -> {
                    LocalDateTime start = r.getStartTime() != null ? r.getStartTime() : now;
                    LocalDateTime end = r.getEndTime() != null ? r.getEndTime() : start.plusHours(1);
                    return !now.isBefore(start) && now.isBefore(end);
                });
        key.setAvailable(!inUseNow);
        keyRepository.save(key);
    }

    private void assertNoOverlap(
            String environmentName,
            List<ReservationEntity> activeEnvReservations,
            LocalDateTime candidateStart,
            LocalDateTime candidateEnd,
            java.util.UUID ignoreReservationId) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        for (ReservationEntity existing : activeEnvReservations) {
            if (ignoreReservationId != null && ignoreReservationId.equals(existing.getId())) {
                continue;
            }
            if (hasTimeOverlap(candidateStart, candidateEnd, existing.getStartTime(), existing.getEndTime())) {
                String periodStr = existing.getStartTime().format(fmt) + " às " +
                        (existing.getEndTime() != null ? existing.getEndTime().format(fmt) : "em aberto");
                throw new RuntimeException(
                        "O ambiente \"" + environmentName + "\" já está reservado neste horário ("
                                + periodStr + ") por " + existing.getUser().getName()
                                + ". Não é permitido reservar o mesmo ambiente no mesmo horário.");
            }
        }
    }

    private boolean hasTimeOverlap(
            LocalDateTime start1,
            LocalDateTime end1,
            LocalDateTime start2,
            LocalDateTime end2) {
        LocalDateTime effectiveStart1 = start1 != null ? start1 : LocalDateTime.now();
        LocalDateTime effectiveEnd1 = end1 != null ? end1 : effectiveStart1.plusHours(1);
        LocalDateTime effectiveStart2 = start2 != null ? start2 : LocalDateTime.now();
        LocalDateTime effectiveEnd2 = end2 != null ? end2 : effectiveStart2.plusHours(1);

        return effectiveStart1.isBefore(effectiveEnd2) && effectiveStart2.isBefore(effectiveEnd1);
    }
}
