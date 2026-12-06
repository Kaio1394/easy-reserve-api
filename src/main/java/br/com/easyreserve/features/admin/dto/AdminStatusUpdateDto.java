package br.com.easyreserve.features.admin.dto;

import jakarta.validation.constraints.NotNull;

public record AdminStatusUpdateDto(
        @NotNull(message = "O status ativo é obrigatório")
        Boolean active
) {
}
