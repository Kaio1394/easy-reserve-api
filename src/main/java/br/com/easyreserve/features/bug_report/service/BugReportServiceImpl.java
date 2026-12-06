package br.com.easyreserve.features.bug_report.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.bug_report.dto.BugReportCreateDto;
import br.com.easyreserve.features.bug_report.dto.BugReportGetDto;
import br.com.easyreserve.features.bug_report.dto.BugReportUpdateDto;
import br.com.easyreserve.features.bug_report.entity.BugReportEntity;
import br.com.easyreserve.features.bug_report.repository.BugReportRepository;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class BugReportServiceImpl implements BugReportService {

    private final BugReportRepository bugReportRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;

    public BugReportServiceImpl(BugReportRepository bugReportRepository,
                                UserRepository userRepository,
                                EmailService emailService) {
        this.bugReportRepository = bugReportRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
    }

    @Transactional
    @Override
    public BugReportGetDto create(BugReportCreateDto dto) {
        UserEntity current = SecurityUtils.requireCurrentUser();
        UserEntity user = userRepository.findByIdWithWorkspace(current.getId())
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        BugReportEntity entity = new BugReportEntity();
        entity.setWorkspace(user.getWorkspace());
        entity.setUser(user);
        entity.setTitle(dto.title().trim());
        entity.setCategory(dto.category() != null && !dto.category().isBlank() ? dto.category().trim().toUpperCase() : "BUG");
        entity.setSeverity(dto.severity() != null && !dto.severity().isBlank() ? dto.severity().trim().toUpperCase() : "MEDIUM");
        entity.setDescription(dto.description().trim());
        entity.setPageUrl(dto.pageUrl() != null ? dto.pageUrl().trim() : null);
        entity.setStatus("OPEN");
        entity.setActive(Boolean.TRUE);

        entity = bugReportRepository.save(entity);

        emailService.sendBugReportEmail(
                entity.getId(),
                user.getName(),
                user.getEmail(),
                user.getWorkspace() != null ? user.getWorkspace().getName() : null,
                user.getWorkspace() != null ? user.getWorkspace().getSlug() : null,
                entity.getTitle(),
                entity.getCategory(),
                entity.getSeverity(),
                entity.getDescription(),
                entity.getPageUrl()
        );

        return BugReportGetDto.fromEntity(entity);
    }

    @Transactional(readOnly = true)
    @Override
    public List<BugReportGetDto> findAll() {
        return bugReportRepository.findAllWithDetails()
                .stream()
                .map(BugReportGetDto::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<BugReportGetDto> findMine() {
        UserEntity current = SecurityUtils.requireCurrentUser();
        return bugReportRepository.findByUserIdWithDetails(current.getId())
                .stream()
                .map(BugReportGetDto::fromEntity)
                .toList();
    }

    @Transactional
    @Override
    public BugReportGetDto update(UUID id, BugReportUpdateDto dto) {
        BugReportEntity entity = bugReportRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new RuntimeException("Reporte de bug não encontrado"));

        if (dto.status() != null && !dto.status().isBlank()) {
            entity.setStatus(dto.status().trim().toUpperCase());
        }
        if (dto.adminNotes() != null) {
            entity.setAdminNotes(dto.adminNotes().trim());
        }

        entity = bugReportRepository.save(entity);
        return BugReportGetDto.fromEntity(entity);
    }
}
