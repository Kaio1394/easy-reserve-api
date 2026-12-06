package br.com.easyreserve.common.security;

import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<UserEntity> getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserEntity user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public static UserEntity requireCurrentUser() {
        return getCurrentUser()
                .orElseThrow(() -> new AccessDeniedException("Usuário não autenticado"));
    }

    public static UUID getCurrentWorkspaceId() {
        return getCurrentUser()
                .map(UserEntity::getWorkspace)
                .map(w -> w.getId())
                .orElse(null);
    }

    public static UUID requireCurrentWorkspaceId() {
        UUID wsId = getCurrentWorkspaceId();
        if (wsId == null) {
            throw new AccessDeniedException("Workspace do usuário autenticado não identificado");
        }
        return wsId;
    }

    public static boolean isSuperAdmin() {
        return getCurrentUser()
                .map(UserEntity::getRole)
                .map(role -> role == Role.SUPER_ADMIN)
                .orElse(false);
    }

    public static void assertSameWorkspace(UUID targetWorkspaceId) {
        if (isSuperAdmin()) {
            return;
        }
        UUID currentWorkspaceId = getCurrentWorkspaceId();
        if (currentWorkspaceId == null) {
            return;
        }
        if (targetWorkspaceId == null || !currentWorkspaceId.equals(targetWorkspaceId)) {
            throw new AccessDeniedException("Acesso negado: o recurso pertence a outra unidade (workspace)");
        }
    }

    public static boolean isAdminOrOwner() {
        return getCurrentUser()
                .map(UserEntity::getRole)
                .map(role -> role == Role.ADMIN || role == Role.OWNER || role == Role.SUPER_ADMIN)
                .orElse(false);
    }
}
