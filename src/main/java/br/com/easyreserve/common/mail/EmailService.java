package br.com.easyreserve.common.mail;

import java.time.LocalDateTime;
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
            boolean isOngoingNow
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

    void sendPasswordResetEmail(
            String recipientEmail,
            String recipientName,
            String resetToken
    );
}
