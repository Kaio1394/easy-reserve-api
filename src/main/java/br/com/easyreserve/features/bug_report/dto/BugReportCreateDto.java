package br.com.easyreserve.features.bug_report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BugReportCreateDto(
        @NotBlank(message = "O título do problema é obrigatório")
        @Size(max = 200, message = "O título deve ter no máximo 200 caracteres")
        String title,

        String category,

        String severity,

        @NotBlank(message = "A descrição detalhada do problema é obrigatória")
        @Size(max = 4000, message = "A descrição deve ter no máximo 4000 caracteres")
        String description,

        @Size(max = 500)
        String pageUrl
) {
}
