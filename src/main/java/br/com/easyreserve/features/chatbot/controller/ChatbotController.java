package br.com.easyreserve.features.chatbot.controller;

import br.com.easyreserve.features.chatbot.dto.ChatRequestDto;
import br.com.easyreserve.features.chatbot.dto.ChatResponseDto;
import br.com.easyreserve.features.chatbot.dto.ChatbotStatusDto;
import br.com.easyreserve.features.chatbot.service.ChatbotService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("api/v1/chatbot")
public class ChatbotController {

    private final ChatbotService chatbotService;

    public ChatbotController(ChatbotService chatbotService) {
        this.chatbotService = chatbotService;
    }

    @GetMapping("/status")
    public ResponseEntity<ChatbotStatusDto> status() {
        return ResponseEntity.ok(chatbotService.getStatus());
    }

    @PostMapping("/message")
    public ResponseEntity<ChatResponseDto> sendMessage(@Valid @RequestBody ChatRequestDto request) {
        return ResponseEntity.ok(chatbotService.processMessage(request));
    }
}
