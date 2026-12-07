package br.com.easyreserve.features.workspace.service;

import br.com.easyreserve.exception.WorkspaceAlreadyExistsException;
import br.com.easyreserve.features.workspace.dto.WorkspaceCreateDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceDeleteDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceGetDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceKeySettingsDto;
import br.com.easyreserve.features.workspace.dto.WorkspaceUpdateDto;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WorkspaceServiceImpl implements WorkspaceService {
    private final WorkspaceRepository workspaceRepository;

    public WorkspaceServiceImpl(WorkspaceRepository workspaceRepository) {
        this.workspaceRepository = workspaceRepository;
    }

    @Transactional
    @Override
    public WorkspaceGetDto add(WorkspaceCreateDto workspaceCreateDto) {
        if (workspaceRepository.findWorkspaceBySlug(workspaceCreateDto.slug()).isPresent()) {
            throw new WorkspaceAlreadyExistsException(workspaceCreateDto.slug());
        }
        WorkspaceEntity wEntity = workspaceCreateDto.toEntity();
        wEntity = workspaceRepository.save(wEntity);
        return WorkspaceGetDto.fromEntity(wEntity);
    }

    @Transactional(readOnly = true)
    @Override
    public List<WorkspaceGetDto> findAll() {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.getCurrentWorkspaceId();
        return workspaceRepository.findAll()
                .stream()
                .filter(w -> Boolean.TRUE.equals(w.getActive()))
                .filter(w -> wsId == null || w.getId().equals(wsId))
                .map(WorkspaceGetDto::fromEntity)
                .toList();
    }

    @Transactional
    @Override
    public void delete(WorkspaceDeleteDto workspaceDeleteDto) {
        br.com.easyreserve.common.security.SecurityUtils.assertSameWorkspace(workspaceDeleteDto.id());
        WorkspaceEntity wEntity = workspaceRepository.findById(workspaceDeleteDto.id())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));
        wEntity.setActive(Boolean.FALSE);
        workspaceRepository.save(wEntity);
    }

    @Transactional
    @Override
    public WorkspaceGetDto update(WorkspaceUpdateDto workspaceUpdateDto) {
        br.com.easyreserve.common.security.SecurityUtils.assertSameWorkspace(workspaceUpdateDto.id());
        WorkspaceEntity wEntity = workspaceRepository.findById(workspaceUpdateDto.id())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        if (workspaceUpdateDto.name() != null) {
            wEntity.setName(workspaceUpdateDto.name());
        }
        if (workspaceUpdateDto.slug() != null && !workspaceUpdateDto.slug().equals(wEntity.getSlug())) {
            if (workspaceRepository.findWorkspaceBySlug(workspaceUpdateDto.slug()).isPresent()) {
                throw new WorkspaceAlreadyExistsException(workspaceUpdateDto.slug());
            }
            wEntity.setSlug(workspaceUpdateDto.slug());
        }
        if (workspaceUpdateDto.active() != null) {
            wEntity.setActive(workspaceUpdateDto.active());
        }

        wEntity = workspaceRepository.save(wEntity);
        return WorkspaceGetDto.fromEntity(wEntity);
    }

    @Transactional(readOnly = true)
    @Override
    public WorkspaceGetDto getCurrentWorkspace() {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.requireCurrentWorkspaceId();
        WorkspaceEntity wEntity = workspaceRepository.findById(wsId)
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));
        return WorkspaceGetDto.fromEntity(wEntity);
    }

    @Transactional
    @Override
    public WorkspaceGetDto updateCurrentKeySettings(WorkspaceKeySettingsDto dto) {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.requireCurrentWorkspaceId();
        WorkspaceEntity wEntity = workspaceRepository.findById(wsId)
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        if (dto.keyControlMode() != null && !dto.keyControlMode().isBlank()) {
            String normalized = dto.keyControlMode().trim().toUpperCase();
            if (!"AUTOMATIC".equals(normalized) && !"RECEPTION".equals(normalized)) {
                throw new IllegalArgumentException("Modo de controle de chaves inválido. Use AUTOMATIC ou RECEPTION.");
            }
            wEntity.setKeyControlMode(normalized);
        }
        if (dto.requirePickupPin() != null) {
            wEntity.setRequirePickupPin(dto.requirePickupPin());
        }

        wEntity = workspaceRepository.save(wEntity);
        return WorkspaceGetDto.fromEntity(wEntity);
    }
}
