package br.com.easyreserve.features.admin.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.features.admin.dto.AdminOverviewDto;
import br.com.easyreserve.features.admin.dto.AdminPendingApprovalDto;
import br.com.easyreserve.features.admin.dto.AdminWorkspaceSummaryDto;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.dto.BugReportUpdateDto;
import br.com.easyreserve.features.bug_report.entity.BugReportEntity;
import br.com.easyreserve.features.bug_report.repository.BugReportRepository;
import br.com.easyreserve.features.bug_report.service.BugReportService;
import br.com.easyreserve.features.environment.entity.EnvironmentEntity;
import br.com.easyreserve.features.environment.repository.EnvironmentRepository;
import br.com.easyreserve.features.environment_resources.entity.ResourceEntity;
import br.com.easyreserve.features.environment_resources.repository.ResourceRepository;
import br.com.easyreserve.features.key.entity.KeyEntity;
import br.com.easyreserve.features.key.repository.KeyRepository;
import br.com.easyreserve.features.reservation.entity.ReservationEntity;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.reservation.repository.ReservationRepository;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.repository.UserRepository;
import br.com.easyreserve.features.workspace.dto.WorkspaceKeySettingsDto;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AdminServiceImpl implements AdminService {

    private static final String SYSTEM_ADMIN_SLUG = "lksystem-admin";

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final EnvironmentRepository environmentRepository;
    private final KeyRepository keyRepository;
    private final ResourceRepository resourceRepository;
    private final ReservationRepository reservationRepository;
    private final BugReportRepository bugReportRepository;
    private final BugReportService bugReportService;
    private final EmailService emailService;

    public AdminServiceImpl(WorkspaceRepository workspaceRepository,
                            UserRepository userRepository,
                            EnvironmentRepository environmentRepository,
                            KeyRepository keyRepository,
                            ResourceRepository resourceRepository,
                            ReservationRepository reservationRepository,
                            BugReportRepository bugReportRepository,
                            BugReportService bugReportService,
                            EmailService emailService) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.environmentRepository = environmentRepository;
        this.keyRepository = keyRepository;
        this.resourceRepository = resourceRepository;
        this.reservationRepository = reservationRepository;
        this.bugReportRepository = bugReportRepository;
        this.bugReportService = bugReportService;
        this.emailService = emailService;
    }

    @Transactional(readOnly = true)
    @Override
    public AdminOverviewDto getOverview() {
        List<WorkspaceEntity> allWorkspaces = workspaceRepository.findAll()
                .stream()
                .filter(w -> !SYSTEM_ADMIN_SLUG.equalsIgnoreCase(w.getSlug()))
                .toList();

        List<UserEntity> allUsers = userRepository.findAllWithWorkspace()
                .stream()
                .filter(u -> u.getRole() != Role.SUPER_ADMIN)
                .toList();

        List<EnvironmentEntity> activeEnvironments = environmentRepository.findAllWithWorkspace()
                .stream()
                .filter(e -> Boolean.TRUE.equals(e.getActive()))
                .toList();

        List<KeyEntity> activeKeys = keyRepository.findAllWithDetails();
        List<ResourceEntity> activeResources = resourceRepository.findAllActiveWithWorkspace();

        List<ReservationEntity> allReservations = reservationRepository.findAllWithDetails()
                .stream()
                .filter(r -> Boolean.TRUE.equals(r.getActive()))
                .toList();

        List<BugReportEntity> allBugs = bugReportRepository.findAllWithDetails();

        Map<UUID, List<UserEntity>> usersByWs = allUsers.stream()
                .filter(u -> u.getWorkspace() != null)
                .collect(Collectors.groupingBy(u -> u.getWorkspace().getId()));

        Map<UUID, Long> envsByWs = activeEnvironments.stream()
                .filter(e -> e.getWorkspace() != null)
                .collect(Collectors.groupingBy(e -> e.getWorkspace().getId(), Collectors.counting()));

        Map<UUID, Long> keysByWs = activeKeys.stream()
                .filter(k -> k.getEnvironment() != null && k.getEnvironment().getWorkspace() != null)
                .collect(Collectors.groupingBy(k -> k.getEnvironment().getWorkspace().getId(), Collectors.counting()));

        Map<UUID, Long> resourcesByWs = activeResources.stream()
                .filter(r -> r.getWorkspace() != null)
                .collect(Collectors.groupingBy(r -> r.getWorkspace().getId(), Collectors.counting()));

        Map<UUID, List<ReservationEntity>> reservationsByWs = allReservations.stream()
                .filter(r -> r.getWorkspace() != null)
                .collect(Collectors.groupingBy(r -> r.getWorkspace().getId()));

        Map<UUID, List<BugReportEntity>> bugsByWs = allBugs.stream()
                .filter(b -> b.getWorkspace() != null)
                .collect(Collectors.groupingBy(b -> b.getWorkspace().getId()));

        List<AdminWorkspaceSummaryDto> workspaceSummaries = allWorkspaces.stream()
                .map(ws -> buildWorkspaceSummary(
                        ws,
                        usersByWs.getOrDefault(ws.getId(), List.of()),
                        envsByWs.getOrDefault(ws.getId(), 0L),
                        keysByWs.getOrDefault(ws.getId(), 0L),
                        resourcesByWs.getOrDefault(ws.getId(), 0L),
                        reservationsByWs.getOrDefault(ws.getId(), List.of()),
                        bugsByWs.getOrDefault(ws.getId(), List.of())
                ))
                .sorted(Comparator.comparingLong(AdminWorkspaceSummaryDto::totalReservations).reversed()
                        .thenComparing(AdminWorkspaceSummaryDto::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime sevenDaysAgo = now.minusDays(7);
        LocalDateTime thirtyDaysAgo = now.minusDays(30);

        long activeWorkspaces = allWorkspaces.stream().filter(w -> Boolean.TRUE.equals(w.getActive())).count();
        long inactiveWorkspaces = allWorkspaces.size() - activeWorkspaces;

        long activeUsers = allUsers.stream().filter(u -> Boolean.TRUE.equals(u.getActive())).count();
        long ownersCount = allUsers.stream().filter(u -> u.getRole() == Role.OWNER).count();
        long adminsCount = allUsers.stream().filter(u -> u.getRole() == Role.ADMIN).count();
        long commonUsersCount = allUsers.stream().filter(u -> u.getRole() == Role.COMMON).count();

        long activeReservations = allReservations.stream().filter(r -> r.getStatus() == ReservationStatus.ACTIVE).count();
        long completedReservations = allReservations.stream().filter(r -> r.getStatus() == ReservationStatus.COMPLETED).count();
        long cancelledReservations = allReservations.stream().filter(r -> r.getStatus() == ReservationStatus.CANCELLED).count();
        long reservationsLast7Days = allReservations.stream()
                .filter(r -> r.getCreatedAt() != null && !r.getCreatedAt().isBefore(sevenDaysAgo))
                .count();
        long reservationsLast30Days = allReservations.stream()
                .filter(r -> r.getCreatedAt() != null && !r.getCreatedAt().isBefore(thirtyDaysAgo))
                .count();

        long openBugs = allBugs.stream().filter(b -> "OPEN".equalsIgnoreCase(b.getStatus())).count();
        long inProgressBugs = allBugs.stream().filter(b -> "IN_PROGRESS".equalsIgnoreCase(b.getStatus())).count();
        long resolvedBugs = allBugs.stream().filter(b -> "RESOLVED".equalsIgnoreCase(b.getStatus())).count();
        long pendingApprovalsCount = allUsers.stream()
                .filter(u -> "PENDING".equalsIgnoreCase(u.getApprovalStatus())
                        || (u.getWorkspace() != null && "PENDING".equalsIgnoreCase(u.getWorkspace().getApprovalStatus())))
                .count();

        return new AdminOverviewDto(
                allWorkspaces.size(),
                activeWorkspaces,
                inactiveWorkspaces,
                allUsers.size(),
                activeUsers,
                ownersCount,
                adminsCount,
                commonUsersCount,
                activeEnvironments.size(),
                activeKeys.size(),
                activeResources.size(),
                allReservations.size(),
                activeReservations,
                completedReservations,
                cancelledReservations,
                reservationsLast7Days,
                reservationsLast30Days,
                allBugs.size(),
                openBugs,
                inProgressBugs,
                resolvedBugs,
                pendingApprovalsCount,
                workspaceSummaries
        );
    }

    @Transactional(readOnly = true)
    @Override
    public List<UserGetDto> findAllUsers() {
        return userRepository.findAllWithWorkspace()
                .stream()
                .sorted(Comparator
                        .comparing((UserEntity u) -> u.getWorkspace() != null ? u.getWorkspace().getName() : "", String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(u -> u.getRole() != null ? u.getRole().name() : "")
                        .thenComparing(u -> u.getName() != null ? u.getName() : "", String.CASE_INSENSITIVE_ORDER))
                .map(UserGetDto::fromEntity)
                .toList();
    }

    @Transactional
    @Override
    public AdminWorkspaceSummaryDto updateWorkspaceStatus(UUID workspaceId, boolean active) {
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        if (SYSTEM_ADMIN_SLUG.equalsIgnoreCase(workspace.getSlug()) && !active) {
            throw new IllegalArgumentException("Não é possível desativar o workspace administrativo da plataforma.");
        }

        workspace.setActive(active);
        if (active && "PENDING".equalsIgnoreCase(workspace.getApprovalStatus())) {
            workspace.setApprovalStatus("APPROVED");
            List<UserEntity> pendingWsUsers = userRepository.findAllWithWorkspace().stream()
                    .filter(u -> u.getWorkspace() != null
                            && workspaceId.equals(u.getWorkspace().getId())
                            && "PENDING".equalsIgnoreCase(u.getApprovalStatus()))
                    .toList();
            for (UserEntity u : pendingWsUsers) {
                u.setActive(Boolean.TRUE);
                u.setApprovalStatus("APPROVED");
                userRepository.save(u);
                emailService.sendAccountApprovedEmail(u.getEmail(), u.getName(), u.getUsername(), workspace.getName());
            }
        }
        workspace = workspaceRepository.save(workspace);

        return loadSingleWorkspaceSummary(workspace);
    }

    @Transactional
    @Override
    public AdminWorkspaceSummaryDto updateWorkspaceKeySettings(UUID workspaceId, WorkspaceKeySettingsDto dto) {
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        if (dto.keyControlMode() != null && !dto.keyControlMode().isBlank()) {
            String normalized = dto.keyControlMode().trim().toUpperCase();
            if (!"AUTOMATIC".equals(normalized) && !"RECEPTION".equals(normalized)) {
                throw new IllegalArgumentException("Modo inválido. Use AUTOMATIC ou RECEPTION.");
            }
            workspace.setKeyControlMode(normalized);
        }
        if (dto.requirePickupPin() != null) {
            workspace.setRequirePickupPin(dto.requirePickupPin());
        }

        workspace = workspaceRepository.save(workspace);
        return loadSingleWorkspaceSummary(workspace);
    }

    private AdminWorkspaceSummaryDto loadSingleWorkspaceSummary(WorkspaceEntity workspace) {
        UUID workspaceId = workspace.getId();
        List<UserEntity> wsUsers = userRepository.findAllWithWorkspace().stream()
                .filter(u -> u.getWorkspace() != null && workspaceId.equals(u.getWorkspace().getId()) && u.getRole() != Role.SUPER_ADMIN)
                .toList();
        long envCount = environmentRepository.findByWorkspaceId(workspaceId).size();
        long keyCount = keyRepository.findByWorkspaceId(workspaceId).size();
        long resourceCount = resourceRepository.findByWorkspaceId(workspaceId).size();
        List<ReservationEntity> wsReservations = reservationRepository.findByWorkspaceId(workspaceId);
        List<BugReportEntity> wsBugs = bugReportRepository.findAllWithDetails().stream()
                .filter(b -> b.getWorkspace() != null && workspaceId.equals(b.getWorkspace().getId()))
                .toList();

        return buildWorkspaceSummary(workspace, wsUsers, envCount, keyCount, resourceCount, wsReservations, wsBugs);
    }

    @Transactional
    @Override
    public UserGetDto updateUserStatus(UUID userId, boolean active) {
        UserEntity user = userRepository.findByIdWithWorkspace(userId)
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        if (user.getRole() == Role.SUPER_ADMIN && !active) {
            throw new IllegalArgumentException("Não é possível desativar uma conta de Administrador Global.");
        }

        boolean wasPending = "PENDING".equalsIgnoreCase(user.getApprovalStatus());
        user.setActive(active);
        if (active && wasPending) {
            user.setApprovalStatus("APPROVED");
            WorkspaceEntity ws = user.getWorkspace();
            if (ws != null && !Boolean.TRUE.equals(ws.getActive()) && "PENDING".equalsIgnoreCase(ws.getApprovalStatus())) {
                ws.setActive(Boolean.TRUE);
                ws.setApprovalStatus("APPROVED");
                workspaceRepository.save(ws);
            }
            emailService.sendAccountApprovedEmail(
                    user.getEmail(),
                    user.getName(),
                    user.getUsername(),
                    ws != null ? ws.getName() : "—"
            );
        }
        user = userRepository.save(user);
        return UserGetDto.fromEntity(user);
    }

    @Transactional(readOnly = true)
    @Override
    public List<AdminPendingApprovalDto> findPendingApprovals() {
        return userRepository.findAllWithWorkspace().stream()
                .filter(u -> u.getRole() != Role.SUPER_ADMIN)
                .filter(u -> "PENDING".equalsIgnoreCase(u.getApprovalStatus())
                        || (u.getWorkspace() != null && "PENDING".equalsIgnoreCase(u.getWorkspace().getApprovalStatus())))
                .sorted(Comparator.comparing(UserEntity::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(u -> new AdminPendingApprovalDto(
                        u.getId(),
                        u.getName(),
                        u.getUsername(),
                        u.getEmail(),
                        u.getPhone(),
                        u.getCpf(),
                        u.getRole() != null ? u.getRole().name() : "OWNER",
                        u.getApprovalStatus(),
                        u.getWorkspace() != null ? u.getWorkspace().getId() : null,
                        u.getWorkspace() != null ? u.getWorkspace().getName() : null,
                        u.getWorkspace() != null ? u.getWorkspace().getSlug() : null,
                        u.getWorkspace() != null ? u.getWorkspace().getApprovalStatus() : null,
                        u.getCreatedAt()
                ))
                .toList();
    }

    @Transactional
    @Override
    public UserGetDto approveUserRegistration(UUID userId) {
        UserEntity user = userRepository.findByIdWithWorkspace(userId)
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        user.setActive(Boolean.TRUE);
        user.setApprovalStatus("APPROVED");

        WorkspaceEntity ws = user.getWorkspace();
        if (ws != null) {
            if (!Boolean.TRUE.equals(ws.getActive()) || "PENDING".equalsIgnoreCase(ws.getApprovalStatus())) {
                ws.setActive(Boolean.TRUE);
                ws.setApprovalStatus("APPROVED");
                workspaceRepository.save(ws);
            }
        }

        user = userRepository.save(user);

        emailService.sendAccountApprovedEmail(
                user.getEmail(),
                user.getName(),
                user.getUsername(),
                ws != null ? ws.getName() : "—"
        );

        return UserGetDto.fromEntity(user);
    }

    @Transactional
    @Override
    public UserGetDto rejectUserRegistration(UUID userId) {
        UserEntity user = userRepository.findByIdWithWorkspace(userId)
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        if (user.getRole() == Role.SUPER_ADMIN) {
            throw new IllegalArgumentException("Não é possível recusar uma conta de Administrador Global.");
        }

        user.setActive(Boolean.FALSE);
        user.setApprovalStatus("REJECTED");

        WorkspaceEntity ws = user.getWorkspace();
        if (ws != null && "PENDING".equalsIgnoreCase(ws.getApprovalStatus())) {
            ws.setActive(Boolean.FALSE);
            ws.setApprovalStatus("REJECTED");
            workspaceRepository.save(ws);
        }

        user = userRepository.save(user);
        return UserGetDto.fromEntity(user);
    }

    @Transactional(readOnly = true)
    @Override
    public List<BugReportGetDto> findAllBugReports() {
        return bugReportService.findAll();
    }

    @Transactional
    @Override
    public BugReportGetDto updateBugReport(UUID bugId, BugReportUpdateDto dto) {
        return bugReportService.update(bugId, dto);
    }

    @Transactional(readOnly = true)
    @Override
    public void resendBugReportEmail(UUID bugId) {
        BugReportEntity entity = bugReportRepository.findByIdWithDetails(bugId)
                .orElseThrow(() -> new RuntimeException("Reporte de bug não encontrado"));
        emailService.sendBugReportEmail(
                entity.getId(),
                entity.getUser() != null ? entity.getUser().getName() : null,
                entity.getUser() != null ? entity.getUser().getEmail() : null,
                entity.getWorkspace() != null ? entity.getWorkspace().getName() : null,
                entity.getWorkspace() != null ? entity.getWorkspace().getSlug() : null,
                entity.getTitle(),
                entity.getCategory(),
                entity.getSeverity(),
                entity.getDescription(),
                entity.getPageUrl()
        );
    }

    private AdminWorkspaceSummaryDto buildWorkspaceSummary(
            WorkspaceEntity ws,
            List<UserEntity> wsUsers,
            long envCount,
            long keyCount,
            long resourceCount,
            List<ReservationEntity> wsReservations,
            List<BugReportEntity> wsBugs
    ) {
        long activeUserCount = wsUsers.stream().filter(u -> Boolean.TRUE.equals(u.getActive())).count();
        long activeResCount = wsReservations.stream().filter(r -> r.getStatus() == ReservationStatus.ACTIVE).count();
        long openBugsCount = wsBugs.stream()
                .filter(b -> !"RESOLVED".equalsIgnoreCase(b.getStatus()))
                .count();

        return new AdminWorkspaceSummaryDto(
                ws.getId(),
                ws.getName(),
                ws.getSlug(),
                ws.getActive(),
                ws.getApprovalStatus() != null ? ws.getApprovalStatus() : "APPROVED",
                ws.getKeyControlMode() != null ? ws.getKeyControlMode() : "AUTOMATIC",
                Boolean.TRUE.equals(ws.getRequirePickupPin()),
                ws.getCreatedAt(),
                wsUsers.size(),
                activeUserCount,
                envCount,
                keyCount,
                resourceCount,
                activeResCount,
                wsReservations.size(),
                openBugsCount
        );
    }
}
