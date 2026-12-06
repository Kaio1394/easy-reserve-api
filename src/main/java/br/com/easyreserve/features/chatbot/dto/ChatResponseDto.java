package br.com.easyreserve.features.chatbot.dto;

import java.util.List;

public record ChatResponseDto(
        String reply,
        List<String> actionsExecuted,
        boolean dataChanged
) {
}
