package br.com.easyreserve.features.chatbot.service;

import br.com.easyreserve.features.chatbot.dto.ChatRequestDto;
import br.com.easyreserve.features.chatbot.dto.ChatResponseDto;
import br.com.easyreserve.features.chatbot.dto.ChatbotStatusDto;

public interface ChatbotService {
    ChatResponseDto processMessage(ChatRequestDto request);
    ChatbotStatusDto getStatus();
}
