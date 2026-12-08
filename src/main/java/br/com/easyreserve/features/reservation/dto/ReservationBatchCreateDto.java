package br.com.easyreserve.features.reservation.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ReservationBatchCreateDto(
        @NotNull(message = "Workspace é obrigatório")
        UUID workspaceId,

        UUID userId,

        @NotNull(message = "Ambiente é obrigatório")
        UUID environmentId,

        @NotNull(message = "Chave é obrigatória")
        UUID keyId,

        @NotNull(message = "Data inicial é obrigatória")
        LocalDate startDate,

        @NotNull(message = "Data final é obrigatória")
        LocalDate endDate,

        @NotNull(message = "Horário de início é obrigatório")
        LocalTime startTime,

        @NotNull(message = "Horário de término é obrigatório")
        LocalTime endTime,

        @NotEmpty(message = "Selecione ao menos um dia da semana")
        List<Integer> daysOfWeek,

        String purpose,

        Boolean skipConflicts
) {
}
