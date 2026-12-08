package br.com.easyreserve.features.auth.service;

import br.com.easyreserve.common.mail.EmailService;
import br.com.easyreserve.common.security.JwtService;
import br.com.easyreserve.exception.AccountPendingApprovalException;
import br.com.easyreserve.exception.UserAlreadyExistWithEmailException;
import br.com.easyreserve.exception.UserAlreadyExistsException;
import br.com.easyreserve.exception.WorkspaceAlreadyExistsException;
import br.com.easyreserve.features.auth.dto.*;
import br.com.easyreserve.features.auth.entity.PasswordResetTokenEntity;
import br.com.easyreserve.features.auth.repository.PasswordResetTokenRepository;
import br.com.easyreserve.features.module.entity.ModuleEntity;
import br.com.easyreserve.features.module.repository.ModuleRepository;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.repository.UserRepository;
import br.com.easyreserve.features.workspace.dto.WorkspaceGetDto;
import br.com.easyreserve.features.workspace.entity.WorkspaceEntity;
import br.com.easyreserve.features.workspace.repository.WorkspaceRepository;
import br.com.easyreserve.features.workspace_module.entity.WorkspaceModuleEntity;
import br.com.easyreserve.features.workspace_module.repository.WorkspaceModuleRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Service
public class AuthServiceImpl implements AuthService {

    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final ModuleRepository moduleRepository;
    private final WorkspaceModuleRepository workspaceModuleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final PasswordResetTokenRepository passwordResetTokenRepository;

    public AuthServiceImpl(WorkspaceRepository workspaceRepository,
                           UserRepository userRepository,
                           ModuleRepository moduleRepository,
                           WorkspaceModuleRepository workspaceModuleRepository,
                           PasswordEncoder passwordEncoder,
                           JwtService jwtService,
                           EmailService emailService,
                           PasswordResetTokenRepository passwordResetTokenRepository) {
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.moduleRepository = moduleRepository;
        this.workspaceModuleRepository = workspaceModuleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.emailService = emailService;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
    }

    @Transactional
    @Override
    public RegisterResponseDto register(RegisterRequestDto request) {
        if (workspaceRepository.findWorkspaceBySlug(request.workspaceSlug()).isPresent()) {
            throw new WorkspaceAlreadyExistsException(request.workspaceSlug());
        }

        if (userRepository.findUserByUsername(request.username()).isPresent()) {
            throw new UserAlreadyExistsException(request.username());
        }

        if (userRepository.findUserByEmail(request.email()).isPresent()) {
            throw new UserAlreadyExistWithEmailException();
        }

        WorkspaceEntity workspace = new WorkspaceEntity();
        workspace.setName(request.workspaceName());
        workspace.setSlug(request.workspaceSlug());
        workspace.setActive(Boolean.FALSE);
        workspace.setApprovalStatus("PENDING");
        workspace = workspaceRepository.save(workspace);

        List<ModuleEntity> modulesToLink;
        if (request.moduleIds() != null && !request.moduleIds().isEmpty()) {
            modulesToLink = moduleRepository.findAllById(request.moduleIds())
                    .stream()
                    .filter(m -> Boolean.TRUE.equals(m.getActive()))
                    .toList();
        } else {
            modulesToLink = moduleRepository.findAll()
                    .stream()
                    .filter(m -> Boolean.TRUE.equals(m.getActive()))
                    .toList();
        }

        for (ModuleEntity module : modulesToLink) {
            WorkspaceModuleEntity wm = new WorkspaceModuleEntity();
            wm.setWorkspace(workspace);
            wm.setModule(module);
            wm.setActive(true);
            workspaceModuleRepository.save(wm);
        }

        UserEntity user = new UserEntity();
        user.setWorkspace(workspace);
        user.setName(request.name());
        user.setUsername(request.username());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setEmail(request.email());
        user.setPhone(request.phone());
        user.setCpf(request.cpf());
        user.setRole(Role.OWNER);
        user.setActive(Boolean.FALSE);
        user.setApprovalStatus("PENDING");
        user = userRepository.save(user);

        emailService.sendPendingApprovalRegistrationEmail(
                user.getEmail(),
                user.getName(),
                user.getUsername(),
                workspace.getName(),
                workspace.getSlug()
        );

        return new RegisterResponseDto(
                WorkspaceGetDto.fromEntity(workspace),
                UserGetDto.fromEntity(user),
                null,
                0L,
                true,
                "Cadastro realizado com sucesso! Sua conta e sua unidade estão aguardando aprovação do administrador para liberar o acesso ao sistema."
        );
    }

    @Transactional(readOnly = true)
    @Override
    public LoginResponseDto login(LoginRequestDto request) {
        String identifier = request.login() != null ? request.login().trim() : "";
        UserEntity user = userRepository.findUsersByLogin(identifier)
                .stream()
                .findFirst()
                .orElseThrow(() -> new BadCredentialsException("Credenciais inválidas"));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BadCredentialsException("Credenciais inválidas");
        }

        String userApproval = user.getApprovalStatus() != null ? user.getApprovalStatus().toUpperCase() : "APPROVED";
        String wsApproval = (user.getWorkspace() != null && user.getWorkspace().getApprovalStatus() != null)
                ? user.getWorkspace().getApprovalStatus().toUpperCase()
                : "APPROVED";

        if ("PENDING".equals(userApproval) || "PENDING".equals(wsApproval)) {
            throw new AccountPendingApprovalException(
                    "Seu cadastro ainda está aguardando aprovação do administrador do sistema. Assim que for aprovado, seu acesso será liberado."
            );
        }

        if ("REJECTED".equals(userApproval) || "REJECTED".equals(wsApproval)) {
            throw new AccountPendingApprovalException(
                    "Sua solicitação de cadastro não foi aprovada pelo administrador do sistema. Entre em contato com o suporte caso precise de ajuda."
            );
        }

        if (!Boolean.TRUE.equals(user.getActive())
                || (user.getWorkspace() != null && !Boolean.TRUE.equals(user.getWorkspace().getActive()))) {
            throw new AccountPendingApprovalException(
                    "Seu usuário ou unidade está inativo no momento. Entre em contato com o administrador do sistema para solicitar a liberação."
            );
        }

        String token = jwtService.generate(user);

        return new LoginResponseDto(
                WorkspaceGetDto.fromEntity(user.getWorkspace()),
                UserGetDto.fromEntity(user),
                token,
                jwtService.getExpiration()
        );
    }

    @Transactional
    @Override
    public AuthMessageResponseDto forgotPassword(ForgotPasswordRequestDto request) {
        String identifier = request.login().trim();
        Optional<UserEntity> userOpt = userRepository.findUserByUsername(identifier)
                .or(() -> userRepository.findUserByEmail(identifier));

        if (userOpt.isPresent()) {
            UserEntity user = userOpt.get();
            if (Boolean.TRUE.equals(user.getActive())
                    && user.getWorkspace() != null
                    && Boolean.TRUE.equals(user.getWorkspace().getActive())
                    && user.getEmail() != null
                    && !user.getEmail().isBlank()) {
                passwordResetTokenRepository.invalidateAllUnusedForUser(user.getId());

                byte[] randomBytes = new byte[32];
                new SecureRandom().nextBytes(randomBytes);
                String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);

                PasswordResetTokenEntity resetToken = new PasswordResetTokenEntity();
                resetToken.setUser(user);
                resetToken.setToken(token);
                resetToken.setExpiresAt(LocalDateTime.now().plusMinutes(30));
                resetToken.setUsed(Boolean.FALSE);
                passwordResetTokenRepository.save(resetToken);

                emailService.sendPasswordResetEmail(user.getEmail(), user.getName(), token);
            }
        }

        // Resposta genérica para não expor quais usuários/e-mails existem na base
        return new AuthMessageResponseDto(
                "Se o usuário ou e-mail informado estiver cadastrado, você receberá um link de redefinição de senha em instantes."
        );
    }

    @Transactional
    @Override
    public AuthMessageResponseDto resetPassword(ResetPasswordRequestDto request) {
        PasswordResetTokenEntity resetToken = passwordResetTokenRepository.findByTokenWithUser(request.token().trim())
                .orElseThrow(() -> new RuntimeException("Link de redefinição inválido ou expirado."));

        if (Boolean.TRUE.equals(resetToken.getUsed()) || resetToken.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Este link de redefinição já foi utilizado ou expirou. Solicite um novo.");
        }

        UserEntity user = resetToken.getUser();
        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new RuntimeException("Usuário inativo. Entre em contato com o administrador.");
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        resetToken.setUsed(Boolean.TRUE);
        passwordResetTokenRepository.save(resetToken);

        return new AuthMessageResponseDto("Senha redefinida com sucesso! Você já pode fazer login com a nova senha.");
    }
}
