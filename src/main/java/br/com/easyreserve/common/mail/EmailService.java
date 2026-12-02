package br.com.easyreserve.common.mail;

import java.time.LocalDateTime;

public interface EmailService {

    void sendReservationConfirmation(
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
