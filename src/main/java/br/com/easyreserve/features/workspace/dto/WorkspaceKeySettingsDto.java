package br.com.easyreserve.features.workspace.dto;

public record WorkspaceKeySettingsDto(
        String keyControlMode,
        Boolean requirePickupPin
) {
}
