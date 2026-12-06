package br.com.easyreserve.features.chatbot.dto;

public record ChatbotStatusDto(
        boolean enabled,
        String model
) {
}
