package br.com.easyreserve.features.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequestDto(
        @NotBlank(message = "Informe o usuário ou e-mail cadastrado")
        String login
) {
}

