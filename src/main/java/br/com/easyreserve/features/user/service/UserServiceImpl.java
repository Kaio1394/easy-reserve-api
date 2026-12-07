package br.com.easyreserve.features.user.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.exception.UserAlreadyExistWithEmailException;
import br.com.easyreserve.exception.UserAlreadyExistsException;
import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.user.dto.UserCreateDto;
import br.com.easyreserve.features.user.dto.UserDeleteDto;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.user.dto.UserProfileUpdateDto;
import br.com.easyreserve.features.user.dto.UserUpdateDto;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.repository.UserRepository;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final WorkspaceRepository workspaceRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public UserServiceImpl(UserRepository userRepository,
                           WorkspaceRepository workspaceRepository,
                           PasswordEncoder passwordEncoder,
                           EmailService emailService) {
        this.userRepository = userRepository;
        this.workspaceRepository = workspaceRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    @Transactional
    @Override
    public UserGetDto add(UserCreateDto userCreateDto) {
        SecurityUtils.assertSameWorkspace(userCreateDto.workspaceId());
        assertCanCreateRole(userCreateDto.role());

        if (userRepository.findUserByUsername(userCreateDto.username()).isPresent()) {
            throw new UserAlreadyExistsException(userCreateDto.username());
        }

        if (userRepository.findUserByEmail(userCreateDto.email()).isPresent()) {
            throw new UserAlreadyExistWithEmailException();
        }

        WorkspaceEntity wEntity = workspaceRepository.findById(userCreateDto.workspaceId())
                .orElseThrow(() -> new RuntimeException("Workspace não encontrado"));

        UserEntity uEntity = userCreateDto.toEntity(wEntity);
        uEntity.setPassword(passwordEncoder.encode(userCreateDto.password()));
        uEntity = userRepository.save(uEntity);

        emailService.sendWelcomeEmail(
                uEntity.getEmail(),
                uEntity.getName(),
                uEntity.getUsername(),
                wEntity.getName(),
                uEntity.getRole() != null ? uEntity.getRole().name() : "COMMON",
                false
        );

        return UserGetDto.fromEntity(uEntity);
    }

    @Transactional(readOnly = true)
    @Override
    public List<UserGetDto> findAll() {
        java.util.UUID wsId = br.com.easyreserve.common.security.SecurityUtils.getCurrentWorkspaceId();
        List<UserEntity> users = wsId != null
                ? userRepository.findByWorkspaceId(wsId)
                : userRepository.findAllWithWorkspace();
        return users.stream()
                .filter(u -> Boolean.TRUE.equals(u.getActive()))
                .map(UserGetDto::fromEntity)
                .toList();
    }

    @Transactional
    @Override
    public void delete(UserDeleteDto userDeleteDto) {
        UserEntity uEntity = userRepository.findByIdWithWorkspace(userDeleteDto.id())
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));
        SecurityUtils.assertSameWorkspace(uEntity.getWorkspace().getId());
        assertCanManageExistingUser(uEntity, null, true);

        // Soft Delete: desativa o usuário preservando histórico de auditoria
        uEntity.setActive(Boolean.FALSE);
        userRepository.save(uEntity);
    }

    @Transactional
    @Override
    public UserGetDto update(UserUpdateDto userUpdateDto) {
        UserEntity uEntity = userRepository.findByIdWithWorkspace(userUpdateDto.id())
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));
        SecurityUtils.assertSameWorkspace(uEntity.getWorkspace().getId());
        assertCanManageExistingUser(uEntity, userUpdateDto.role(), false);

        if (userUpdateDto.name() != null && !userUpdateDto.name().isBlank()) {
            uEntity.setName(userUpdateDto.name());
        }
        if (userUpdateDto.username() != null && !userUpdateDto.username().equals(uEntity.getUsername())) {
            if (userRepository.findUserByUsername(userUpdateDto.username()).isPresent()) {
                throw new UserAlreadyExistsException(userUpdateDto.username());
            }
            uEntity.setUsername(userUpdateDto.username());
        }
        if (userUpdateDto.email() != null && !userUpdateDto.email().equals(uEntity.getEmail())) {
            if (userRepository.findUserByEmail(userUpdateDto.email()).isPresent()) {
                throw new UserAlreadyExistWithEmailException();
            }
            uEntity.setEmail(userUpdateDto.email());
        }
        if (userUpdateDto.password() != null && !userUpdateDto.password().isBlank()) {
            uEntity.setPassword(passwordEncoder.encode(userUpdateDto.password()));
        }
        if (userUpdateDto.phone() != null) {
            uEntity.setPhone(userUpdateDto.phone());
        }
        if (userUpdateDto.cpf() != null) {
            uEntity.setCpf(userUpdateDto.cpf());
        }
        if (userUpdateDto.role() != null) {
            uEntity.setRole(userUpdateDto.role());
        }
        if (userUpdateDto.active() != null) {
            uEntity.setActive(userUpdateDto.active());
        }

        uEntity = userRepository.save(uEntity);
        return UserGetDto.fromEntity(uEntity);
    }

    @Transactional
    @Override
    public UserGetDto updateProfile(UserProfileUpdateDto dto) {
        UserEntity current = SecurityUtils.getCurrentUser()
                .orElseThrow(() -> new RuntimeException("Usuário não autenticado"));

        UserEntity uEntity = userRepository.findByIdWithWorkspace(current.getId())
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        if (dto.name() != null && !dto.name().isBlank()) {
            uEntity.setName(dto.name().trim());
        }
        if (dto.username() != null && !dto.username().isBlank() && !dto.username().equals(uEntity.getUsername())) {
            if (userRepository.findUserByUsername(dto.username().trim()).isPresent()) {
                throw new UserAlreadyExistsException(dto.username().trim());
            }
            uEntity.setUsername(dto.username().trim());
        }
        if (dto.email() != null && !dto.email().isBlank() && !dto.email().equalsIgnoreCase(uEntity.getEmail())) {
            if (userRepository.findUserByEmail(dto.email().trim()).isPresent()) {
                throw new UserAlreadyExistWithEmailException();
            }
            uEntity.setEmail(dto.email().trim());
        }
        if (dto.password() != null && !dto.password().isBlank()) {
            uEntity.setPassword(passwordEncoder.encode(dto.password()));
        }
        if (dto.phone() != null) {
            uEntity.setPhone(dto.phone().trim());
        }
        if (dto.cpf() != null) {
            uEntity.setCpf(dto.cpf().trim());
        }

        uEntity = userRepository.save(uEntity);
        return UserGetDto.fromEntity(uEntity);
    }

    private void assertCanCreateRole(Role targetRole) {
        if (targetRole == null) {
            throw new IllegalArgumentException("O perfil (role) é obrigatório.");
        }
        if (targetRole == Role.SUPER_ADMIN || targetRole == Role.OWNER) {
            throw new AccessDeniedException(
                    "Não é permitido cadastrar usuários com perfil OWNER ou SUPER_ADMIN."
            );
        }
        UserEntity actor = SecurityUtils.getCurrentUser().orElse(null);
        if (actor == null) {
            return;
        }
        if (actor.getRole() == Role.ADMIN && targetRole != Role.COMMON && targetRole != Role.PORTARIA) {
            throw new AccessDeniedException(
                    "Administradores (ADMIN) podem cadastrar apenas usuários COMMON ou PORTARIA. Não é permitido criar outros usuários ADMIN ou OWNER."
            );
        }
        if (actor.getRole() == Role.COMMON || actor.getRole() == Role.PORTARIA) {
            throw new AccessDeniedException("Seu perfil não tem permissão para cadastrar usuários.");
        }
    }

    private void assertCanManageExistingUser(UserEntity targetUser, Role newRole, boolean isDelete) {
        UserEntity actor = SecurityUtils.getCurrentUser().orElse(null);
        if (actor == null) {
            return;
        }
        if (targetUser.getRole() == Role.SUPER_ADMIN) {
            throw new AccessDeniedException("Não é permitido alterar ou remover um Administrador Global.");
        }
        boolean isSelf = actor.getId() != null && actor.getId().equals(targetUser.getId());
        if (isDelete && isSelf) {
            throw new AccessDeniedException("Não é permitido excluir a própria conta.");
        }
        if (isDelete && targetUser.getRole() == Role.OWNER) {
            throw new AccessDeniedException("Não é permitido remover o proprietário (OWNER) da unidade.");
        }
        if (actor.getRole() == Role.ADMIN) {
            if (targetUser.getRole() != Role.COMMON && targetUser.getRole() != Role.PORTARIA) {
                throw new AccessDeniedException(
                        "Administradores (ADMIN) só podem gerenciar usuários COMMON ou PORTARIA (não é permitido alterar ou remover ADMIN ou OWNER)."
                );
            }
            if (newRole != null && newRole != Role.COMMON && newRole != Role.PORTARIA) {
                throw new AccessDeniedException(
                        "Administradores (ADMIN) não podem promover usuários para ADMIN ou OWNER."
                );
            }
        } else if (actor.getRole() == Role.OWNER) {
            if (!isSelf && targetUser.getRole() == Role.OWNER) {
                throw new AccessDeniedException("Não é permitido alterar outro proprietário (OWNER).");
            }
            if (newRole == Role.SUPER_ADMIN || (newRole == Role.OWNER && !isSelf)) {
                throw new AccessDeniedException(
                        "Não é permitido atribuir o perfil OWNER ou SUPER_ADMIN a outro usuário."
                );
            }
        } else if (actor.getRole() == Role.COMMON || actor.getRole() == Role.PORTARIA) {
            throw new AccessDeniedException("Seu perfil não tem permissão para gerenciar outros usuários.");
        }
    }
}
