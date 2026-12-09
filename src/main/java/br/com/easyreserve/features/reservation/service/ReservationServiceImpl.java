package br.com.easyreserve.features.reservation.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.environment.entity.EnvironmentEntity;
import br.com.easyreserve.features.environment.repository.EnvironmentRepository;
import br.com.easyreserve.features.key.entity.KeyEntity;
import br.com.easyreserve.features.key.repository.KeyRepository;
import br.com.easyreserve.features.reservation.dto.KeyPickupRequestDto;
import br.com.easyreserve.features.reservation.dto.KeyScanResponseDto;
import br.com.easyreserve.features.reservation.dto.ReservationBatchCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationBatchResponseDto;
import br.com.easyreserve.features.reservation.dto.ReservationCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationDeleteDto;
import br.com.easyreserve.features.reservation.dto.ReservationGetDto;
import br.com.easyreserve.features.reservation.dto.ReservationUpdateDto;
import br.com.easyreserve.features.reservation.entity.ReservationEntity;
import br.com.easyreserve.features.reservation.enums.KeyCustodyStatus;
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

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ReservationServiceImpl implements ReservationService {

    private static final SecureRandom PIN_RANDOM = new SecureRandom();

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

        List<ReservationEntity> activeEnvReservations = reservationRepository.findByEnvironmentIdAndStatusIn(
                environment.getId(),
                List.of(ReservationStatus.ACTIVE, ReservationStatus.PENDING_APPROVAL));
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

        boolean receptionMode = workspace.isReceptionMode();
        boolean isOngoingNow = !now.isBefore(newStart) && now.isBefore(newEnd);
        boolean needsApproval = Boolean.TRUE.equals(environment.getRequiresApproval())
                && user.getRole() != Role.ADMIN
                && user.getRole() != Role.OWNER;
        String generatedPin = null;

        ReservationEntity entity = dto.toEntity(workspace, environment, key, user);
        // Persiste explicitamente newStart e newEnd consistentes (evita endTime nulo e dupla leitura de LocalDateTime.now())
        entity.setStartTime(newStart);
        entity.setEndTime(newEnd);
        if (needsApproval) {
            entity.setStatus(ReservationStatus.PENDING_APPROVAL);
        }

        if (receptionMode) {
            entity.setKeyCustodyStatus(KeyCustodyStatus.PENDING_PICKUP);
            generatedPin = String.valueOf(1000 + PIN_RANDOM.nextInt(9000));
            entity.setPickupPin(generatedPin);
            // No modo Portaria, a chave só fica EM USO quando o porteiro confirma a retirada física
            boolean physicallyOut = activeEnvReservations.stream()
                    .filter(r -> r.getKey() != null && r.getKey().getId().equals(key.getId()))
                    .anyMatch(r -> r.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                            || r.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE);
            key.setAvailable(!physicallyOut);
            keyRepository.save(key);
        } else {
            entity.setKeyCustodyStatus(KeyCustodyStatus.AUTOMATIC);
            // A chave passa para o status EM USO (available = false) SOMENTE se a reserva
            // está aprovada/ativa e ocorrendo neste momento exato
            if (!needsApproval && isOngoingNow) {
                key.setAvailable(Boolean.FALSE);
                keyRepository.save(key);
            } else {
                boolean otherOngoingNow = activeEnvReservations.stream()
                        .filter(r -> r.getStatus() == ReservationStatus.ACTIVE)
                        .filter(r -> r.getKey() != null && r.getKey().getId().equals(key.getId()))
                        .anyMatch(r -> {
                            LocalDateTime start = r.getStartTime() != null ? r.getStartTime() : now;
                            LocalDateTime end = r.getEndTime() != null ? r.getEndTime() : start.plusHours(1);
                            return !now.isBefore(start) && now.isBefore(end);
                        });
                key.setAvailable(!otherOngoingNow);
                keyRepository.save(key);
            }
        }

        // Se a reserva começa agora ou em menos de 30 minutos, evita enviar lembrete duplicado logo após a confirmação
        if (isOngoingNow || !newStart.isAfter(now.plusMinutes(30))) {
            entity.setReminderSent(Boolean.TRUE);
        }
        entity = reservationRepository.save(entity);

        String historyNotes;
        if (receptionMode) {
            historyNotes = "Reserva confirmada (Modo Portaria) — aguardando retirada física da chave " + key.getCode() + " no balcão";
        } else {
            historyNotes = isOngoingNow
                    ? "Reserva confirmada — chave " + key.getCode() + " retirada (EM USO no momento)"
                    : "Reserva agendada — chave " + key.getCode()
                            + " permanece DISPONÍVEL na portaria até o horário agendado";
        }

        reservationHistoryService.recordHistory(
                entity,
                ReservationHistoryAction.CREATED,
                historyNotes,
                false);

        String pinForEmail = (receptionMode && Boolean.TRUE.equals(workspace.getRequirePickupPin()))
                ? generatedPin
                : null;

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
                !receptionMode && isOngoingNow,
                pinForEmail);

        return ReservationGetDto.fromEntity(entity, true);
    }

    @Transactional
    @Override
    public ReservationBatchResponseDto addBatch(ReservationBatchCreateDto dto) {
        SecurityUtils.assertSameWorkspace(dto.workspaceId());

        WorkspaceEntity workspace = workspaceRepository.findById(dto.workspaceId())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        EnvironmentEntity environment = environmentRepository.findByIdForUpdate(dto.environmentId())
                .orElseThrow(() -> new RuntimeException("Ambiente não encontrado"));

        if (!Boolean.TRUE.equals(environment.getActive())) {
            throw new RuntimeException("O ambiente selecionado está inativo e não pode ser reservado");
        }
        SecurityUtils.assertSameWorkspace(environment.getWorkspace().getId());
        if (!environment.getWorkspace().getId().equals(workspace.getId())) {
            throw new AccessDeniedException("O ambiente selecionado não pertence ao workspace informado");
        }

        if (dto.endDate().isBefore(dto.startDate())) {
            throw new RuntimeException("A data final deve ser igual ou posterior à data inicial");
        }
        if (ChronoUnit.DAYS.between(dto.startDate(), dto.endDate()) > 366) {
            throw new RuntimeException("O período máximo para agendamento em lote é de 1 ano (366 dias)");
        }
        if (!dto.endTime().isAfter(dto.startTime())) {
            throw new RuntimeException("O horário de término deve ser posterior ao horário de início");
        }

        Set<Integer> allowedDays = new LinkedHashSet<>();
        for (Integer day : dto.daysOfWeek()) {
            if (day != null && day >= 1 && day <= 7) {
                allowedDays.add(day);
            }
        }
        if (allowedDays.isEmpty()) {
            throw new RuntimeException("Selecione ao menos um dia da semana válido (1 a 7)");
        }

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

        List<LocalDate> candidateDates = new ArrayList<>();
        for (LocalDate d = dto.startDate(); !d.isAfter(dto.endDate()); d = d.plusDays(1)) {
            if (allowedDays.contains(d.getDayOfWeek().getValue())) {
                candidateDates.add(d);
            }
        }
        if (candidateDates.isEmpty()) {
            throw new RuntimeException("Nenhuma data no período informado corresponde aos dias da semana selecionados");
        }
        if (candidateDates.size() > 260) {
            throw new RuntimeException("O limite máximo por lote é de 260 reservas (reduza o período ou os dias selecionados)");
        }

        List<ReservationEntity> activeEnvReservations = new ArrayList<>(
                reservationRepository.findActiveByEnvironmentId(environment.getId(), ReservationStatus.ACTIVE)
        );
        boolean skipConflicts = dto.skipConflicts() == null || Boolean.TRUE.equals(dto.skipConflicts());
        boolean receptionMode = workspace.isReceptionMode();
        boolean requirePin = Boolean.TRUE.equals(workspace.getRequirePickupPin());
        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");

        List<ReservationEntity> toSave = new ArrayList<>();
        List<String> skippedDates = new ArrayList<>();

        for (LocalDate date : candidateDates) {
            LocalDateTime slotStart = LocalDateTime.of(date, dto.startTime());
            LocalDateTime slotEnd = LocalDateTime.of(date, dto.endTime());

            ReservationEntity conflict = activeEnvReservations.stream()
                    .filter(existing -> hasTimeOverlap(slotStart, slotEnd, existing.getStartTime(), existing.getEndTime()))
                    .findFirst()
                    .orElse(null);

            if (conflict != null) {
                String who = conflict.getUser() != null ? conflict.getUser().getName() : "outro usuário";
                String reason = date.format(dateFmt) + " (já reservado por " + who + ")";
                if (!skipConflicts) {
                    throw new RuntimeException("Conflito em " + reason + " no horário "
                            + dto.startTime().format(timeFmt) + " às " + dto.endTime().format(timeFmt)
                            + ". Ative 'Pular datas com conflito' ou escolha outro horário.");
                }
                skippedDates.add(reason);
                continue;
            }

            boolean isOngoingNow = !now.isBefore(slotStart) && now.isBefore(slotEnd);
            ReservationEntity entity = new ReservationEntity();
            entity.setWorkspace(workspace);
            entity.setEnvironment(environment);
            entity.setKey(key);
            entity.setUser(user);
            entity.setStartTime(slotStart);
            entity.setEndTime(slotEnd);
            entity.setPurpose(dto.purpose());
            entity.setStatus(ReservationStatus.ACTIVE);
            entity.setActive(Boolean.TRUE);
            if (receptionMode) {
                entity.setKeyCustodyStatus(KeyCustodyStatus.PENDING_PICKUP);
                entity.setPickupPin(String.valueOf(1000 + PIN_RANDOM.nextInt(9000)));
            } else {
                entity.setKeyCustodyStatus(KeyCustodyStatus.AUTOMATIC);
            }
            if (isOngoingNow || !slotStart.isAfter(now.plusMinutes(30))) {
                entity.setReminderSent(Boolean.TRUE);
            }
            toSave.add(entity);
            activeEnvReservations.add(entity);
        }

        if (toSave.isEmpty()) {
            throw new RuntimeException("Todas as " + candidateDates.size()
                    + " datas selecionadas já possuem conflito de horário para o ambiente \"" + environment.getName() + "\".");
        }

        List<ReservationEntity> saved = reservationRepository.saveAll(toSave);

        String batchLabel = "Reserva criada em lote (" + dto.startDate().format(dateFmt)
                + " a " + dto.endDate().format(dateFmt) + ") — chave " + key.getCode();
        for (ReservationEntity r : saved) {
            reservationHistoryService.recordHistory(r, ReservationHistoryAction.CREATED, batchLabel, false);
        }

        syncKeyAvailabilityAtNow(key, null);

        if (saved.size() == 1) {
            ReservationEntity only = saved.get(0);
            boolean isOngoingNow = !now.isBefore(only.getStartTime()) && now.isBefore(only.getEndTime());
            String pinForEmail = (receptionMode && requirePin) ? only.getPickupPin() : null;
            emailService.sendReservationConfirmation(
                    only.getId(),
                    user.getEmail(),
                    user.getName(),
                    workspace.getName(),
                    environment.getName(),
                    key.getCode(),
                    only.getStartTime(),
                    only.getEndTime(),
                    only.getPurpose(),
                    !receptionMode && isOngoingNow,
                    pinForEmail
            );
        } else {
            String daysSummary = formatDaysOfWeekPtBr(allowedDays);
            emailService.sendBatchReservationConfirmation(
                    user.getEmail(),
                    user.getName(),
                    workspace.getName(),
                    environment.getName(),
                    key.getCode(),
                    dto.startDate(),
                    dto.endDate(),
                    dto.startTime(),
                    dto.endTime(),
                    daysSummary,
                    dto.purpose(),
                    saved.size(),
                    skippedDates,
                    receptionMode && requirePin
            );
        }

        List<ReservationGetDto> createdDtos = saved.stream()
                .map(r -> ReservationGetDto.fromEntity(r, true))
                .toList();

        return new ReservationBatchResponseDto(
                candidateDates.size(),
                saved.size(),
                skippedDates.size(),
                skippedDates,
                createdDtos
        );
    }

    private String formatDaysOfWeekPtBr(Set<Integer> days) {
        String[] names = { "", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom" };
        return days.stream()
                .sorted()
                .map(d -> names[d])
                .reduce((a, b) -> a + ", " + b)
                .orElse("—");
    }

    @Transactional(readOnly = true)
    @Override
    public List<ReservationGetDto> findAll() {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.getCurrentWorkspaceId();
        UserEntity current = SecurityUtils.getCurrentUser().orElse(null);
        boolean isManager = current != null
                && (current.getRole() == Role.OWNER || current.getRole() == Role.ADMIN);
        List<ReservationEntity> reservations = wsId != null
                ? reservationRepository.findByWorkspaceId(wsId)
                : reservationRepository.findAllWithDetails();
        return reservations.stream()
                .filter(r -> Boolean.TRUE.equals(r.getActive()))
                .map(r -> {
                    boolean isOwnReservation = current != null
                            && r.getUser() != null
                            && current.getId().equals(r.getUser().getId());
                    boolean exposePin = isManager || isOwnReservation;
                    return ReservationGetDto.fromEntity(r, exposePin);
                })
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
            UserEntity currentActor = SecurityUtils.getCurrentUser().orElse(null);
            boolean receptionMode = entity.getWorkspace() != null && entity.getWorkspace().isReceptionMode();
            boolean isCommon = currentActor != null && currentActor.getRole() == Role.COMMON;
            boolean keyPhysicallyWithUser = entity.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                    || entity.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE;

            if (receptionMode && isCommon) {
                if (dto.status() == ReservationStatus.COMPLETED) {
                    throw new AccessDeniedException(
                            "A devolução da chave deve ser confirmada presencialmente na portaria."
                    );
                }
                if (dto.status() == ReservationStatus.CANCELLED && keyPhysicallyWithUser) {
                    throw new AccessDeniedException(
                            "A chave já foi retirada. Devolva-a presencialmente na portaria para encerrar esta reserva."
                    );
                }
            }

            entity.setStatus(dto.status());
            if (dto.status() == ReservationStatus.COMPLETED || dto.status() == ReservationStatus.CANCELLED) {
                if (entity.getEndTime() == null) {
                    entity.setEndTime(LocalDateTime.now());
                }
                if (dto.status() == ReservationStatus.COMPLETED && receptionMode && keyPhysicallyWithUser) {
                    entity.setKeyCustodyStatus(KeyCustodyStatus.RETURNED);
                    entity.setReturnedAt(LocalDateTime.now());
                    entity.setReturnedBy(currentActor);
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

    @Transactional
    @Override
    public ReservationGetDto confirmKeyPickup(UUID reservationId, KeyPickupRequestDto dto) {
        ReservationEntity entity = reservationRepository.findByIdWithDetails(reservationId)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));

        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());
        UserEntity operator = SecurityUtils.requireCurrentUser();
        boolean isCommonSelfPickup = operator.getRole() == Role.COMMON;
        if (!isCommonSelfPickup
                && operator.getRole() != Role.PORTARIA
                && operator.getRole() != Role.ADMIN
                && operator.getRole() != Role.OWNER) {
            throw new AccessDeniedException("Você não tem permissão para confirmar retirada de chave.");
        }

        if (isCommonSelfPickup) {
            if (entity.getUser() == null || !entity.getUser().getId().equals(operator.getId())) {
                throw new AccessDeniedException("Você só pode retirar a chave das suas próprias reservas.");
            }
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime start = entity.getStartTime() != null ? entity.getStartTime() : now;
            LocalDateTime end = entity.getEndTime() != null ? entity.getEndTime() : start.plusHours(1);
            if (now.isBefore(start.minusMinutes(30))) {
                throw new RuntimeException(
                        "A retirada da chave só é liberada a partir de 30 minutos antes do início da reserva ("
                                + start.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + ")."
                );
            }
            if (!now.isBefore(end)) {
                throw new RuntimeException("O horário desta reserva já foi encerrado.");
            }
        }

        environmentRepository.findByIdForUpdate(entity.getEnvironment().getId());

        if (entity.getStatus() != ReservationStatus.ACTIVE || !Boolean.TRUE.equals(entity.getActive())) {
            throw new RuntimeException("Esta reserva não está mais ativa e não permite retirada de chave.");
        }
        if (entity.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP || entity.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE) {
            throw new RuntimeException("A chave desta reserva já foi entregue ao usuário.");
        }
        if (entity.getKeyCustodyStatus() == KeyCustodyStatus.RETURNED) {
            throw new RuntimeException("A chave desta reserva já foi devolvida.");
        }

        WorkspaceEntity workspace = entity.getWorkspace();
        if (Boolean.TRUE.equals(workspace.getRequirePickupPin())
                && entity.getPickupPin() != null
                && !entity.getPickupPin().isBlank()) {
            String providedPin = dto != null && dto.pin() != null ? dto.pin().trim() : "";
            if (!entity.getPickupPin().equals(providedPin)) {
                throw new RuntimeException("PIN de retirada inválido. Solicite o código de 4 dígitos ao responsável pela reserva.");
            }
        }

        KeyEntity key = entity.getKey();
        // Verifica se a chave física ainda não está em posse de outro usuário
        List<ReservationEntity> sameKeyActive = reservationRepository.findActiveByKeyId(key.getId(), ReservationStatus.ACTIVE);
        for (ReservationEntity other : sameKeyActive) {
            if (!other.getId().equals(entity.getId())
                    && (other.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                        || other.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE)) {
                throw new RuntimeException(
                        "A chave \"" + key.getCode() + "\" ainda consta fisicamente com "
                                + (other.getUser() != null ? other.getUser().getName() : "outro usuário")
                                + ". Confirme a devolução anterior antes de entregar novamente."
                );
            }
        }

        UserEntity managedOperator = userRepository.findById(operator.getId()).orElse(operator);
        entity.setKeyCustodyStatus(KeyCustodyStatus.PICKED_UP);
        entity.setPickedUpAt(LocalDateTime.now());
        entity.setPickedUpBy(managedOperator);
        entity = reservationRepository.save(entity);

        key.setAvailable(Boolean.FALSE);
        keyRepository.save(key);

        String notes = isCommonSelfPickup
                ? "Retirada de chave confirmada via QR Code pelo próprio usuário (" + managedOperator.getName() + ") — chave " + key.getCode()
                : "Retirada física confirmada na portaria — chave " + key.getCode()
                        + " entregue a " + (entity.getUser() != null ? entity.getUser().getName() : "usuário")
                        + " por " + managedOperator.getName();
        reservationHistoryService.recordHistory(entity, ReservationHistoryAction.UPDATED, notes, false);

        boolean exposePin = operator.getRole() != Role.PORTARIA;
        return ReservationGetDto.fromEntity(entity, exposePin);
    }

    @Transactional
    @Override
    public ReservationGetDto confirmKeyReturn(UUID reservationId) {
        ReservationEntity entity = reservationRepository.findByIdWithDetails(reservationId)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));

        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());
        UserEntity operator = SecurityUtils.requireCurrentUser();
        if (operator.getRole() != Role.PORTARIA && operator.getRole() != Role.ADMIN && operator.getRole() != Role.OWNER) {
            throw new AccessDeniedException("Apenas a Portaria, Administradores ou Proprietário podem confirmar devolução de chave.");
        }

        environmentRepository.findByIdForUpdate(entity.getEnvironment().getId());

        if (entity.getKeyCustodyStatus() == KeyCustodyStatus.RETURNED) {
            throw new RuntimeException("A devolução desta chave já foi registrada.");
        }

        UserEntity managedOperator = userRepository.findById(operator.getId()).orElse(operator);
        entity.setKeyCustodyStatus(KeyCustodyStatus.RETURNED);
        entity.setReturnedAt(LocalDateTime.now());
        entity.setReturnedBy(managedOperator);
        entity.setStatus(ReservationStatus.COMPLETED);
        entity = reservationRepository.save(entity);

        KeyEntity key = entity.getKey();
        syncKeyAvailabilityAtNow(key, entity.getId());

        String notes = "Devolução física confirmada na portaria — chave " + key.getCode()
                + " recebida de " + (entity.getUser() != null ? entity.getUser().getName() : "usuário")
                + " por " + managedOperator.getName();
        reservationHistoryService.recordHistory(entity, ReservationHistoryAction.COMPLETED, notes, false);

        boolean exposePin = operator.getRole() != Role.PORTARIA;
        return ReservationGetDto.fromEntity(entity, exposePin);
    }

    @Transactional(readOnly = true)
    @Override
    public KeyScanResponseDto scanKey(UUID keyId) {
        KeyEntity key = keyRepository.findByIdWithWorkspace(keyId)
                .orElseThrow(() -> new RuntimeException("Chave não encontrada"));
        WorkspaceEntity ws = key.getEnvironment().getWorkspace();
        SecurityUtils.assertSameWorkspace(ws.getId());

        UserEntity current = SecurityUtils.getCurrentUser().orElse(null);
        boolean isCommon = current != null && current.getRole() == Role.COMMON;
        boolean exposePin = current == null || current.getRole() != Role.PORTARIA;

        List<ReservationEntity> activeForKey = reservationRepository.findActiveByKeyId(key.getId(), ReservationStatus.ACTIVE);

        ReservationGetDto activeCustody = activeForKey.stream()
                .filter(r -> r.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                        || r.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE)
                .filter(r -> !isCommon || (r.getUser() != null && current.getId().equals(r.getUser().getId())))
                .findFirst()
                .map(r -> ReservationGetDto.fromEntity(r, exposePin))
                .orElse(null);

        List<ReservationGetDto> pendingPickup = activeForKey.stream()
                .filter(r -> r.getKeyCustodyStatus() == KeyCustodyStatus.PENDING_PICKUP
                        || r.getKeyCustodyStatus() == KeyCustodyStatus.AUTOMATIC)
                .filter(r -> !isCommon || (r.getUser() != null && current.getId().equals(r.getUser().getId())))
                .sorted(Comparator.comparing(r -> r.getStartTime() != null ? r.getStartTime() : LocalDateTime.now()))
                .map(r -> ReservationGetDto.fromEntity(r, exposePin))
                .toList();

        return new KeyScanResponseDto(
                key.getId(),
                key.getCode(),
                key.getEnvironment().getId(),
                key.getEnvironment().getName(),
                key.getAvailable(),
                ws.getKeyControlMode() != null ? ws.getKeyControlMode() : "AUTOMATIC",
                Boolean.TRUE.equals(ws.getRequirePickupPin()),
                activeCustody,
                pendingPickup
        );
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
        boolean receptionMode = key.getEnvironment() != null
                && key.getEnvironment().getWorkspace() != null
                && key.getEnvironment().getWorkspace().isReceptionMode();

        List<ReservationEntity> activeEnvReservations = reservationRepository.findActiveByEnvironmentId(
                key.getEnvironment().getId(),
                ReservationStatus.ACTIVE);

        boolean inUseNow;
        if (receptionMode) {
            inUseNow = activeEnvReservations.stream()
                    .filter(r -> (ignoreReservationId == null || !r.getId().equals(ignoreReservationId))
                            && r.getKey() != null
                            && r.getKey().getId().equals(key.getId()))
                    .anyMatch(r -> r.getKeyCustodyStatus() == KeyCustodyStatus.PICKED_UP
                            || r.getKeyCustodyStatus() == KeyCustodyStatus.OVERDUE);
        } else {
            inUseNow = activeEnvReservations.stream()
                    .filter(r -> (ignoreReservationId == null || !r.getId().equals(ignoreReservationId))
                            && r.getKey() != null
                            && r.getKey().getId().equals(key.getId()))
                    .anyMatch(r -> {
                        LocalDateTime start = r.getStartTime() != null ? r.getStartTime() : now;
                        LocalDateTime end = r.getEndTime() != null ? r.getEndTime() : start.plusHours(1);
                        return !now.isBefore(start) && now.isBefore(end);
                    });
        }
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

    @Transactional
    @Override
    public ReservationGetDto approve(UUID reservationId) {
        UserEntity currentUser = SecurityUtils.requireCurrentUser();
        if (currentUser.getRole() != Role.ADMIN && currentUser.getRole() != Role.OWNER) {
            throw new AccessDeniedException("Apenas administradores (ADMIN) ou proprietários (OWNER) podem aprovar reservas.");
        }

        ReservationEntity entity = reservationRepository.findByIdWithDetails(reservationId)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));
        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());

        if (!Boolean.TRUE.equals(entity.getActive()) || entity.getStatus() != ReservationStatus.PENDING_APPROVAL) {
            throw new RuntimeException("Esta reserva não está aguardando aprovação.");
        }

        entity.setStatus(ReservationStatus.ACTIVE);
        entity = reservationRepository.save(entity);

        LocalDateTime now = LocalDateTime.now();
        boolean receptionMode = entity.getWorkspace().isReceptionMode();
        boolean isOngoingNow = entity.getStartTime() != null
                && !now.isBefore(entity.getStartTime())
                && (entity.getEndTime() == null || now.isBefore(entity.getEndTime()));

        if (!receptionMode && isOngoingNow && entity.getKey() != null) {
            KeyEntity key = entity.getKey();
            key.setAvailable(Boolean.FALSE);
            keyRepository.save(key);
        }

        reservationHistoryService.recordHistory(
                entity,
                ReservationHistoryAction.UPDATED,
                "Reserva aprovada por " + currentUser.getName(),
                false
        );

        return ReservationGetDto.fromEntity(entity);
    }

    @Transactional
    @Override
    public ReservationGetDto reject(UUID reservationId, String reason) {
        UserEntity currentUser = SecurityUtils.requireCurrentUser();
        if (currentUser.getRole() != Role.ADMIN && currentUser.getRole() != Role.OWNER) {
            throw new AccessDeniedException("Apenas administradores (ADMIN) ou proprietários (OWNER) podem recusar reservas.");
        }

        ReservationEntity entity = reservationRepository.findByIdWithDetails(reservationId)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));
        SecurityUtils.assertSameWorkspace(entity.getWorkspace().getId());

        if (!Boolean.TRUE.equals(entity.getActive()) || entity.getStatus() != ReservationStatus.PENDING_APPROVAL) {
            throw new RuntimeException("Esta reserva não está aguardando aprovação.");
        }

        entity.setStatus(ReservationStatus.CANCELLED);
        entity = reservationRepository.save(entity);

        String note = "Reserva recusada por " + currentUser.getName()
                + (reason != null && !reason.isBlank() ? ": " + reason.trim() : "");
        reservationHistoryService.recordHistory(entity, ReservationHistoryAction.CANCELLED, note, false);

        return ReservationGetDto.fromEntity(entity);
    }
}
