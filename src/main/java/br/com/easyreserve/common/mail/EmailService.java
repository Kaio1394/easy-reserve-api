package br.com.easyreserve.common.mail;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public interface EmailService {

    void sendReservationConfirmation(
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
    );

    void sendBatchReservationConfirmation(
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
    );

    void sendOverdueKeyAlert(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime
    );

    void sendReservationCancellation(
            UUID reservationId,
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose
    );

    void sendReservationReminder(
            String recipientEmail,
            String recipientName,
            String workspaceName,
            String environmentName,
            String keyCode,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String purpose
    );

    void sendWelcomeEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName,
            String roleName,
            boolean isNewWorkspaceRegistration
    );

    void sendPendingApprovalRegistrationEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName,
            String workspaceSlug
    );

    void sendAccountApprovedEmail(
            String recipientEmail,
            String recipientName,
            String username,
            String workspaceName
    );

    void sendPasswordResetEmail(
            String recipientEmail,
            String recipientName,
            String resetToken
    );

    void sendBugReportEmail(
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
    );
}
