package br.com.easyreserve.features.environment_resources.service;

import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.environment.entity.EnvironmentEntity;
import br.com.easyreserve.features.environment.repository.EnvironmentRepository;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceCreateDto;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceDeleteDto;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceGetDto;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceUpdateDto;
import br.com.easyreserve.features.environment_resources.entity.EnvironmentResourceEntity;
import br.com.easyreserve.features.environment_resources.entity.ResourceEntity;
import br.com.easyreserve.features.environment_resources.repository.EnvironmentResourceRepository;
import br.com.easyreserve.features.environment_resources.repository.ResourceRepository;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EnvironmentResourceServiceImpl implements EnvironmentResourceService {

    private final EnvironmentResourceRepository allocationRepository;
    private final ResourceRepository resourceRepository;
    private final WorkspaceRepository workspaceRepository;
    private final EnvironmentRepository environmentRepository;

    public EnvironmentResourceServiceImpl(EnvironmentResourceRepository allocationRepository,
                                          ResourceRepository resourceRepository,
                                          WorkspaceRepository workspaceRepository,
                                          EnvironmentRepository environmentRepository) {
        this.allocationRepository = allocationRepository;
        this.resourceRepository = resourceRepository;
        this.workspaceRepository = workspaceRepository;
        this.environmentRepository = environmentRepository;
    }

    @Transactional
    @Override
    public EnvironmentResourceGetDto add(EnvironmentResourceCreateDto dto) {
        SecurityUtils.assertSameWorkspace(dto.workspaceId());

        WorkspaceEntity workspace = workspaceRepository.findById(dto.workspaceId())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        String trimmedName = dto.name().trim();
        double weight = dto.weight() != null ? dto.weight() : 1.0;

        // Caso 1: Cadastro no Catálogo de Recursos (tb_resources)
        if (dto.environmentId() == null) {
            List<ResourceEntity> matches = resourceRepository.findAllByWorkspaceIdAndName(workspace.getId(), trimmedName);
            for (ResourceEntity existing : matches) {
                if (Boolean.TRUE.equals(existing.getActive())) {
                    throw new RuntimeException("O elemento \"" + trimmedName + "\" já está cadastrado no catálogo.");
                }
            }
            if (!matches.isEmpty()) {
                ResourceEntity reactivated = matches.get(0);
                reactivated.setName(trimmedName);
                reactivated.setWeight(weight);
                reactivated.setActive(Boolean.TRUE);
                reactivated = resourceRepository.save(reactivated);
                return EnvironmentResourceGetDto.fromResource(reactivated);
            }

            ResourceEntity newResource = new ResourceEntity();
            newResource.setWorkspace(workspace);
            newResource.setName(trimmedName);
            newResource.setWeight(weight);
            newResource.setActive(Boolean.TRUE);
            newResource = resourceRepository.save(newResource);
            return EnvironmentResourceGetDto.fromResource(newResource);
        }

        // Caso 2: Alocação de recurso em um Ambiente específico (tb_environment_resources -> FK tb_resources)
        EnvironmentEntity environment = environmentRepository.findByIdWithWorkspace(dto.environmentId())
                .orElseThrow(() -> new RuntimeException("Ambiente não encontrado"));
        SecurityUtils.assertSameWorkspace(environment.getWorkspace().getId());

        ResourceEntity catalogResource = findOrCreateActiveCatalogResource(workspace, trimmedName, weight);

        EnvironmentResourceEntity allocation = dto.toEntity(workspace, environment, catalogResource);
        allocation = allocationRepository.save(allocation);
        return EnvironmentResourceGetDto.fromEntity(allocation);
    }

    @Transactional(readOnly = true)
    @Override
    public List<EnvironmentResourceGetDto> findAll() {
        UUID wsId = SecurityUtils.getCurrentWorkspaceId();

        List<ResourceEntity> catalogItems = wsId != null
                ? resourceRepository.findByWorkspaceId(wsId)
                : resourceRepository.findAllActiveWithWorkspace();

        List<EnvironmentResourceEntity> allocations = wsId != null
                ? allocationRepository.findByWorkspaceId(wsId)
                : allocationRepository.findAllWithDetails();

        List<EnvironmentResourceGetDto> result = new ArrayList<>();
        catalogItems.stream()
                .filter(r -> Boolean.TRUE.equals(r.getActive()))
                .map(EnvironmentResourceGetDto::fromResource)
                .forEach(result::add);

        allocations.stream()
                .filter(a -> Boolean.TRUE.equals(a.getActive()))
                .map(EnvironmentResourceGetDto::fromEntity)
                .forEach(result::add);

        return result;
    }

    @Transactional
    @Override
    public void delete(EnvironmentResourceDeleteDto dto) {
        Optional<ResourceEntity> catalogOpt = resourceRepository.findByIdWithWorkspace(dto.id());
        if (catalogOpt.isPresent()) {
            ResourceEntity catalog = catalogOpt.get();
            SecurityUtils.assertSameWorkspace(catalog.getWorkspace().getId());
            catalog.setActive(Boolean.FALSE);
            resourceRepository.save(catalog);
            return;
        }

        EnvironmentResourceEntity allocation = allocationRepository.findByIdWithDetails(dto.id())
                .orElseThrow(() -> new RuntimeException("Recurso/elemento não encontrado"));
        SecurityUtils.assertSameWorkspace(allocation.getWorkspace().getId());
        allocation.setActive(Boolean.FALSE);
        allocationRepository.save(allocation);
    }

    @Transactional
    @Override
    public EnvironmentResourceGetDto update(EnvironmentResourceUpdateDto dto) {
        // Caso 1: Atualização de item do Catálogo (tb_resources) -> peso e nome refletem automaticamente nas alocações via FK
        Optional<ResourceEntity> catalogOpt = resourceRepository.findByIdWithWorkspace(dto.id());
        if (catalogOpt.isPresent()) {
            ResourceEntity catalog = catalogOpt.get();
            SecurityUtils.assertSameWorkspace(catalog.getWorkspace().getId());

            if (dto.name() != null && !dto.name().isBlank()) {
                String newName = dto.name().trim();
                Optional<ResourceEntity> conflict = resourceRepository.findActiveByWorkspaceIdAndName(
                        catalog.getWorkspace().getId(),
                        newName
                );
                if (conflict.isPresent() && !conflict.get().getId().equals(catalog.getId())) {
                    throw new RuntimeException("Já existe outro elemento com o nome \"" + newName + "\" no catálogo.");
                }
                catalog.setName(newName);
            }
            if (dto.weight() != null) {
                catalog.setWeight(dto.weight());
            }
            if (dto.active() != null) {
                catalog.setActive(dto.active());
            }

            catalog = resourceRepository.save(catalog);
            return EnvironmentResourceGetDto.fromResource(catalog);
        }

        // Caso 2: Atualização de alocação em um Ambiente (tb_environment_resources)
        EnvironmentResourceEntity allocation = allocationRepository.findByIdWithDetails(dto.id())
                .orElseThrow(() -> new RuntimeException("Recurso/elemento não encontrado"));
        SecurityUtils.assertSameWorkspace(allocation.getWorkspace().getId());

        if (dto.environmentId() != null) {
            EnvironmentEntity environment = environmentRepository.findByIdWithWorkspace(dto.environmentId())
                    .orElseThrow(() -> new RuntimeException("Ambiente não encontrado"));
            SecurityUtils.assertSameWorkspace(environment.getWorkspace().getId());
            allocation.setEnvironment(environment);
        }

        if (dto.name() != null && !dto.name().isBlank()) {
            String trimmedName = dto.name().trim();
            if (allocation.getResource() == null || !trimmedName.equalsIgnoreCase(allocation.getResource().getName())) {
                double weight = dto.weight() != null ? dto.weight() : allocation.getWeight();
                ResourceEntity targetResource = findOrCreateActiveCatalogResource(
                        allocation.getWorkspace(),
                        trimmedName,
                        weight
                );
                allocation.setResource(targetResource);
            }
        }

        if (dto.quantity() != null) {
            allocation.setQuantity(dto.quantity());
        }
        if (dto.operational() != null) {
            allocation.setOperational(dto.operational());
        }
        if (dto.active() != null) {
            allocation.setActive(dto.active());
        }

        allocation = allocationRepository.save(allocation);
        return EnvironmentResourceGetDto.fromEntity(allocation);
    }

    private ResourceEntity findOrCreateActiveCatalogResource(WorkspaceEntity workspace, String trimmedName, double defaultWeight) {
        List<ResourceEntity> matches = resourceRepository.findAllByWorkspaceIdAndName(workspace.getId(), trimmedName);
        for (ResourceEntity existing : matches) {
            if (Boolean.TRUE.equals(existing.getActive())) {
                return existing;
            }
        }
        if (!matches.isEmpty()) {
            ResourceEntity reactivated = matches.get(0);
            reactivated.setName(trimmedName);
            reactivated.setActive(Boolean.TRUE);
            return resourceRepository.save(reactivated);
        }

        ResourceEntity created = new ResourceEntity();
        created.setWorkspace(workspace);
        created.setName(trimmedName);
        created.setWeight(defaultWeight);
        created.setActive(Boolean.TRUE);
        return resourceRepository.save(created);
    }
}
