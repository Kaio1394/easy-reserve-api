package br.com.easyreserve.common.mail;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    private final JavaMailSender mailSender;

    @Value("${email.support.sender:${spring.mail.username}}")
    private String supportSender;

    @Value("${app.frontend.url:https://easy-reserve.72-60-158-216.sslip.io}")
    private String frontendUrl;

    public EmailServiceImpl(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Async
    @Override
    public void sendReservationConfirmation(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose,
            boolean isOngoingNow
    ) {
        String startFormatted = startTime != null ? startTime.format(DATE_TIME_FORMATTER) : "Imediato";
        String endFormatted = endTime != null ? endTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String purposeText = (purpose != null && !purpose.isBlank()) ? escapeHtml(purpose.trim()) : "Não informada";
        String statusText = isOngoingNow
                ? "Em andamento (chave retirada)"
                : "Agendada (chave disponível na portaria até o horário)";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#ecfdf5;color:#047857;border:1px solid #a7f3d0;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        RESERVA CONFIRMADA
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Sua reserva foi registrada com sucesso no sistema. Confira os detalhes abaixo:
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;border-radius:6px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Ambiente</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Chave Vinculada</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Início</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Término</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Finalidade</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Situação</td>
                        <td style="padding:10px 14px;color:#047857;font-weight:700;">%s</td>
                    </tr>
                </table>
                <p style="margin:20px 0 0;font-size:12px;color:#64748b;line-height:1.5;">
                    Lembre-se de devolver a chave na portaria ao término do período reservado.
                </p>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(environmentName != null ? environmentName : "—"),
                escapeHtml(keyCode != null ? keyCode : "—"),
                escapeHtml(startFormatted),
                escapeHtml(endFormatted),
                purposeText,
                escapeHtml(statusText)
        );

        String html = wrapBaseLayout("Confirmação de Agendamento de Ambiente", contentHtml);
        sendHtmlEmail(
                recipientEmail,
                recipientName,
                "Confirmação de Reserva — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "confirmação de reserva"
        );
    }

    @Async
    @Override
    public void sendReservationCancellation(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose
    ) {
        String startFormatted = startTime != null ? startTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String endFormatted = endTime != null ? endTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String purposeText = (purpose != null && !purpose.isBlank()) ? escapeHtml(purpose.trim()) : "Não informada";
        String loginUrl = buildLoginUrl();

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#fef2f2;color:#b91c1c;border:1px solid #fecaca;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        RESERVA CANCELADA
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Informamos que a reserva abaixo foi <strong>cancelada</strong> e o horário e a chave foram liberados no sistema:
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;border-radius:6px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Ambiente</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Chave Liberada</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Início Original</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Término Original</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Finalidade</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#fef2f2;">
                        <td style="padding:10px 14px;font-weight:700;color:#991b1b;">Situação</td>
                        <td style="padding:10px 14px;color:#b91c1c;font-weight:700;">Cancelada — Horário e chave liberados</td>
                    </tr>
                </table>
                <p style="margin:20px 0 18px;font-size:13px;color:#475569;line-height:1.5;">
                    Caso precise agendar um novo horário ou escolher outro ambiente, basta acessar o sistema.
                </p>
                <div>
                    <a href="%s" style="display:inline-block;background-color:#003366;color:#ffffff;text-decoration:none;font-size:13px;font-weight:700;padding:11px 22px;border-radius:6px;">
                        Fazer Nova Reserva
                    </a>
                </div>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(environmentName != null ? environmentName : "—"),
                escapeHtml(keyCode != null ? keyCode : "—"),
                escapeHtml(startFormatted),
                escapeHtml(endFormatted),
                purposeText,
                escapeHtml(loginUrl)
        );

        String html = wrapBaseLayout("Cancelamento de Reserva de Ambiente", contentHtml);
        sendHtmlEmail(
                recipientEmail,
                recipientName,
                "Reserva Cancelada — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "cancelamento de reserva"
        );
    }

    @Async
    @Override
    public void sendWelcomeEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName,
            String roleName,
            boolean isNewWorkspaceRegistration
    ) {
        String roleLabel = formatRoleLabel(roleName);
        String loginUrl = buildLoginUrl();
        String introMessage = isNewWorkspaceRegistration
                ? "Sua unidade (workspace) e sua conta de acesso foram cadastradas com sucesso no <strong>Reserva Fácil</strong>. Você já pode configurar seus ambientes, recursos, pesos de recomendação, chaves e usuários."
                : "Sua conta de acesso foi criada com sucesso na unidade <strong>"
                    + escapeHtml(workspaceName != null ? workspaceName : "—")
                    + "</strong> no sistema <strong>Reserva Fácil</strong>. Você já pode consultar ambientes e realizar suas reservas.";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#eff6ff;color:#1d4ed8;border:1px solid #bfdbfe;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        CADASTRO REALIZADO
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Bem-vindo(a), <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    %s
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;border-radius:6px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Nome</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Usuário (Login)</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">E-mail</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Perfil de Acesso</td>
                        <td style="padding:10px 14px;color:#1d4ed8;font-weight:700;">%s</td>
                    </tr>
                </table>
                <div style="margin:22px 0 18px;">
                    <a href="%s" style="display:inline-block;background-color:#003366;color:#ffffff;text-decoration:none;font-size:13px;font-weight:700;padding:11px 22px;border-radius:6px;">
                        Acessar o Reserva Fácil
                    </a>
                </div>
                <p style="margin:0;font-size:12px;color:#64748b;line-height:1.5;">
                    Utilize seu usuário ou e-mail e a senha definida no cadastro para entrar na plataforma. Por segurança, nunca compartilhe sua senha.
                </p>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                introMessage,
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(recipientName != null ? recipientName : "—"),
                escapeHtml(username != null ? username : "—"),
                escapeHtml(recipientEmail != null ? recipientEmail : "—"),
                escapeHtml(roleLabel),
                escapeHtml(loginUrl)
        );

        String html = wrapBaseLayout("Boas-vindas ao Sistema", contentHtml);
        sendHtmlEmail(
                recipientEmail,
                recipientName,
                "Bem-vindo(a) ao Reserva Fácil — Seu acesso está pronto!",
                html,
                "boas-vindas / cadastro"
        );
    }

    @Async
    @Override
    public void sendPasswordResetEmail(
            String recipientEmail,
            String recipientName,
            String resetToken
    ) {
        String resetUrl = buildResetPasswordUrl(resetToken);

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#fffbeb;color:#b45309;border:1px solid #fde68a;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        REDEFINIÇÃO DE SENHA
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Recebemos uma solicitação para redefinir a senha da sua conta no <strong>Reserva Fácil</strong>. Clique no botão abaixo para cadastrar uma nova senha:
                </p>
                <div style="margin:22px 0;">
                    <a href="%s" style="display:inline-block;background-color:#003366;color:#ffffff;text-decoration:none;font-size:13px;font-weight:700;padding:12px 24px;border-radius:6px;">
                        Redefinir Minha Senha
                    </a>
                </div>
                <p style="margin:0 0 10px;font-size:12px;color:#475569;line-height:1.5;">
                    Este link é válido por <strong>30 minutos</strong> e pode ser utilizado apenas uma vez.
                </p>
                <p style="margin:0;font-size:12px;color:#64748b;line-height:1.5;">
                    Caso você não tenha solicitado esta alteração, pode ignorar este e-mail com segurança — sua senha atual permanecerá inalterada.
                </p>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(resetUrl)
        );

        String html = wrapBaseLayout("Recuperação de Acesso", contentHtml);
        sendHtmlEmail(
                recipientEmail,
                recipientName,
                "Redefinição de Senha — Reserva Fácil",
                html,
                "recuperação de senha"
        );
    }

    private void sendHtmlEmail(String recipientEmail, String recipientName, String subject, String htmlBody, String emailType) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            log.warn("E-mail de {} não enviado: usuário '{}' não possui e-mail cadastrado.", emailType, recipientName);
            return;
        }

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());

            helper.setFrom(supportSender, "Reserva Fácil");
            helper.setTo(recipientEmail.trim());
            helper.setSubject(subject);
            helper.setText(htmlBody, true);

            mailSender.send(mimeMessage);
            log.info("E-mail de {} enviado com sucesso para {}.", emailType, recipientEmail);
        } catch (Exception e) {
            log.error("Falha ao enviar e-mail de {} para {}: {}", emailType, recipientEmail, e.getMessage(), e);
        }
    }

    private String wrapBaseLayout(String subtitle, String innerContentHtml) {
        return """
                <!DOCTYPE html>
                <html lang="pt-BR">
                <head>
                    <meta charset="UTF-8" />
                    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                </head>
                <body style="margin:0;padding:0;background-color:#f1f5f9;font-family:Arial,Helvetica,sans-serif;color:#1e293b;">
                    <table width="100%%" cellpadding="0" cellspacing="0" style="padding:24px 12px;">
                        <tr>
                            <td align="center">
                                <table width="600" cellpadding="0" cellspacing="0" style="max-width:600px;width:100%%;background-color:#ffffff;border-radius:8px;overflow:hidden;border:1px solid #cbd5e1;">
                                    <tr>
                                        <td style="background-color:#003366;padding:22px 28px;color:#ffffff;">
                                            <h1 style="margin:0;font-size:20px;font-weight:700;letter-spacing:0.3px;">RESERVA FÁCIL</h1>
                                            <p style="margin:4px 0 0;font-size:12px;color:#cbd5e1;">%s</p>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding:24px 28px;">
                                            %s
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="background-color:#f8fafc;padding:14px 28px;border-top:1px solid #e2e8f0;font-size:11px;color:#64748b;text-align:center;">
                                            Mensagem automática enviada por Reserva Fácil &bull; %s
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </body>
                </html>
                """.formatted(
                escapeHtml(subtitle),
                innerContentHtml,
                escapeHtml(supportSender != null ? supportSender : "suporte@lksystem.tech")
        );
    }

    private String formatRoleLabel(String roleName) {
        if (roleName == null) return "Usuário";
        return switch (roleName.toUpperCase()) {
            case "OWNER" -> "Proprietário (OWNER)";
            case "ADMIN" -> "Administrador (ADMIN)";
            case "COMMON" -> "Usuário Padrão (COMMON)";
            default -> roleName;
        };
    }

    private String buildLoginUrl() {
        String base = frontendUrl != null ? frontendUrl.trim() : "https://easy-reserve.72-60-158-216.sslip.io";
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/login";
    }

    private String buildResetPasswordUrl(String token) {
        String base = frontendUrl != null ? frontendUrl.trim() : "https://easy-reserve.72-60-158-216.sslip.io";
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/reset-password?token=" + java.net.URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private String escapeHtml(String value) {
        if (value == null) return "";
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
