package br.com.easyreserve.common.mail;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");
    private static final DateTimeFormatter ICS_LOCAL_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter ICS_UTC_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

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
            UUID reservationId,
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose,
            boolean isOngoingNow,
            String pickupPin
    ) {
        String startFormatted = startTime != null ? startTime.format(DATE_TIME_FORMATTER) : "Imediato";
        String endFormatted = endTime != null ? endTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String purposeText = (purpose != null && !purpose.isBlank()) ? escapeHtml(purpose.trim()) : "Não informada";
        boolean hasPin = pickupPin != null && !pickupPin.isBlank();
        String statusText = hasPin
                ? "Confirmada — retire a chave na portaria informando o PIN abaixo"
                : (isOngoingNow
                    ? "Em andamento (chave retirada)"
                    : "Agendada (chave disponível na portaria até o horário)");

        String pinBlockHtml = hasPin
                ? """
                  <div style="margin:18px 0;padding:14px 18px;background-color:#eff6ff;border:1px solid #93c5fd;border-radius:8px;text-align:center;">
                      <div style="font-size:11px;font-weight:700;color:#003366;text-transform:uppercase;letter-spacing:0.6px;margin-bottom:4px;">
                          PIN de Retirada na Portaria
                      </div>
                      <div style="font-size:28px;font-weight:800;font-family:monospace;letter-spacing:8px;color:#002244;">
                          %s
                      </div>
                      <div style="font-size:11px;color:#475569;margin-top:4px;">
                          Informe este código de 4 dígitos ao retirar a chave física na portaria.
                      </div>
                  </div>
                  """.formatted(escapeHtml(pickupPin.trim()))
                : "";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#ecfdf5;color:#047857;border:1px solid #a7f3d0;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        RESERVA CONFIRMADA
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Sua reserva foi registrada com sucesso no sistema. Confira os detalhes abaixo (o convite <strong>.ics</strong> segue em anexo para adicionar à sua agenda):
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
                %s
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
                escapeHtml(statusText),
                pinBlockHtml
        );

        String icsContent = buildIcsContent(
                reservationId,
                "REQUEST",
                "CONFIRMED",
                0,
                workspaceName,
                environmentName,
                keyCode,
                startTime,
                endTime,
                purpose,
                recipientEmail,
                recipientName
        );

        String html = wrapBaseLayout("Confirmação de Agendamento de Ambiente", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Confirmação de Reserva — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "confirmação de reserva",
                icsContent,
                "REQUEST"
        );
    }

    @Async
    @Override
    public void sendBatchReservationConfirmation(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDate startDate,
            LocalDate endDate,
            LocalTime startTime,
            LocalTime endTime,
            String daysSummary,
            String purpose,
            int totalCreated,
            List<String> skippedDates,
            boolean requirePickupPin
    ) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            return;
        }
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");
        String periodText = (startDate != null ? startDate.format(dateFmt) : "—")
                + " até " + (endDate != null ? endDate.format(dateFmt) : "—");
        String timeText = (startTime != null ? startTime.format(timeFmt) : "—")
                + " às " + (endTime != null ? endTime.format(timeFmt) : "—");

        String pinNoteHtml = requirePickupPin
                ? """
                  <div style="margin-top:16px;padding:12px 14px;border-radius:6px;background-color:#fffbeb;border:1px solid #fcd34d;color:#92400e;font-size:13px;">
                      <strong>PIN de Retirada Ativado:</strong> cada data do lote gerou um PIN individual de 4 dígitos, disponível na tela de reservas do sistema para apresentar na portaria.
                  </div>
                  """
                : "";

        String skippedHtml = (skippedDates != null && !skippedDates.isEmpty())
                ? "<p style=\"margin:14px 0 0;font-size:12px;color:#b45309;\"><strong>Datas puladas por conflito ("
                + skippedDates.size() + "):</strong> "
                + escapeHtml(String.join(", ", skippedDates.stream().limit(15).toList()))
                + (skippedDates.size() > 15 ? " ..." : "")
                + "</p>"
                : "";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#ecfdf5;color:#047857;border:1px solid #a7f3d0;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        AGENDAMENTO EM LOTE CONFIRMADO (%d RESERVAS)
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 18px;font-size:14px;line-height:1.5;color:#334155;">
                    Seu agendamento recorrente em lote foi confirmado com sucesso. Confira o resumo abaixo:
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
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Período</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Dias &amp; Horário</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s • %s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Finalidade</td>
                        <td style="padding:10px 14px;">%s</td>
                    </tr>
                </table>
                %s
                %s
                """.formatted(
                totalCreated,
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(environmentName != null ? environmentName : "—"),
                escapeHtml(keyCode != null ? keyCode : "—"),
                escapeHtml(periodText),
                escapeHtml(daysSummary != null ? daysSummary : "—"),
                escapeHtml(timeText),
                escapeHtml(purpose != null && !purpose.isBlank() ? purpose : "Não informada"),
                pinNoteHtml,
                skippedHtml
        );

        String html = wrapBaseLayout("Agendamento em Lote Confirmado", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Agendamento em Lote (" + totalCreated + " datas) — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "confirmação de agendamento em lote",
                null,
                null
        );
    }

    @Async
    @Override
    public void sendOverdueKeyAlert(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
        String startFormatted = startTime != null ? startTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String endFormatted = endTime != null ? endTime.format(DATE_TIME_FORMATTER) : "Não informado";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#fef2f2;color:#b91c1c;border:1px solid #fecaca;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        DEVOLUÇÃO DE CHAVE PENDENTE
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 18px;font-size:14px;line-height:1.5;color:#334155;">
                    O horário da sua reserva já foi encerrado e a chave abaixo ainda consta como <strong>não devolvida na portaria</strong>. Por favor, entregue a chave o quanto antes para liberar o espaço aos próximos usuários:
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
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Chave</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;color:#b91c1c;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Início</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Término Previsto</td>
                        <td style="padding:10px 14px;color:#b91c1c;font-weight:700;">%s</td>
                    </tr>
                </table>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(environmentName != null ? environmentName : "—"),
                escapeHtml(keyCode != null ? keyCode : "—"),
                escapeHtml(startFormatted),
                escapeHtml(endFormatted)
        );

        String html = wrapBaseLayout("Aviso de Devolução de Chave — Portaria", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Devolução de Chave Pendente — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "aviso de devolução de chave atrasada",
                null,
                null
        );
    }

    @Async
    @Override
    public void sendReservationCancellation(
            UUID reservationId,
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

        String icsContent = buildIcsContent(
                reservationId,
                "CANCEL",
                "CANCELLED",
                1,
                workspaceName,
                environmentName,
                keyCode,
                startTime,
                endTime,
                purpose,
                recipientEmail,
                recipientName
        );

        String html = wrapBaseLayout("Cancelamento de Reserva de Ambiente", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Reserva Cancelada — " + (environmentName != null ? environmentName : "Ambiente"),
                html,
                "cancelamento de reserva",
                icsContent,
                "CANCEL"
        );
    }

    @Async
    @Override
    public void sendReservationReminder(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose
    ) {
        String startFormatted = startTime != null ? startTime.format(DATE_TIME_FORMATTER) : "Em breve";
        String endFormatted = endTime != null ? endTime.format(DATE_TIME_FORMATTER) : "Não informado";
        String purposeText = (purpose != null && !purpose.isBlank()) ? escapeHtml(purpose.trim()) : "Não informada";

        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#fffbeb;color:#b45309;border:1px solid #fde68a;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        LEMBRETE — INÍCIO EM BREVE
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Sua reserva está próxima de começar! Passe na portaria para retirar a chave vinculada:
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
                    <tr style="background-color:#fffbeb;">
                        <td style="padding:10px 14px;font-weight:700;color:#92400e;border-bottom:1px solid #e2e8f0;">Chave para Retirada</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;color:#b45309;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Início</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Término</td>
                        <td style="padding:10px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Finalidade</td>
                        <td style="padding:10px 14px;">%s</td>
                    </tr>
                </table>
                <p style="margin:20px 0 0;font-size:12px;color:#64748b;line-height:1.5;">
                    Caso não vá mais utilizar o espaço, lembre-se de cancelar a reserva no sistema para liberar o horário a outros usuários.
                </p>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(environmentName != null ? environmentName : "—"),
                escapeHtml(keyCode != null ? keyCode : "—"),
                escapeHtml(startFormatted),
                escapeHtml(endFormatted),
                purposeText
        );

        String html = wrapBaseLayout("Lembrete de Reserva de Ambiente", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Lembrete: sua reserva em " + (environmentName != null ? environmentName : "Ambiente") + " começa em breve",
                html,
                "lembrete de reserva",
                null,
                null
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
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Bem-vindo(a) ao Reserva Fácil — Seu acesso está pronto!",
                html,
                "boas-vindas / cadastro",
                null,
                null
        );
    }

    @Async
    @Override
    public void sendPendingApprovalRegistrationEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName,
            String workspaceSlug
    ) {
        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#fffbeb;color:#b45309;border:1px solid #fde68a;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        CADASTRO RECEBIDO • AGUARDANDO APROVAÇÃO
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Recebemos a solicitação de credenciamento da unidade <strong>%s</strong> no sistema <strong>Reserva Fácil</strong>. Seu cadastro encontra-se atualmente com status <strong>aguardando aprovação do administrador global</strong>. Assim que for liberado, enviaremos um e-mail confirmando o acesso.
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;border-radius:6px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s (<span style="font-family:monospace;">%s</span>)</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Usuário (Login)</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#fffbeb;">
                        <td style="padding:10px 14px;font-weight:700;color:#92400e;">Status Atual</td>
                        <td style="padding:10px 14px;color:#b45309;font-weight:700;">Pendente de Aprovação do Administrador</td>
                    </tr>
                </table>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(workspaceSlug != null ? workspaceSlug : "—"),
                escapeHtml(username != null ? username : "—")
        );

        String html = wrapBaseLayout("Solicitação de Acesso Recebida", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Reserva Fácil — Cadastro recebido (aguardando aprovação do administrador)",
                html,
                "cadastro pendente de aprovação",
                null,
                null
        );

        String adminNotifyEmail = (supportSender != null && !supportSender.isBlank())
                ? supportSender.trim()
                : "suporte@lksystem.tech";
        String adminHtml = wrapBaseLayout("Nova Solicitação de Aprovação — Super Admin", """
                <p style="margin:0 0 14px;font-size:14px;color:#334155;">
                    Um novo cadastro de unidade/gestor aguarda aprovação no Painel de Administração Global:
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:9px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade</td>
                        <td style="padding:9px 14px;border-bottom:1px solid #e2e8f0;">%s (%s)</td>
                    </tr>
                    <tr>
                        <td style="padding:9px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Solicitante</td>
                        <td style="padding:9px 14px;border-bottom:1px solid #e2e8f0;">%s (@%s)</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:9px 14px;font-weight:700;color:#003366;">E-mail</td>
                        <td style="padding:9px 14px;">%s</td>
                    </tr>
                </table>
                """.formatted(
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(workspaceSlug != null ? workspaceSlug : "—"),
                escapeHtml(recipientName != null ? recipientName : "—"),
                escapeHtml(username != null ? username : "—"),
                escapeHtml(recipientEmail != null ? recipientEmail : "—")
        ));
        sendHtmlEmailWithOptionalIcs(
                adminNotifyEmail,
                "Super Admin",
                "[Aprovação Pendente] Novo cadastro: " + (workspaceName != null ? workspaceName : username),
                adminHtml,
                "alerta de aprovação pendente para admin",
                null,
                null
        );
    }

    @Async
    @Override
    public void sendAccountApprovedEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName
    ) {
        String loginUrl = buildLoginUrl();
        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:#ecfdf5;color:#047857;border:1px solid #a7f3d0;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        ACESSO APROVADO PELO ADMINISTRADOR
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:15px;">Olá, <strong>%s</strong>!</p>
                <p style="margin:0 0 20px;font-size:14px;line-height:1.5;color:#334155;">
                    Seu cadastro e a unidade <strong>%s</strong> foram <strong>aprovados pelo administrador</strong>! Seu acesso ao sistema <strong>Reserva Fácil</strong> já está liberado.
                </p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;border-radius:6px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:10px 14px;font-weight:700;color:#003366;width:36%%;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:10px 14px;font-weight:700;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:10px 14px;font-weight:700;color:#003366;">Usuário (Login)</td>
                        <td style="padding:10px 14px;font-family:monospace;font-weight:700;">%s</td>
                    </tr>
                </table>
                <div style="margin:22px 0 14px;">
                    <a href="%s" style="display:inline-block;background-color:#003366;color:#ffffff;text-decoration:none;font-size:13px;font-weight:700;padding:11px 22px;border-radius:6px;">
                        Acessar o Reserva Fácil Agora
                    </a>
                </div>
                """.formatted(
                escapeHtml(recipientName != null ? recipientName : "Usuário"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(username != null ? username : "—"),
                escapeHtml(loginUrl)
        );

        String html = wrapBaseLayout("Acesso Aprovado e Liberado", contentHtml);
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Reserva Fácil — Seu cadastro foi aprovado! Acesso liberado",
                html,
                "aprovação de cadastro",
                null,
                null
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
        sendHtmlEmailWithOptionalIcs(
                recipientEmail,
                recipientName,
                "Redefinição de Senha — Reserva Fácil",
                html,
                "recuperação de senha",
                null,
                null
        );
    }

    @Async
    @Override
    public void sendBugReportEmail(
            UUID bugId,
            String reporterName,
            String reporterEmail,
            String workspaceName,
            String workspaceSlug,
            String title,
            String category,
            String severity,
            String description,
            String pageUrl
    ) {
        String targetEmail = (supportSender != null && !supportSender.isBlank())
                ? supportSender.trim()
                : "suporte@lksystem.tech";

        String sev = severity != null ? severity.toUpperCase() : "MEDIUM";
        String sevBadgeBg = switch (sev) {
            case "CRITICAL" -> "#fef2f2";
            case "HIGH" -> "#fff7ed";
            case "LOW" -> "#f0fdf4";
            default -> "#fffbeb";
        };
        String sevBadgeColor = switch (sev) {
            case "CRITICAL" -> "#b91c1c";
            case "HIGH" -> "#c2410c";
            case "LOW" -> "#15803d";
            default -> "#b45309";
        };
        String sevLabel = switch (sev) {
            case "CRITICAL" -> "CRÍTICA";
            case "HIGH" -> "ALTA";
            case "LOW" -> "BAIXA";
            default -> "MÉDIA";
        };
        String catLabel = switch (category != null ? category.toUpperCase() : "BUG") {
            case "UI" -> "Interface / Visual";
            case "PERFORMANCE" -> "Lentidão / Performance";
            case "SUGGESTION" -> "Sugestão de Melhoria";
            case "OTHER" -> "Outro";
            default -> "Erro / Bug";
        };

        String nowFormatted = LocalDateTime.now().format(DATE_TIME_FORMATTER);
        String routeDisplay = extractRoutePath(pageUrl);
        String contentHtml = """
                <div style="margin:0 0 18px;">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background-color:%s;color:%s;border:1px solid %s;font-size:11px;font-weight:700;letter-spacing:0.5px;">
                        NOVO CHAMADO DE SUPORTE • GRAVIDADE %s
                    </span>
                </div>
                <p style="margin:0 0 12px;font-size:16px;font-weight:700;color:#003366;">%s</p>
                <table width="100%%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;margin-bottom:18px;">
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:9px 14px;font-weight:700;color:#003366;width:34%%;border-bottom:1px solid #e2e8f0;">Protocolo</td>
                        <td style="padding:9px 14px;font-family:monospace;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:9px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Unidade / Workspace</td>
                        <td style="padding:9px 14px;border-bottom:1px solid #e2e8f0;">%s (<span style="font-family:monospace;">%s</span>)</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:9px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Usuário Reportante</td>
                        <td style="padding:9px 14px;border-bottom:1px solid #e2e8f0;">%s (%s)</td>
                    </tr>
                    <tr>
                        <td style="padding:9px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Categoria</td>
                        <td style="padding:9px 14px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr style="background-color:#f8fafc;">
                        <td style="padding:9px 14px;font-weight:700;color:#003366;border-bottom:1px solid #e2e8f0;">Tela / Rota</td>
                        <td style="padding:9px 14px;font-family:monospace;font-size:12px;border-bottom:1px solid #e2e8f0;">%s</td>
                    </tr>
                    <tr>
                        <td style="padding:9px 14px;font-weight:700;color:#003366;">Data / Hora</td>
                        <td style="padding:9px 14px;">%s</td>
                    </tr>
                </table>
                <div style="background-color:#f8fafc;border:1px solid #cbd5e1;border-radius:6px;padding:14px;">
                    <div style="font-size:11px;font-weight:700;color:#003366;text-transform:uppercase;margin-bottom:6px;">Descrição do Problema</div>
                    <div style="font-size:13px;line-height:1.6;color:#1e293b;white-space:pre-wrap;">%s</div>
                </div>
                """.formatted(
                sevBadgeBg,
                sevBadgeColor,
                sevBadgeColor,
                sevLabel,
                escapeHtml(title),
                bugId != null ? bugId.toString() : "—",
                escapeHtml(workspaceName != null ? workspaceName : "—"),
                escapeHtml(workspaceSlug != null ? workspaceSlug : "—"),
                escapeHtml(reporterName != null ? reporterName : "Usuário"),
                escapeHtml(reporterEmail != null ? reporterEmail : "não informado"),
                escapeHtml(catLabel),
                escapeHtml(routeDisplay),
                escapeHtml(nowFormatted),
                escapeHtml(description)
        );

        String plainText = """
                Reserva Fácil — Novo Chamado de Suporte

                Título: %s
                Protocolo: %s
                Gravidade: %s
                Categoria: %s
                Unidade / Workspace: %s (%s)
                Usuário Reportante: %s (%s)
                Tela / Rota: %s
                Data / Hora: %s

                Descrição:
                %s
                """.formatted(
                title != null ? title : "—",
                bugId != null ? bugId.toString() : "—",
                sevLabel,
                catLabel,
                workspaceName != null ? workspaceName : "—",
                workspaceSlug != null ? workspaceSlug : "—",
                reporterName != null ? reporterName : "Usuário",
                reporterEmail != null ? reporterEmail : "não informado",
                routeDisplay,
                nowFormatted,
                description != null ? description : ""
        );

        String html = wrapBaseLayout("Central de Suporte — LKSystem", contentHtml);

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());

            helper.setFrom(targetEmail, "Reserva Fácil");
            helper.setTo(targetEmail);
            helper.setSubject("Reserva Fácil — Chamado de Suporte (" + sevLabel + "): " + title);
            helper.setText(plainText, html);

            mailSender.send(mimeMessage);
            log.info("E-mail de reporte de bug {} enviado com sucesso para {}.", bugId, targetEmail);
        } catch (Exception e) {
            log.error("Falha ao enviar e-mail de reporte de bug {} para {}: {}", bugId, targetEmail, e.getMessage(), e);
        }
    }

    private String extractRoutePath(String pageUrl) {
        if (pageUrl == null || pageUrl.isBlank()) {
            return "Não informada";
        }
        try {
            java.net.URI uri = java.net.URI.create(pageUrl.trim());
            String path = uri.getPath();
            if (path != null && !path.isBlank()) {
                return uri.getQuery() != null ? path + "?" + uri.getQuery() : path;
            }
        } catch (Exception ignored) {
            // fallback abaixo
        }
        return pageUrl.trim();
    }

    private void sendHtmlEmailWithOptionalIcs(
            String recipientEmail,
            String recipientName,
            String subject,
            String htmlBody,
            String emailType,
            String icsContent,
            String icsMethod
    ) {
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

            if (icsContent != null && !icsContent.isBlank()) {
                byte[] icsBytes = icsContent.getBytes(StandardCharsets.UTF_8);
                String contentType = "text/calendar; charset=UTF-8; method=" + (icsMethod != null ? icsMethod : "REQUEST");
                helper.addAttachment("reserva-facil.ics", new ByteArrayResource(icsBytes), contentType);
            }

            mailSender.send(mimeMessage);
            log.info("E-mail de {} enviado com sucesso para {}.", emailType, recipientEmail);
        } catch (Exception e) {
            log.error("Falha ao enviar e-mail de {} para {}: {}", emailType, recipientEmail, e.getMessage(), e);
        }
    }

    private String buildIcsContent(
            UUID reservationId,
            String method,
            String status,
            int sequence,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose,
            String recipientEmail,
            String recipientName
    ) {
        if (startTime == null) {
            return null;
        }
        LocalDateTime effectiveEnd = endTime != null ? endTime : startTime.plusHours(1);
        String uid = "reservation-" + (reservationId != null ? reservationId : UUID.randomUUID()) + "@easy-reserve.lksystem.tech";
        String dtStamp = ZonedDateTime.now(ZoneId.of("UTC")).format(ICS_UTC_FORMATTER);
        String dtStart = startTime.format(ICS_LOCAL_FORMATTER);
        String dtEnd = effectiveEnd.format(ICS_LOCAL_FORMATTER);

        String envLabel = escapeIcs(environmentName != null ? environmentName : "Ambiente");
        String wsLabel = escapeIcs(workspaceName != null ? workspaceName : "Reserva Fácil");
        String keyLabel = escapeIcs(keyCode != null ? keyCode : "—");
        String purposeLabel = escapeIcs((purpose != null && !purpose.isBlank()) ? purpose.trim() : "Reserva de ambiente");
        String organizer = supportSender != null ? supportSender : "suporte@lksystem.tech";
        String attendeeLine = (recipientEmail != null && !recipientEmail.isBlank())
                ? "ATTENDEE;CN=\"" + escapeIcs(recipientName != null ? recipientName : "Usuário")
                  + "\";ROLE=REQ-PARTICIPANT:mailto:" + recipientEmail.trim() + "\r\n"
                : "";

        return "BEGIN:VCALENDAR\r\n"
                + "PRODID:-//Reserva Facil//Agendamento de Ambientes//PT\r\n"
                + "VERSION:2.0\r\n"
                + "CALSCALE:GREGORIAN\r\n"
                + "METHOD:" + method + "\r\n"
                + "BEGIN:VTIMEZONE\r\n"
                + "TZID:America/Sao_Paulo\r\n"
                + "BEGIN:STANDARD\r\n"
                + "DTSTART:19700101T000000\r\n"
                + "TZOFFSETFROM:-0300\r\n"
                + "TZOFFSETTO:-0300\r\n"
                + "TZNAME:BRT\r\n"
                + "END:STANDARD\r\n"
                + "END:VTIMEZONE\r\n"
                + "BEGIN:VEVENT\r\n"
                + "UID:" + uid + "\r\n"
                + "DTSTAMP:" + dtStamp + "\r\n"
                + "DTSTART;TZID=America/Sao_Paulo:" + dtStart + "\r\n"
                + "DTEND;TZID=America/Sao_Paulo:" + dtEnd + "\r\n"
                + "SEQUENCE:" + sequence + "\r\n"
                + "STATUS:" + status + "\r\n"
                + "SUMMARY:Reserva: " + envLabel + "\r\n"
                + "LOCATION:" + envLabel + " - " + wsLabel + "\r\n"
                + "DESCRIPTION:Unidade: " + wsLabel + "\\nAmbiente: " + envLabel + "\\nChave: " + keyLabel + "\\nFinalidade: " + purposeLabel + "\r\n"
                + "ORGANIZER;CN=\"Reserva Facil\":mailto:" + organizer + "\r\n"
                + attendeeLine
                + "BEGIN:VALARM\r\n"
                + "TRIGGER:-PT30M\r\n"
                + "ACTION:DISPLAY\r\n"
                + "DESCRIPTION:Sua reserva em " + envLabel + " comeca em 30 minutos (Chave: " + keyLabel + ")\r\n"
                + "END:VALARM\r\n"
                + "END:VEVENT\r\n"
                + "END:VCALENDAR\r\n";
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
        return base + "/reset-password?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private String escapeIcs(String value) {
        if (value == null) return "";
        return value
                .replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(",", "\\,")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n");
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
