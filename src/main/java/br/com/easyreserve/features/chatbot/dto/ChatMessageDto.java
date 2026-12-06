package br.com.easyreserve.features.chatbot.dto;

public record ChatMessageDto(
        String role,
        String content
) {
}
