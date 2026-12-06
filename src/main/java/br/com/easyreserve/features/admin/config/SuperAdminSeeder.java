package br.com.easyreserve.features.admin.config;

import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.repository.UserRepository;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SuperAdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SuperAdminSeeder.class);

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.superadmin.username:superadmin}")
    private String superAdminUsername;

    @Value("${app.superadmin.email:admin@lksystem.tech}")
    private String superAdminEmail;

    @Value("${app.superadmin.password:}")
    private String superAdminPassword;

    public SuperAdminSeeder(WorkspaceRepository workspaceRepository,
                            UserRepository userRepository,
                            PasswordEncoder passwordEncoder) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    @Override
    public void run(ApplicationArguments args) {
        if (superAdminPassword == null || superAdminPassword.isBlank()) {
            return;
        }

        if (userRepository.findUserByUsername(superAdminUsername).isPresent()
                || userRepository.findUserByEmail(superAdminEmail).isPresent()) {
            return;
        }

        WorkspaceEntity adminWorkspace = workspaceRepository.findWorkspaceBySlug("lksystem-admin")
                .orElseGet(() -> {
                    WorkspaceEntity ws = new WorkspaceEntity();
                    ws.setName("LKSystem • Administração Global");
                    ws.setSlug("lksystem-admin");
                    ws.setActive(Boolean.TRUE);
                    return workspaceRepository.save(ws);
                });

        UserEntity superAdmin = new UserEntity();
        superAdmin.setWorkspace(adminWorkspace);
        superAdmin.setName("Administrador Global LKSystem");
        superAdmin.setUsername(superAdminUsername.trim());
        superAdmin.setEmail(superAdminEmail.trim());
        superAdmin.setPassword(passwordEncoder.encode(superAdminPassword));
        superAdmin.setRole(Role.SUPER_ADMIN);
        superAdmin.setActive(Boolean.TRUE);
        userRepository.save(superAdmin);

        log.info("Conta SUPER_ADMIN '{}' ({}) criada com sucesso na unidade '{}'.",
                superAdminUsername, superAdminEmail, adminWorkspace.getSlug());
    }
}
