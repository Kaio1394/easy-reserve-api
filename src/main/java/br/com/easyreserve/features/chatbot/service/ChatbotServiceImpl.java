package br.com.easyreserve.features.chatbot.service;

import br.com.easyreserve.common.security.SecurityUtils;
import br.com.easyreserve.features.chatbot.dto.ChatMessageDto;
import br.com.easyreserve.features.chatbot.dto.ChatRequestDto;
import br.com.easyreserve.features.chatbot.dto.ChatResponseDto;
import br.com.easyreserve.features.chatbot.dto.ChatbotStatusDto;
import br.com.easyreserve.features.environment.dto.EnvironmentCreateDto;
import br.com.easyreserve.features.environment.dto.EnvironmentGetDto;
import br.com.easyreserve.features.environment.dto.EnvironmentRecommendationItemDto;
import br.com.easyreserve.features.environment.dto.EnvironmentRecommendationRequestDto;
import br.com.easyreserve.features.environment.dto.EnvironmentUpdateDto;
import br.com.easyreserve.features.environment.service.EnvironmentService;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceCreateDto;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceGetDto;
import br.com.easyreserve.features.environment_resources.dto.EnvironmentResourceUpdateDto;
import br.com.easyreserve.features.environment_resources.service.EnvironmentResourceService;
import br.com.easyreserve.features.key.dto.KeyCreateDto;
import br.com.easyreserve.features.key.dto.KeyGetDto;
import br.com.easyreserve.features.key.dto.KeyUpdateDto;
import br.com.easyreserve.features.key.service.KeyService;
import br.com.easyreserve.features.reservation.dto.ReservationCreateDto;
import br.com.easyreserve.features.reservation.dto.ReservationGetDto;
import br.com.easyreserve.features.reservation.dto.ReservationUpdateDto;
import br.com.easyreserve.features.reservation.enums.ReservationStatus;
import br.com.easyreserve.features.reservation.service.ReservationService;
import br.com.easyreserve.features.user.dto.UserCreateDto;
import br.com.easyreserve.features.user.dto.UserGetDto;
import br.com.easyreserve.features.user.dto.UserUpdateDto;
import br.com.easyreserve.features.user.entity.UserEntity;
import br.com.easyreserve.features.user.enums.Role;
import br.com.easyreserve.features.user.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

@Service
public class ChatbotServiceImpl implements ChatbotService {

    private static final Logger log = LoggerFactory.getLogger(ChatbotServiceImpl.class);
    private static final DateTimeFormatter BR_DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter BR_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Locale PT_BR = new Locale("pt", "BR");
    private static final int MAX_TOOL_ROUNDS = 8;
    private static final int MAX_HISTORY_MESSAGES = 10;

    private final EnvironmentService environmentService;
    private final EnvironmentResourceService environmentResourceService;
    private final KeyService keyService;
    private final ReservationService reservationService;
    private final UserService userService;
    private final ManualKnowledgeService manualKnowledgeService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Value("${app.ai.gemini.api-key:}")
    private String apiKey;

    @Value("${app.ai.gemini.model:gemini-2.5-flash}")
    private String model;

    @Value("${app.ai.gemini.fallback-models:gemini-2.5-flash-lite,gemini-flash-latest}")
    private String fallbackModels;

    @Value("${app.ai.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}")
    private String baseUrl;

    public ChatbotServiceImpl(EnvironmentService environmentService,
                              EnvironmentResourceService environmentResourceService,
                              KeyService keyService,
                              ReservationService reservationService,
                              UserService userService,
                              ManualKnowledgeService manualKnowledgeService,
                              ObjectMapper objectMapper) {
        this.environmentService = environmentService;
        this.environmentResourceService = environmentResourceService;
        this.keyService = keyService;
        this.reservationService = reservationService;
        this.userService = userService;
        this.manualKnowledgeService = manualKnowledgeService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    @Override
    public ChatbotStatusDto getStatus() {
        boolean configured = apiKey != null && !apiKey.isBlank();
        return new ChatbotStatusDto(configured, model);
    }

    @Override
    public ChatResponseDto processMessage(ChatRequestDto request) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("O Assistente Virtual não está configurado no servidor (chave da API ausente).");
        }

        UserEntity currentUser = SecurityUtils.requireCurrentUser();
        UUID workspaceId = SecurityUtils.requireCurrentWorkspaceId();
        String workspaceName = currentUser.getWorkspace() != null ? currentUser.getWorkspace().getName() : "Unidade";

        List<String> actionsExecuted = new ArrayList<>();
        boolean[] dataChanged = {false};

        ArrayNode contents = objectMapper.createArrayNode();

        if (request.history() != null && !request.history().isEmpty()) {
            List<ChatMessageDto> history = request.history();
            int startIdx = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
            for (int i = startIdx; i < history.size(); i++) {
                ChatMessageDto msg = history.get(i);
                if (msg == null || msg.content() == null || msg.content().isBlank()) continue;
                String geminiRole = "assistant".equalsIgnoreCase(msg.role()) || "model".equalsIgnoreCase(msg.role())
                        ? "model"
                        : "user";
                ObjectNode turn = objectMapper.createObjectNode();
                turn.put("role", geminiRole);
                ArrayNode parts = objectMapper.createArrayNode();
                parts.add(objectMapper.createObjectNode().put("text", msg.content()));
                turn.set("parts", parts);
                contents.add(turn);
            }
        }

        ObjectNode userTurn = objectMapper.createObjectNode();
        userTurn.put("role", "user");
        ArrayNode userParts = objectMapper.createArrayNode();
        userParts.add(objectMapper.createObjectNode().put("text", request.message().trim()));
        userTurn.set("parts", userParts);
        contents.add(userTurn);

        String systemPrompt = buildSystemPrompt(currentUser, workspaceName);
        ArrayNode toolsNode = buildToolDeclarations(currentUser);

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            JsonNode responseJson = callGemini(systemPrompt, contents, toolsNode);

            JsonNode candidates = responseJson.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                log.warn("Gemini não retornou candidatos: {}", responseJson);
                return new ChatResponseDto(
                        "Desculpe, não consegui processar sua solicitação agora. Tente reformular a pergunta.",
                        actionsExecuted,
                        dataChanged[0]
                );
            }

            JsonNode modelContent = candidates.get(0).path("content");
            JsonNode parts = modelContent.path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                return new ChatResponseDto(
                        "Não recebi uma resposta do assistente. Por favor, tente novamente.",
                        actionsExecuted,
                        dataChanged[0]
                );
            }

            List<JsonNode> functionCalls = new ArrayList<>();
            StringBuilder textReply = new StringBuilder();

            for (JsonNode part : parts) {
                if (part.has("functionCall")) {
                    functionCalls.add(part.get("functionCall"));
                } else if (part.has("text")) {
                    if (!textReply.isEmpty()) {
                        textReply.append("\n");
                    }
                    textReply.append(part.get("text").asText());
                }
            }

            if (functionCalls.isEmpty()) {
                String finalReply = textReply.toString().trim();
                if (finalReply.isEmpty()) {
                    finalReply = "Pronto! Operação processada.";
                }
                return new ChatResponseDto(finalReply, actionsExecuted, dataChanged[0]);
            }

            // Anexa a resposta do modelo (com os functionCalls) ao histórico da conversa
            contents.add(modelContent);

            // Executa cada ferramenta solicitada pelo Gemini
            ObjectNode functionResponseTurn = objectMapper.createObjectNode();
            functionResponseTurn.put("role", "user");
            ArrayNode responseParts = objectMapper.createArrayNode();

            for (JsonNode fnCall : functionCalls) {
                String fnName = fnCall.path("name").asText();
                JsonNode args = fnCall.path("args");
                log.info("Chatbot executando tool '{}' para workspace {} / usuário {}", fnName, workspaceId, currentUser.getUsername());

                Object toolResult = executeTool(fnName, args, currentUser, workspaceId, actionsExecuted, dataChanged);

                ObjectNode fnResponseWrapper = objectMapper.createObjectNode();
                ObjectNode fnResponse = objectMapper.createObjectNode();
                fnResponse.put("name", fnName);
                ObjectNode responsePayload = objectMapper.createObjectNode();
                responsePayload.set("result", objectMapper.valueToTree(toolResult));
                fnResponse.set("response", responsePayload);
                fnResponseWrapper.set("functionResponse", fnResponse);
                responseParts.add(fnResponseWrapper);
            }

            functionResponseTurn.set("parts", responseParts);
            contents.add(functionResponseTurn);
        }

        return new ChatResponseDto(
                "Concluí as consultas no sistema, mas precisei de muitas etapas. Por favor, confirme o que deseja fazer agora.",
                actionsExecuted,
                dataChanged[0]
        );
    }

    private JsonNode callGemini(String systemPrompt, ArrayNode contents, ArrayNode toolsNode) {
        try {
            ObjectNode payload = objectMapper.createObjectNode();

            ObjectNode sysInst = objectMapper.createObjectNode();
            ArrayNode sysParts = objectMapper.createArrayNode();
            sysParts.add(objectMapper.createObjectNode().put("text", systemPrompt));
            sysInst.set("parts", sysParts);
            payload.set("systemInstruction", sysInst);

            payload.set("contents", contents);
            payload.set("tools", toolsNode);

            ObjectNode genConfig = objectMapper.createObjectNode();
            genConfig.put("temperature", 0.2);
            payload.set("generationConfig", genConfig);

            String requestBody = objectMapper.writeValueAsString(payload);
            String cleanBase = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            String encodedKey = URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8);

            List<String> candidateModels = resolveCandidateModels();
            int lastStatusCode = 0;

            for (int modelIdx = 0; modelIdx < candidateModels.size(); modelIdx++) {
                String currentModel = candidateModels.get(modelIdx);
                int maxAttempts = (modelIdx == 0) ? 2 : 1;

                for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                    String url = cleanBase + "/models/" + currentModel + ":generateContent?key=" + encodedKey;
                    HttpRequest httpRequest = HttpRequest.newBuilder()
                            .uri(URI.create(url))
                            .timeout(Duration.ofSeconds(30))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                            .build();

                    HttpResponse<String> response = httpClient.send(
                            httpRequest,
                            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
                    );
                    lastStatusCode = response.statusCode();

                    if (lastStatusCode < 400) {
                        if (modelIdx > 0) {
                            log.info("Chatbot respondeu usando modelo de fallback '{}'.", currentModel);
                        }
                        return objectMapper.readTree(response.body());
                    }

                    boolean transientError = lastStatusCode == 429
                            || lastStatusCode == 500
                            || lastStatusCode == 502
                            || lastStatusCode == 503
                            || lastStatusCode == 504;

                    if (transientError) {
                        log.warn("Modelo Gemini '{}' indisponível (HTTP {}, tentativa {}/{}): {}",
                                currentModel, lastStatusCode, attempt, maxAttempts, response.body());
                        if (attempt < maxAttempts) {
                            Thread.sleep(1000L * attempt);
                            continue;
                        }
                        // Tenta próximo modelo de fallback
                        break;
                    }

                    log.error("Erro HTTP {} na API Gemini (modelo '{}'): {}", lastStatusCode, currentModel, response.body());
                    throw new RuntimeException(
                            "Não foi possível se comunicar com o assistente de IA no momento (HTTP " + lastStatusCode + ")."
                    );
                }
            }

            if (lastStatusCode == 429) {
                throw new RuntimeException("O limite temporário de mensagens da IA foi atingido. Aguarde alguns segundos e tente novamente.");
            }
            if (lastStatusCode == 503) {
                throw new RuntimeException("Os servidores de IA do Google estão com pico momentâneo de acessos. Aguarde alguns segundos e tente novamente.");
            }
            throw new RuntimeException("Não foi possível se comunicar com o assistente de IA no momento (HTTP " + lastStatusCode + ").");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Consulta ao assistente virtual interrompida. Tente novamente.");
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            log.error("Falha na comunicação com a API Gemini: {}", e.getMessage(), e);
            throw new RuntimeException("Erro ao consultar o assistente virtual. Tente novamente em instantes.");
        }
    }

    private List<String> resolveCandidateModels() {
        LinkedHashSet<String> models = new LinkedHashSet<>();
        if (model != null && !model.isBlank()) {
            models.add(model.trim());
        } else {
            models.add("gemini-2.5-flash");
        }
        if (fallbackModels != null && !fallbackModels.isBlank()) {
            for (String candidate : fallbackModels.split(",")) {
                String trimmed = candidate.trim();
                if (!trimmed.isEmpty()) {
                    models.add(trimmed);
                }
            }
        }
        return new ArrayList<>(models);
    }

    private Object executeTool(
            String fnName,
            JsonNode args,
            UserEntity currentUser,
            UUID workspaceId,
            List<String> actionsExecuted,
            boolean[] dataChanged
    ) {
        try {
            return switch (fnName) {
                case "listar_ambientes" -> toolListEnvironments();
                case "consultar_manual_usuario" -> manualKnowledgeService.searchManual(args.path("topico").asText(""));
                case "verificar_disponibilidade" -> toolCheckAvailability(args);
                case "recomendar_ambiente" -> toolRecommendEnvironment(args, workspaceId);
                case "listar_minhas_reservas" -> toolListReservations(args, currentUser);
                case "criar_reserva" -> {
                    Object res = toolCreateReservation(args, currentUser, workspaceId);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Reserva criada: " + map.get("environmentName"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "cancelar_reserva" -> {
                    Object res = toolCancelReservation(args);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Reserva cancelada");
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "criar_ambiente" -> {
                    Object res = toolCreateEnvironment(args, currentUser, workspaceId);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Ambiente criado: " + map.get("name"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "criar_elemento" -> {
                    Object res = toolCreateCatalogResource(args, currentUser, workspaceId);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Elemento criado: " + map.get("name"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "associar_elemento_ambiente" -> {
                    Object res = toolAssociateResourceToEnvironment(args, currentUser, workspaceId);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Elemento associado: " + map.get("resourceName") + " -> " + map.get("environmentName"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "criar_chave" -> {
                    Object res = toolCreateKey(args, currentUser);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Chave criada: " + map.get("code"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "listar_usuarios" -> toolListUsers(currentUser);
                case "criar_usuario" -> {
                    Object res = toolCreateUser(args, currentUser, workspaceId);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Usuário criado: " + map.get("username"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "atualizar_ambiente" -> {
                    Object res = toolUpdateEnvironment(args, currentUser);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Ambiente atualizado: " + map.get("name"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "atualizar_elemento" -> {
                    Object res = toolUpdateResource(args, currentUser);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Elemento atualizado: " + map.get("name"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "atualizar_chave" -> {
                    Object res = toolUpdateKey(args, currentUser);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Chave atualizada: " + map.get("code"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                case "atualizar_usuario" -> {
                    Object res = toolUpdateUser(args, currentUser);
                    if (res instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get("success"))) {
                        actionsExecuted.add("Usuário atualizado: " + map.get("username"));
                        dataChanged[0] = true;
                    }
                    yield res;
                }
                default -> Map.of("error", "Ferramenta desconhecida: " + fnName);
            };
        } catch (Exception e) {
            log.warn("Erro ao executar tool '{}': {}", fnName, e.getMessage());
            return Map.of("success", false, "error", e.getMessage());
        }
    }

    private Object toolListEnvironments() {
        List<EnvironmentGetDto> envs = environmentService.findAll();
        List<EnvironmentResourceGetDto> resources = environmentResourceService.findAll();
        List<KeyGetDto> keys = keyService.findAll();

        List<Map<String, Object>> result = new ArrayList<>();
        for (EnvironmentGetDto env : envs) {
            List<String> envResources = resources.stream()
                    .filter(r -> env.id().equals(r.environmentId()) && Boolean.TRUE.equals(r.operational()))
                    .map(r -> r.name() + " (" + (r.quantity() != null ? r.quantity() : 1) + "x)")
                    .toList();

            List<Map<String, Object>> envKeys = keys.stream()
                    .filter(k -> env.id().equals(k.environmentId()))
                    .map(k -> Map.<String, Object>of(
                            "keyId", k.id().toString(),
                            "code", k.code(),
                            "availableNow", Boolean.TRUE.equals(k.available())
                    ))
                    .toList();

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", env.id().toString());
            item.put("name", env.name());
            item.put("capacity", env.capacity());
            item.put("description", env.description() != null ? env.description() : "");
            item.put("resources", envResources);
            item.put("keys", envKeys);
            result.add(item);
        }

        List<String> catalogNames = resources.stream()
                .filter(r -> r.environmentId() == null)
                .map(r -> r.name() + " (peso " + r.weight() + ")")
                .toList();

        return Map.of(
                "totalEnvironments", result.size(),
                "environments", result,
                "catalogResources", catalogNames
        );
    }

    private Object toolCheckAvailability(JsonNode args) {
        String dateStr = args.path("date").asText("");
        LocalDate targetDate = dateStr.isBlank() ? LocalDate.now() : parseLocalDate(dateStr);

        String envQuery = args.path("environmentName").asText(args.path("environmentId").asText(""));
        String startStr = args.path("startTime").asText("");
        String endStr = args.path("endTime").asText("");

        LocalDateTime requestedStart = !startStr.isBlank() ? parseLocalDateTime(startStr, targetDate) : null;
        LocalDateTime requestedEnd = !endStr.isBlank() ? parseLocalDateTime(endStr, targetDate) : null;
        if (requestedStart != null && requestedEnd == null) {
            requestedEnd = requestedStart.plusHours(1);
        }

        List<EnvironmentGetDto> allEnvs = environmentService.findAll();
        List<EnvironmentGetDto> filteredEnvs;
        if (envQuery != null && !envQuery.isBlank()) {
            EnvironmentGetDto matched = findEnvironmentByIdOrName(allEnvs, envQuery);
            if (matched == null) {
                return Map.of(
                        "found", false,
                        "message", "Não encontrei nenhum ambiente com o nome '" + envQuery + "'.",
                        "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
                );
            }
            filteredEnvs = List.of(matched);
        } else {
            filteredEnvs = allEnvs;
        }

        List<ReservationGetDto> activeReservations = reservationService.findAll().stream()
                .filter(r -> r.status() == ReservationStatus.ACTIVE)
                .toList();

        LocalDateTime dayStart = targetDate.atTime(LocalTime.of(7, 0));
        LocalDateTime dayEnd = targetDate.atTime(LocalTime.of(22, 0));

        List<Map<String, Object>> envSchedules = new ArrayList<>();
        for (EnvironmentGetDto env : filteredEnvs) {
            List<ReservationGetDto> dayResvs = activeReservations.stream()
                    .filter(r -> env.id().equals(r.environmentId()))
                    .filter(r -> {
                        LocalDateTime s = r.startTime() != null ? r.startTime() : LocalDateTime.now();
                        LocalDateTime e = r.endTime() != null ? r.endTime() : s.plusHours(1);
                        return s.toLocalDate().equals(targetDate) || e.toLocalDate().equals(targetDate)
                                || (!s.toLocalDate().isAfter(targetDate) && !e.toLocalDate().isBefore(targetDate));
                    })
                    .sorted(Comparator.comparing(r -> r.startTime() != null ? r.startTime() : LocalDateTime.now()))
                    .toList();

            List<Map<String, String>> busySlots = new ArrayList<>();
            List<String> freeSlots = new ArrayList<>();
            LocalDateTime cursor = dayStart;

            for (ReservationGetDto rv : dayResvs) {
                LocalDateTime s = rv.startTime() != null ? rv.startTime() : dayStart;
                LocalDateTime e = rv.endTime() != null ? rv.endTime() : s.plusHours(1);

                busySlots.add(Map.of(
                        "start", s.format(BR_DATE_TIME),
                        "end", e.format(BR_DATE_TIME),
                        "user", rv.userName() != null ? rv.userName() : "Usuário",
                        "purpose", rv.purpose() != null ? rv.purpose() : "Sem finalidade informada"
                ));

                if (s.isAfter(cursor) && s.isBefore(dayEnd)) {
                    freeSlots.add(cursor.format(BR_TIME) + " às " + s.format(BR_TIME));
                }
                if (e.isAfter(cursor)) {
                    cursor = e;
                }
            }
            if (cursor.isBefore(dayEnd)) {
                freeSlots.add(cursor.format(BR_TIME) + " às " + dayEnd.format(BR_TIME));
            }

            Map<String, Object> envInfo = new LinkedHashMap<>();
            envInfo.put("environmentId", env.id().toString());
            envInfo.put("environmentName", env.name());
            envInfo.put("capacity", env.capacity());
            envInfo.put("date", targetDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            envInfo.put("busySlots", busySlots);
            envInfo.put("freeSlotsBetween07and22", freeSlots);

            if (requestedStart != null && requestedEnd != null) {
                final LocalDateTime rStart = requestedStart;
                final LocalDateTime rEnd = requestedEnd;
                boolean hasConflict = activeReservations.stream()
                        .filter(r -> env.id().equals(r.environmentId()))
                        .anyMatch(r -> {
                            LocalDateTime es = r.startTime() != null ? r.startTime() : LocalDateTime.now();
                            LocalDateTime ee = r.endTime() != null ? r.endTime() : es.plusHours(1);
                            return rStart.isBefore(ee) && es.isBefore(rEnd);
                        });
                envInfo.put("availableForRequestedSlot", !hasConflict);
                envInfo.put("requestedSlot", rStart.format(BR_DATE_TIME) + " às " + rEnd.format(BR_DATE_TIME));
            }

            envSchedules.add(envInfo);
        }

        return Map.of(
                "dateChecked", targetDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                "schedules", envSchedules
        );
    }

    private Object toolRecommendEnvironment(JsonNode args, UUID workspaceId) {
        List<String> requiredResources = new ArrayList<>();
        JsonNode reqNode = args.path("requiredResources");
        if (reqNode.isArray()) {
            reqNode.forEach(n -> {
                String val = n.asText("").trim();
                if (!val.isEmpty()) requiredResources.add(val);
            });
        }

        Integer minCapacity = args.has("minCapacity") && !args.get("minCapacity").isNull()
                ? args.get("minCapacity").asInt()
                : null;

        LocalDateTime startTime = !args.path("startTime").asText("").isBlank()
                ? parseLocalDateTime(args.path("startTime").asText(), LocalDate.now())
                : null;
        LocalDateTime endTime = !args.path("endTime").asText("").isBlank()
                ? parseLocalDateTime(args.path("endTime").asText(), startTime != null ? startTime.toLocalDate() : LocalDate.now())
                : null;

        EnvironmentRecommendationRequestDto reqDto = new EnvironmentRecommendationRequestDto(
                workspaceId,
                requiredResources,
                null,
                minCapacity,
                startTime,
                endTime
        );

        List<EnvironmentRecommendationItemDto> recs = environmentService.recommend(reqDto);
        return Map.of(
                "totalRecommendations", recs.size(),
                "recommendations", recs
        );
    }

    private Object toolListReservations(JsonNode args, UserEntity currentUser) {
        boolean onlyMine = args.has("onlyMine") ? args.get("onlyMine").asBoolean(true) : true;
        if (currentUser.getRole() == Role.COMMON) {
            onlyMine = true;
        }

        final boolean filterMine = onlyMine;
        List<Map<String, Object>> list = reservationService.findAll().stream()
                .filter(r -> r.status() == ReservationStatus.ACTIVE)
                .filter(r -> !filterMine || currentUser.getId().equals(r.userId()))
                .map(r -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("reservationId", r.id().toString());
                    item.put("environmentName", r.environmentName());
                    item.put("keyCode", r.keyCode());
                    item.put("userName", r.userName());
                    item.put("startTime", r.startTime() != null ? r.startTime().format(BR_DATE_TIME) : "");
                    item.put("endTime", r.endTime() != null ? r.endTime().format(BR_DATE_TIME) : "");
                    item.put("purpose", r.purpose() != null ? r.purpose() : "");
                    item.put("status", r.status().name());
                    return item;
                })
                .toList();

        return Map.of(
                "totalActiveReservations", list.size(),
                "reservations", list
        );
    }

    private Object toolCreateReservation(JsonNode args, UserEntity currentUser, UUID workspaceId) {
        String envIdOrName = args.path("environmentId").asText("");
        if (envIdOrName.isBlank()) {
            envIdOrName = args.path("environmentName").asText("");
        }

        List<EnvironmentGetDto> allEnvs = environmentService.findAll();
        EnvironmentGetDto env = findEnvironmentByIdOrName(allEnvs, envIdOrName);
        if (env == null) {
            return Map.of(
                    "success", false,
                    "error", "Ambiente não encontrado: '" + envIdOrName + "'.",
                    "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
            );
        }

        List<KeyGetDto> envKeys = keyService.findAll().stream()
                .filter(k -> env.id().equals(k.environmentId()))
                .sorted(Comparator.comparing(k -> !Boolean.TRUE.equals(k.available())))
                .toList();

        if (envKeys.isEmpty()) {
            return Map.of(
                    "success", false,
                    "error", "O ambiente '" + env.name() + "' não possui nenhuma chave cadastrada. Solicite ao administrador o cadastro de uma chave."
            );
        }

        UUID keyId = envKeys.get(0).id();
        String keyArg = args.path("keyId").asText("");
        if (!keyArg.isBlank()) {
            for (KeyGetDto k : envKeys) {
                if (k.id().toString().equalsIgnoreCase(keyArg) || k.code().equalsIgnoreCase(keyArg)) {
                    keyId = k.id();
                    break;
                }
            }
        }

        String startStr = args.path("startTime").asText("");
        String endStr = args.path("endTime").asText("");
        if (startStr.isBlank() || endStr.isBlank()) {
            return Map.of(
                    "success", false,
                    "error", "É obrigatório informar a data/hora de início e término da reserva (ex: 2026-12-07T14:00)."
            );
        }

        LocalDateTime startTime = parseLocalDateTime(startStr, LocalDate.now());
        LocalDateTime endTime = parseLocalDateTime(endStr, startTime.toLocalDate());
        String purpose = args.path("purpose").asText("Reserva via Assistente Virtual");

        ReservationCreateDto createDto = new ReservationCreateDto(
                workspaceId,
                env.id(),
                keyId,
                currentUser.getId(),
                purpose,
                startTime,
                endTime
        );

        ReservationGetDto created = reservationService.add(createDto);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("reservationId", created.id().toString());
        resp.put("environmentName", created.environmentName());
        resp.put("keyCode", created.keyCode());
        resp.put("startTime", created.startTime() != null ? created.startTime().format(BR_DATE_TIME) : "");
        resp.put("endTime", created.endTime() != null ? created.endTime().format(BR_DATE_TIME) : "");
        resp.put("purpose", created.purpose() != null ? created.purpose() : "");
        resp.put("emailNotification", "E-mail de confirmação enviado automaticamente para " + currentUser.getEmail());
        return resp;
    }

    private Object toolCancelReservation(JsonNode args) {
        String reservationIdStr = args.path("reservationId").asText("");
        if (reservationIdStr.isBlank()) {
            return Map.of("success", false, "error", "Informe o reservationId da reserva a cancelar.");
        }

        UUID reservationId = UUID.fromString(reservationIdStr.trim());
        ReservationUpdateDto updateDto = new ReservationUpdateDto(
                reservationId,
                null,
                null,
                null,
                ReservationStatus.CANCELLED,
                null
        );

        ReservationGetDto updated = reservationService.update(updateDto);
        return Map.of(
                "success", true,
                "reservationId", updated.id().toString(),
                "environmentName", updated.environmentName(),
                "status", updated.status().name(),
                "message", "Reserva cancelada com sucesso e e-mail de cancelamento disparado."
        );
    }

    private boolean isAdminOrOwner(UserEntity user) {
        return user != null && (user.getRole() == Role.ADMIN || user.getRole() == Role.OWNER);
    }

    private boolean isOwner(UserEntity user) {
        return user != null && user.getRole() == Role.OWNER;
    }

    private Object toolCreateEnvironment(JsonNode args, UserEntity currentUser, UUID workspaceId) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem cadastrar ambientes.");
        }
        String name = args.path("name").asText("").trim();
        if (name.isBlank()) {
            return Map.of("success", false, "error", "Informe o nome do ambiente a ser cadastrado.");
        }
        String description = args.path("description").asText("").trim();
        if (description.isBlank()) {
            description = null;
        }
        Integer capacity = null;
        if (args.has("capacity") && !args.get("capacity").isNull() && args.get("capacity").asInt(0) > 0) {
            capacity = args.get("capacity").asInt();
        }

        EnvironmentGetDto created = environmentService.add(
                new EnvironmentCreateDto(workspaceId, name, description, capacity, null)
        );
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("environmentId", created.id().toString());
        resp.put("name", created.name());
        resp.put("capacity", created.capacity());
        resp.put("description", created.description() != null ? created.description() : "");
        return resp;
    }

    private Object toolCreateCatalogResource(JsonNode args, UserEntity currentUser, UUID workspaceId) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem cadastrar elementos no catálogo.");
        }
        String name = args.path("name").asText("").trim();
        if (name.isBlank()) {
            return Map.of("success", false, "error", "Informe o nome do elemento/recurso.");
        }
        Double weight = args.has("weight") && !args.get("weight").isNull() && args.get("weight").asDouble(0) > 0
                ? args.get("weight").asDouble()
                : 1.0;

        try {
            EnvironmentResourceGetDto created = environmentResourceService.add(
                    new EnvironmentResourceCreateDto(workspaceId, null, name, null, weight, true)
            );
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("success", true);
            resp.put("resourceId", created.id().toString());
            resp.put("name", created.name());
            resp.put("weight", created.weight());
            resp.put("alreadyExisted", false);
            return resp;
        } catch (RuntimeException ex) {
            if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("já está cadastrado")) {
                Map<String, Object> resp = new LinkedHashMap<>();
                resp.put("success", true);
                resp.put("name", name);
                resp.put("alreadyExisted", true);
                resp.put("message", ex.getMessage() + " Ele já pode ser associado normalmente a qualquer ambiente.");
                return resp;
            }
            throw ex;
        }
    }

    private Object toolAssociateResourceToEnvironment(JsonNode args, UserEntity currentUser, UUID workspaceId) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem associar elementos a ambientes.");
        }
        String envQuery = args.path("environmentId").asText("");
        if (envQuery.isBlank()) {
            envQuery = args.path("environmentName").asText("");
        }
        String resourceName = args.path("resourceName").asText(args.path("name").asText("")).trim();
        if (envQuery.isBlank() || resourceName.isBlank()) {
            return Map.of("success", false, "error", "Informe o nome do ambiente e o nome do elemento/recurso a associar.");
        }

        List<EnvironmentGetDto> allEnvs = environmentService.findAll();
        EnvironmentGetDto env = findEnvironmentByIdOrName(allEnvs, envQuery);
        if (env == null) {
            return Map.of(
                    "success", false,
                    "error", "Ambiente não encontrado: '" + envQuery + "'.",
                    "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
            );
        }

        Integer quantity = args.has("quantity") && !args.get("quantity").isNull() && args.get("quantity").asInt(0) > 0
                ? args.get("quantity").asInt()
                : 1;
        Double weight = args.has("weight") && !args.get("weight").isNull() && args.get("weight").asDouble(0) > 0
                ? args.get("weight").asDouble()
                : 1.0;
        Boolean operational = !args.has("operational") || args.get("operational").isNull() || args.get("operational").asBoolean(true);

        EnvironmentResourceGetDto linked = environmentResourceService.add(
                new EnvironmentResourceCreateDto(workspaceId, env.id(), resourceName, quantity, weight, operational)
        );
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("allocationId", linked.id().toString());
        resp.put("environmentId", env.id().toString());
        resp.put("environmentName", env.name());
        resp.put("resourceName", linked.name());
        resp.put("quantity", linked.quantity());
        resp.put("operational", linked.operational());
        return resp;
    }

    private Object toolCreateKey(JsonNode args, UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem cadastrar chaves.");
        }
        String envQuery = args.path("environmentId").asText("");
        if (envQuery.isBlank()) {
            envQuery = args.path("environmentName").asText("");
        }
        String code = args.path("code").asText("").trim();
        if (envQuery.isBlank() || code.isBlank()) {
            return Map.of("success", false, "error", "Informe o ambiente e o código da chave a cadastrar.");
        }

        List<EnvironmentGetDto> allEnvs = environmentService.findAll();
        EnvironmentGetDto env = findEnvironmentByIdOrName(allEnvs, envQuery);
        if (env == null) {
            return Map.of(
                    "success", false,
                    "error", "Ambiente não encontrado: '" + envQuery + "'.",
                    "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
            );
        }

        KeyGetDto created = keyService.add(new KeyCreateDto(env.id(), code));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("keyId", created.id().toString());
        resp.put("code", created.code());
        resp.put("environmentName", env.name());
        resp.put("available", created.available());
        return resp;
    }

    private Object toolListUsers(UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem consultar a lista de usuários pelo chat.");
        }
        List<Map<String, Object>> users = userService.findAll().stream()
                .map(u -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", u.id().toString());
                    item.put("name", u.name());
                    item.put("username", u.username());
                    item.put("email", u.email());
                    item.put("role", u.role() != null ? u.role().name() : "COMMON");
                    item.put("phone", u.phone() != null ? u.phone() : "");
                    return item;
                })
                .toList();
        return Map.of("totalUsers", users.size(), "users", users);
    }

    private Object toolCreateUser(JsonNode args, UserEntity currentUser, UUID workspaceId) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem cadastrar novos usuários.");
        }

        String name = args.path("name").asText("").trim();
        String username = args.path("username").asText("").trim();
        String email = args.path("email").asText("").trim();
        String password = args.path("password").asText("");
        String roleStr = args.path("role").asText("COMMON").trim().toUpperCase();
        String phone = args.path("phone").asText("").trim();
        String cpf = args.path("cpf").asText("").trim();

        if (name.isBlank() || username.isBlank() || email.isBlank()) {
            return Map.of("success", false, "error", "Para cadastrar um usuário, informe pelo menos: nome completo, login (username) e e-mail.");
        }
        if (password.length() < 6) {
            return Map.of("success", false, "error", "Informe uma senha inicial com pelo menos 6 caracteres para o novo usuário.");
        }

        Role targetRole;
        try {
            targetRole = Role.valueOf(roleStr);
        } catch (IllegalArgumentException e) {
            return Map.of("success", false, "error", "Perfil inválido: '" + roleStr + "'. Use COMMON" + (isOwner(currentUser) ? " ou ADMIN." : "."));
        }
        if (targetRole == Role.SUPER_ADMIN || targetRole == Role.OWNER) {
            return Map.of("success", false, "error", "Não é permitido cadastrar usuários com perfil OWNER ou SUPER_ADMIN.");
        }
        if (currentUser.getRole() == Role.ADMIN && targetRole != Role.COMMON && targetRole != Role.PORTARIA) {
            return Map.of("success", false, "error", "Como ADMIN, você pode cadastrar apenas usuários COMMON ou PORTARIA. Não é permitido criar outros usuários ADMIN ou OWNER.");
        }

        try {
            UserGetDto created = userService.add(new UserCreateDto(
                    workspaceId,
                    name,
                    username,
                    password,
                    email,
                    phone.isBlank() ? null : phone,
                    cpf.isBlank() ? null : cpf,
                    targetRole
            ));
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("success", true);
            resp.put("userId", created.id().toString());
            resp.put("name", created.name());
            resp.put("username", created.username());
            resp.put("email", created.email());
            resp.put("role", created.role().name());
            resp.put("emailNotification", "E-mail de boas-vindas disparado para " + created.email());
            return resp;
        } catch (br.com.easyreserve.exception.UserAlreadyExistsException e) {
            return Map.of("success", false, "error", "Já existe um usuário com o login '" + username + "'. Escolha outro username.");
        } catch (br.com.easyreserve.exception.UserAlreadyExistWithEmailException e) {
            return Map.of("success", false, "error", "Já existe um usuário cadastrado com o e-mail '" + email + "'.");
        }
    }

    private Object toolUpdateEnvironment(JsonNode args, UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem atualizar ambientes.");
        }
        String envQuery = args.path("environmentId").asText("");
        if (envQuery.isBlank()) {
            envQuery = args.path("environmentName").asText("");
        }
        if (envQuery.isBlank()) {
            return Map.of("success", false, "error", "Informe o nome ou ID do ambiente que deseja atualizar.");
        }

        List<EnvironmentGetDto> allEnvs = environmentService.findAll();
        EnvironmentGetDto env = findEnvironmentByIdOrName(allEnvs, envQuery);
        if (env == null) {
            return Map.of(
                    "success", false,
                    "error", "Ambiente não encontrado: '" + envQuery + "'.",
                    "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
            );
        }

        String newName = args.has("newName") && !args.get("newName").isNull() && !args.get("newName").asText("").isBlank()
                ? args.get("newName").asText().trim()
                : null;
        String description = args.has("description") && !args.get("description").isNull()
                ? args.get("description").asText().trim()
                : null;
        Integer capacity = null;
        if (args.has("capacity") && !args.get("capacity").isNull()) {
            int cap = args.get("capacity").asInt(0);
            if (cap <= 0) {
                return Map.of("success", false, "error", "A capacidade do ambiente deve ser maior que zero.");
            }
            capacity = cap;
        }

        if (newName == null && description == null && capacity == null) {
            return Map.of("success", false, "error", "Informe pelo menos um campo para atualizar (newName, description ou capacity).");
        }

        EnvironmentGetDto updated = environmentService.update(
                new EnvironmentUpdateDto(env.id(), newName, description, capacity, null, null)
        );
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("environmentId", updated.id().toString());
        resp.put("name", updated.name());
        resp.put("capacity", updated.capacity());
        resp.put("description", updated.description() != null ? updated.description() : "");
        return resp;
    }

    private Object toolUpdateResource(JsonNode args, UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem atualizar elementos/recursos.");
        }
        String resourceName = args.path("resourceName").asText("").trim();
        if (resourceName.isBlank()) {
            return Map.of("success", false, "error", "Informe o nome do elemento/recurso que deseja atualizar.");
        }

        String envQuery = args.path("environmentId").asText("");
        if (envQuery.isBlank()) {
            envQuery = args.path("environmentName").asText("");
        }

        List<EnvironmentResourceGetDto> allResources = environmentResourceService.findAll();
        EnvironmentResourceGetDto target = null;

        if (!envQuery.isBlank()) {
            List<EnvironmentGetDto> allEnvs = environmentService.findAll();
            EnvironmentGetDto env = findEnvironmentByIdOrName(allEnvs, envQuery);
            if (env == null) {
                return Map.of(
                        "success", false,
                        "error", "Ambiente não encontrado: '" + envQuery + "'.",
                        "availableEnvironments", allEnvs.stream().map(EnvironmentGetDto::name).toList()
                );
            }
            String q = resourceName.toLowerCase();
            target = allResources.stream()
                    .filter(r -> env.id().equals(r.environmentId()))
                    .filter(r -> r.name().trim().equalsIgnoreCase(resourceName) || r.name().toLowerCase().contains(q))
                    .findFirst()
                    .orElse(null);
            if (target == null) {
                return Map.of(
                        "success", false,
                        "error", "Elemento '" + resourceName + "' não encontrado no ambiente '" + env.name() + "'."
                );
            }
        } else {
            String q = resourceName.toLowerCase();
            target = allResources.stream()
                    .filter(r -> r.environmentId() == null)
                    .filter(r -> r.name().trim().equalsIgnoreCase(resourceName) || r.name().toLowerCase().contains(q))
                    .findFirst()
                    .orElse(null);
            if (target == null) {
                return Map.of(
                        "success", false,
                        "error", "Elemento '" + resourceName + "' não encontrado no catálogo da unidade."
                );
            }
        }

        String newName = args.has("newName") && !args.get("newName").isNull() && !args.get("newName").asText("").isBlank()
                ? args.get("newName").asText().trim()
                : null;
        Integer quantity = null;
        if (args.has("quantity") && !args.get("quantity").isNull()) {
            int qVal = args.get("quantity").asInt(0);
            if (qVal <= 0) {
                return Map.of("success", false, "error", "A quantidade deve ser maior que zero.");
            }
            quantity = qVal;
        }
        Double weight = null;
        if (args.has("weight") && !args.get("weight").isNull()) {
            double wVal = args.get("weight").asDouble(0);
            if (wVal <= 0) {
                return Map.of("success", false, "error", "O peso deve ser maior que zero.");
            }
            weight = wVal;
        }
        Boolean operational = args.has("operational") && !args.get("operational").isNull()
                ? args.get("operational").asBoolean()
                : null;

        if (newName == null && quantity == null && weight == null && operational == null) {
            return Map.of("success", false, "error", "Informe ao menos um campo para atualizar (newName, weight, quantity ou operational).");
        }

        EnvironmentResourceGetDto updated = environmentResourceService.update(
                new EnvironmentResourceUpdateDto(target.id(), null, newName, quantity, weight, operational, null)
        );
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("id", updated.id().toString());
        resp.put("name", updated.name());
        resp.put("environmentName", updated.environmentName() != null ? updated.environmentName() : "Catálogo");
        resp.put("weight", updated.weight());
        resp.put("quantity", updated.quantity());
        resp.put("operational", updated.operational());
        return resp;
    }

    private Object toolUpdateKey(JsonNode args, UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem atualizar chaves.");
        }
        String keyIdOrCode = args.path("keyId").asText("");
        if (keyIdOrCode.isBlank()) {
            keyIdOrCode = args.path("code").asText("");
        }
        String newCode = args.path("newCode").asText("").trim();
        if (keyIdOrCode.isBlank() || newCode.isBlank()) {
            return Map.of("success", false, "error", "Informe o código atual (ou ID) da chave e o novo código (newCode).");
        }

        String envQuery = args.path("environmentName").asText("");
        UUID filterEnvId = null;
        if (!envQuery.isBlank()) {
            EnvironmentGetDto env = findEnvironmentByIdOrName(environmentService.findAll(), envQuery);
            if (env != null) {
                filterEnvId = env.id();
            }
        }

        final UUID envIdFinal = filterEnvId;
        final String targetQuery = keyIdOrCode.trim();
        KeyGetDto found = keyService.findAll().stream()
                .filter(k -> envIdFinal == null || envIdFinal.equals(k.environmentId()))
                .filter(k -> k.id().toString().equalsIgnoreCase(targetQuery) || k.code().trim().equalsIgnoreCase(targetQuery))
                .findFirst()
                .orElse(null);

        if (found == null) {
            return Map.of("success", false, "error", "Chave não encontrada: '" + targetQuery + "'.");
        }

        KeyGetDto updated = keyService.update(new KeyUpdateDto(found.id(), newCode, null, null));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("success", true);
        resp.put("keyId", updated.id().toString());
        resp.put("code", updated.code());
        resp.put("available", updated.available());
        return resp;
    }

    private Object toolUpdateUser(JsonNode args, UserEntity currentUser) {
        if (!isAdminOrOwner(currentUser)) {
            return Map.of("success", false, "error", "Apenas administradores (ADMIN) ou proprietários (OWNER) podem atualizar usuários.");
        }
        String query = args.path("userId").asText("");
        if (query.isBlank()) query = args.path("username").asText("");
        if (query.isBlank()) query = args.path("email").asText("");
        if (query.isBlank()) query = args.path("name").asText("");

        if (query.isBlank()) {
            return Map.of("success", false, "error", "Informe o login (username), e-mail, nome ou ID do usuário que deseja atualizar.");
        }

        final String q = query.trim().toLowerCase();
        List<UserGetDto> wsUsers = userService.findAll();
        UserGetDto target = wsUsers.stream()
                .filter(u -> u.id().toString().equalsIgnoreCase(q)
                        || (u.username() != null && u.username().equalsIgnoreCase(q))
                        || (u.email() != null && u.email().equalsIgnoreCase(q))
                        || (u.name() != null && u.name().trim().equalsIgnoreCase(q)))
                .findFirst()
                .orElseGet(() -> wsUsers.stream()
                        .filter(u -> u.name() != null && u.name().toLowerCase().contains(q))
                        .findFirst()
                        .orElse(null));

        if (target == null) {
            return Map.of("success", false, "error", "Usuário não encontrado na unidade: '" + query + "'.");
        }

        String newName = args.has("newName") && !args.get("newName").isNull() && !args.get("newName").asText("").isBlank()
                ? args.get("newName").asText().trim() : null;
        String newUsername = args.has("newUsername") && !args.get("newUsername").isNull() && !args.get("newUsername").asText("").isBlank()
                ? args.get("newUsername").asText().trim() : null;
        String newEmail = args.has("newEmail") && !args.get("newEmail").isNull() && !args.get("newEmail").asText("").isBlank()
                ? args.get("newEmail").asText().trim() : null;
        String newPassword = args.has("newPassword") && !args.get("newPassword").isNull() && !args.get("newPassword").asText("").isBlank()
                ? args.get("newPassword").asText() : null;
        String phone = args.has("phone") && !args.get("phone").isNull() ? args.get("phone").asText().trim() : null;
        String cpf = args.has("cpf") && !args.get("cpf").isNull() ? args.get("cpf").asText().trim() : null;

        if (newPassword != null && newPassword.length() < 6) {
            return Map.of("success", false, "error", "A nova senha deve ter pelo menos 6 caracteres.");
        }

        Role newRole = null;
        if (args.has("role") && !args.get("role").isNull() && !args.get("role").asText("").isBlank()) {
            String roleStr = args.get("role").asText().trim().toUpperCase();
            try {
                newRole = Role.valueOf(roleStr);
            } catch (IllegalArgumentException e) {
                return Map.of("success", false, "error", "Perfil inválido: '" + roleStr + "'. Use COMMON" + (isOwner(currentUser) ? " ou ADMIN." : "."));
            }
        }

        if (newName == null && newUsername == null && newEmail == null && newPassword == null
                && phone == null && cpf == null && newRole == null) {
            return Map.of("success", false, "error", "Informe pelo menos um campo para atualizar do usuário.");
        }

        try {
            UserGetDto updated = userService.update(new UserUpdateDto(
                    target.id(),
                    newName,
                    newUsername,
                    newPassword,
                    newEmail,
                    phone,
                    cpf,
                    newRole,
                    null
            ));
            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("success", true);
            resp.put("userId", updated.id().toString());
            resp.put("name", updated.name());
            resp.put("username", updated.username());
            resp.put("email", updated.email());
            resp.put("role", updated.role().name());
            resp.put("phone", updated.phone() != null ? updated.phone() : "");
            return resp;
        } catch (br.com.easyreserve.exception.UserAlreadyExistsException e) {
            return Map.of("success", false, "error", "Já existe outro usuário com o login '" + newUsername + "'.");
        } catch (br.com.easyreserve.exception.UserAlreadyExistWithEmailException e) {
            return Map.of("success", false, "error", "Já existe outro usuário com o e-mail '" + newEmail + "'.");
        }
    }

    private EnvironmentGetDto findEnvironmentByIdOrName(List<EnvironmentGetDto> envs, String query) {
        if (query == null || query.isBlank()) return null;
        String q = query.trim().toLowerCase();
        for (EnvironmentGetDto env : envs) {
            if (env.id().toString().equalsIgnoreCase(q) || env.name().trim().equalsIgnoreCase(q)) {
                return env;
            }
        }
        for (EnvironmentGetDto env : envs) {
            if (env.name().toLowerCase().contains(q) || q.contains(env.name().toLowerCase())) {
                return env;
            }
        }
        return null;
    }

    private LocalDate parseLocalDate(String value) {
        String clean = value.trim();
        if (clean.length() >= 10 && clean.charAt(4) == '-') {
            return LocalDate.parse(clean.substring(0, 10));
        }
        if (clean.length() >= 10 && clean.charAt(2) == '/') {
            return LocalDate.parse(clean.substring(0, 10), DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        }
        return LocalDate.now();
    }

    private LocalDateTime parseLocalDateTime(String value, LocalDate fallbackDate) {
        String clean = value.trim().replace(" ", "T");
        if (clean.length() == 5 && clean.charAt(2) == ':') {
            return LocalDateTime.of(fallbackDate, LocalTime.parse(clean));
        }
        if (clean.length() >= 16 && clean.charAt(4) == '-') {
            String iso = clean.substring(0, Math.min(clean.length(), 19));
            if (iso.length() == 16) {
                return LocalDateTime.parse(iso, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
            }
            return LocalDateTime.parse(iso, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
        if (clean.length() >= 16 && clean.charAt(2) == '/') {
            return LocalDateTime.parse(clean.replace("T", " ").substring(0, 16), BR_DATE_TIME);
        }
        return LocalDateTime.parse(clean);
    }

    private String buildSystemPrompt(UserEntity user, String workspaceName) {
        LocalDateTime now = LocalDateTime.now();
        String dayOfWeek = now.getDayOfWeek().getDisplayName(TextStyle.FULL, PT_BR);
        boolean canManageSpaces = isAdminOrOwner(user);
        boolean canManageUsers = isOwner(user);

        StringBuilder extraCapabilities = new StringBuilder();
        if (canManageSpaces) {
            extraCapabilities.append("""
                    6. Cadastrar e atualizar ambientes/salas (`criar_ambiente`, `atualizar_ambiente` — nome, descrição e capacidade).
                    7. Cadastrar e atualizar elementos/recursos no catálogo ou alocados em salas (`criar_elemento`, `associar_elemento_ambiente`, `atualizar_elemento` — nome, peso, quantidade e status operacional).
                    8. Cadastrar e renomear chaves vinculadas a um ambiente (`criar_chave`, `atualizar_chave`).
                    """);
            if (canManageUsers) {
                extraCapabilities.append("""
                        9. Listar, cadastrar e atualizar usuários da unidade (`listar_usuarios`, `criar_usuario`, `atualizar_usuario`) com perfil COMMON ou ADMIN (nunca OWNER).
                        """);
            } else {
                extraCapabilities.append("""
                        9. Listar, cadastrar e atualizar usuários comuns da unidade (`listar_usuarios`, `criar_usuario`, `atualizar_usuario`, exclusivamente perfil COMMON — não é permitido criar/alterar ADMIN nem OWNER).
                        """);
            }
        }

        StringBuilder extraRules = new StringBuilder();
        if (canManageSpaces) {
            extraRules.append("""
                    - O usuário autenticado tem permissão administrativa para cadastrar ambientes, elementos, associações, chaves e usuários da unidade. Quando ele pedir várias ações em uma única mensagem (ex.: criar um ambiente, criar um elemento e associá-lo ao ambiente), execute TODAS as ferramentas necessárias em sequência!
                    - Ao criar um ambiente sem capacidade ou descrição informadas, crie diretamente com os dados fornecidos (não bloqueie pedindo campos opcionais).
                    """);
            if (canManageUsers) {
                extraRules.append("""
                        - Como o usuário é OWNER, ele pode cadastrar novos usuários (`criar_usuario`) com perfil COMMON ou ADMIN (nunca OWNER nem SUPER_ADMIN). Campos obrigatórios: nome, login (username), e-mail e senha inicial (mínimo 6 caracteres). Se faltar algum campo obrigatório, pergunte de forma objetiva antes de chamar `criar_usuario`.
                        """);
            } else {
                extraRules.append("""
                        - Como o usuário é ADMIN, ele pode cadastrar novos usuários (`criar_usuario`) APENAS com perfil COMMON — recuse educadamente caso peça para criar outro ADMIN ou um OWNER. Campos obrigatórios: nome, login (username), e-mail e senha inicial (mínimo 6 caracteres). Se faltar algum campo obrigatório, pergunte de forma objetiva antes de chamar `criar_usuario`.
                        """);
            }
        }

        return """
                Você é o Assistente Virtual oficial do sistema **Reserva Fácil**, atendendo usuários da unidade "%s".
                Data e hora atual no servidor (America/Sao_Paulo): %s (%s).
                Usuário autenticado: %s (Perfil: %s).

                SUAS CAPACIDADES (sempre use as ferramentas reais disponíveis — nunca invente salas, horários, cadastros ou reservas):
                1. Consultar ambientes, capacidades, recursos e chaves cadastradas (`listar_ambientes`).
                2. Verificar quando uma sala está ocupada ou livre em qualquer data/horário (`verificar_disponibilidade`).
                3. Recomendar o melhor ambiente com base em recursos desejados, pesos configurados e capacidade (`recomendar_ambiente`).
                4. Listar reservas ativas do usuário (`listar_minhas_reservas`).
                5. Criar novas reservas (`criar_reserva`) e cancelar reservas (`cancelar_reserva`).
                %s- Responder dúvidas de uso, passo a passo das telas, jornadas, portaria, QR Codes, relatórios CSV/PDF e perfis usando a documentação oficial do **Manual do Usuário** (`consultar_manual_usuario` e a base de conhecimento abaixo).

                REGRAS IMPORTANTES:
                - Responda sempre em Português do Brasil, de forma clara, objetiva e amigável.
                - Quando o usuário pedir ajuda sobre **como usar o sistema**, onde clicar, como preparar a unidade, como vincular chaves, como operar a portaria, como exportar relatórios ou o que fazer se algo der errado, explique o passo a passo fiel ao Manual do Usuário abaixo e inclua o link direto da seção correspondente do manual online (ex.: `%s/#acoes/05-agendar-reserva`) para que ele possa ver as animações/imagens se desejar.
                - Converta expressões como "hoje", "amanhã", "quarta-feira", "14h às 16h" usando a data/hora atual informada acima no formato ISO `YYYY-MM-DDTHH:mm`.
                - Antes de chamar `criar_reserva`, certifique-se de saber: qual ambiente, data, hora de início e hora de término. Se o usuário já informou todos os dados e pediu explicitamente para reservar ou confirmou, execute `criar_reserva` imediatamente. Se faltar alguma informação (como o horário de término), pergunte de forma objetiva.
                - Antes de chamar `cancelar_reserva`, primeiro consulte `listar_minhas_reservas` para obter o `reservationId` exato e confirme com o usuário se houver mais de uma reserva ativa.
                - Quando uma reserva ou cadastro for realizado com sucesso, apresente um resumo claro do que foi criado.
                %s- Se o usuário pedir alguma ação para a qual o perfil dele não tem permissão, explique gentilmente qual perfil é necessário.

                =======================================================================
                BASE DE CONHECIMENTO OFICIAL — MANUAL DO USUÁRIO (RESERVA FÁCIL)
                Portal completo com animações: %s
                =======================================================================
                %s
                """.formatted(
                workspaceName,
                now.format(BR_DATE_TIME),
                dayOfWeek,
                user.getName(),
                user.getRole().name(),
                extraCapabilities.toString(),
                manualKnowledgeService.getManualBaseUrl(),
                extraRules.toString(),
                manualKnowledgeService.getManualBaseUrl(),
                manualKnowledgeService.getFullPromptSummary()
        );
    }

    private ArrayNode buildToolDeclarations(UserEntity currentUser) {
        ArrayNode toolsWrapper = objectMapper.createArrayNode();
        ObjectNode toolObj = objectMapper.createObjectNode();
        ArrayNode declarations = objectMapper.createArrayNode();

        // 1. listar_ambientes
        declarations.add(buildDeclaration(
                "listar_ambientes",
                "Lista todos os ambientes/salas ativos da unidade com capacidade, recursos disponíveis, chaves e catálogo de recursos.",
                Map.of(),
                List.of()
        ));

        // 1b. consultar_manual_usuario
        declarations.add(buildDeclaration(
                "consultar_manual_usuario",
                "Consulta o Manual do Usuário oficial do Reserva Fácil para responder dúvidas de como usar o sistema, jornadas, telas, portaria, QR Code, relatórios CSV/PDF e solução de problemas.",
                Map.of(
                        "topico", prop("STRING", "Termo ou dúvida a pesquisar no manual (ex: 'vincular chaves', 'portaria', 'exportar pdf', 'preparar unidade'). Se vazio, lista todas as seções.")
                ),
                List.of()
        ));

        // 2. verificar_disponibilidade
        declarations.add(buildDeclaration(
                "verificar_disponibilidade",
                "Verifica horários ocupados e janelas livres de um ambiente específico (ou de todos) em uma data, podendo também checar um intervalo exato.",
                Map.of(
                        "date", prop("STRING", "Data a verificar no formato YYYY-MM-DD (ex: 2026-12-07). Se omitido, usa hoje."),
                        "environmentName", prop("STRING", "Nome ou ID do ambiente (opcional; se omitido, verifica todos os ambientes)."),
                        "startTime", prop("STRING", "Início desejado opcional no formato YYYY-MM-DDTHH:mm."),
                        "endTime", prop("STRING", "Término desejado opcional no formato YYYY-MM-DDTHH:mm.")
                ),
                List.of("date")
        ));

        // 3. recomendar_ambiente
        declarations.add(buildDeclaration(
                "recomendar_ambiente",
                "Usa o motor de recomendação por pesos da unidade para sugerir os melhores ambientes com base em recursos desejados, capacidade mínima e horário.",
                Map.of(
                        "requiredResources", propArray("STRING", "Lista de recursos desejados (ex: ['Projetor', 'Ar-condicionado'])."),
                        "minCapacity", prop("INTEGER", "Capacidade mínima de pessoas desejada (opcional)."),
                        "startTime", prop("STRING", "Início desejado no formato YYYY-MM-DDTHH:mm (opcional)."),
                        "endTime", prop("STRING", "Término desejado no formato YYYY-MM-DDTHH:mm (opcional).")
                ),
                List.of()
        ));

        // 4. listar_minhas_reservas
        declarations.add(buildDeclaration(
                "listar_minhas_reservas",
                "Lista as reservas ativas do usuário logado (ou de toda a unidade se o usuário for ADMIN/OWNER e onlyMine=false).",
                Map.of(
                        "onlyMine", prop("BOOLEAN", "Se true, retorna apenas reservas do usuário atual. Padrão true.")
                ),
                List.of()
        ));

        // 5. criar_reserva
        declarations.add(buildDeclaration(
                "criar_reserva",
                "Cria uma nova reserva de ambiente para o usuário autenticado, selecionando automaticamente uma chave do ambiente e enviando e-mail de confirmação.",
                Map.of(
                        "environmentName", prop("STRING", "Nome ou ID do ambiente a ser reservado."),
                        "startTime", prop("STRING", "Data e hora de início no formato ISO YYYY-MM-DDTHH:mm."),
                        "endTime", prop("STRING", "Data e hora de término no formato ISO YYYY-MM-DDTHH:mm."),
                        "purpose", prop("STRING", "Finalidade ou motivo da reserva (ex: Reunião de equipe, Aula prática)."),
                        "keyId", prop("STRING", "ID ou código da chave (opcional; se omitido, escolhe automaticamente uma chave do ambiente).")
                ),
                List.of("environmentName", "startTime", "endTime")
        ));

        // 6. cancelar_reserva
        declarations.add(buildDeclaration(
                "cancelar_reserva",
                "Cancela uma reserva ativa pelo seu reservationId, liberando o horário e a chave e enviando e-mail de cancelamento.",
                Map.of(
                        "reservationId", prop("STRING", "UUID da reserva a ser cancelada (obtido via listar_minhas_reservas).")
                ),
                List.of("reservationId")
        ));

        // Ferramentas administrativas para ADMIN e OWNER
        if (isAdminOrOwner(currentUser)) {
            declarations.add(buildDeclaration(
                    "criar_ambiente",
                    "Cadastra um novo ambiente/sala na unidade atual.",
                    Map.of(
                            "name", prop("STRING", "Nome do ambiente/sala (ex: Bloco B - Sala 101)."),
                            "description", prop("STRING", "Descrição opcional do ambiente."),
                            "capacity", prop("INTEGER", "Capacidade máxima de pessoas (opcional, número positivo).")
                    ),
                    List.of("name")
            ));

            declarations.add(buildDeclaration(
                    "criar_elemento",
                    "Cadastra um novo elemento/recurso no catálogo global da unidade (ex: Quadro branco, Projetor 4K).",
                    Map.of(
                            "name", prop("STRING", "Nome do elemento/recurso."),
                            "weight", prop("NUMBER", "Peso de importância no motor de recomendação (opcional, padrão 1.0).")
                    ),
                    List.of("name")
            ));

            declarations.add(buildDeclaration(
                    "associar_elemento_ambiente",
                    "Associa (aloca) um elemento/recurso a um ambiente específico. Se o elemento ainda não existir no catálogo, ele é criado automaticamente.",
                    Map.of(
                            "environmentName", prop("STRING", "Nome ou ID do ambiente de destino."),
                            "resourceName", prop("STRING", "Nome do elemento/recurso a associar."),
                            "quantity", prop("INTEGER", "Quantidade do elemento no ambiente (opcional, padrão 1)."),
                            "weight", prop("NUMBER", "Peso do elemento caso precise ser criado no catálogo (opcional, padrão 1.0)."),
                            "operational", prop("BOOLEAN", "Indica se o recurso está operacional (opcional, padrão true).")
                    ),
                    List.of("environmentName", "resourceName")
            ));

            declarations.add(buildDeclaration(
                    "criar_chave",
                    "Cadastra uma nova chave na portaria vinculada a um ambiente específico.",
                    Map.of(
                            "environmentName", prop("STRING", "Nome ou ID do ambiente ao qual a chave pertence."),
                            "code", prop("STRING", "Código identificador da chave (ex: CH-101, Bloco-B-101).")
                    ),
                    List.of("environmentName", "code")
            ));
            declarations.add(buildDeclaration(
                    "listar_usuarios",
                    "Lista os usuários ativos cadastrados na unidade atual.",
                    Map.of(),
                    List.of()
            ));

            declarations.add(buildDeclaration(
                    "criar_usuario",
                    isOwner(currentUser)
                            ? "Cadastra um novo usuário na unidade atual com perfil COMMON ou ADMIN (não permite criar OWNER)."
                            : "Cadastra um novo usuário comum (COMMON) na unidade atual (ADMIN não pode criar ADMIN nem OWNER).",
                    Map.of(
                            "name", prop("STRING", "Nome completo do usuário."),
                            "username", prop("STRING", "Login/nome de usuário único (sem espaços)."),
                            "email", prop("STRING", "Endereço de e-mail válido do usuário."),
                            "password", prop("STRING", "Senha inicial do usuário (mínimo 6 caracteres)."),
                            "role", prop("STRING", isOwner(currentUser)
                                    ? "Perfil do usuário: COMMON ou ADMIN (padrão COMMON; OWNER não é permitido)."
                                    : "Perfil do usuário: somente COMMON."),
                            "phone", prop("STRING", "Telefone opcional do usuário."),
                            "cpf", prop("STRING", "CPF opcional do usuário.")
                    ),
                    List.of("name", "username", "email", "password")
            ));

            declarations.add(buildDeclaration(
                    "atualizar_ambiente",
                    "Atualiza dados de um ambiente existente (como capacidade, nome ou descrição).",
                    Map.of(
                            "environmentName", prop("STRING", "Nome atual ou ID do ambiente a ser atualizado."),
                            "newName", prop("STRING", "Novo nome do ambiente (opcional)."),
                            "description", prop("STRING", "Nova descrição do ambiente (opcional)."),
                            "capacity", prop("INTEGER", "Nova capacidade máxima de pessoas (opcional, número positivo).")
                    ),
                    List.of("environmentName")
            ));

            declarations.add(buildDeclaration(
                    "atualizar_elemento",
                    "Atualiza um elemento/recurso no catálogo (nome, peso) ou um elemento alocado em uma sala específica (quantidade, status operacional).",
                    Map.of(
                            "resourceName", prop("STRING", "Nome atual do elemento/recurso."),
                            "environmentName", prop("STRING", "Nome ou ID do ambiente caso queira atualizar o elemento alocado nessa sala (se omitido, atualiza no catálogo global da unidade)."),
                            "newName", prop("STRING", "Novo nome do elemento (opcional)."),
                            "weight", prop("NUMBER", "Novo peso no motor de recomendação (opcional, para catálogo)."),
                            "quantity", prop("INTEGER", "Nova quantidade do elemento na sala (opcional, quando environmentName for informado)."),
                            "operational", prop("BOOLEAN", "Indica se está operacional (true) ou em manutenção (false) na sala (opcional).")
                    ),
                    List.of("resourceName")
            ));

            declarations.add(buildDeclaration(
                    "atualizar_chave",
                    "Renomeia o código de uma chave existente na portaria.",
                    Map.of(
                            "code", prop("STRING", "Código atual ou ID da chave."),
                            "environmentName", prop("STRING", "Nome do ambiente da chave (opcional, ajuda a desambiguar)."),
                            "newCode", prop("STRING", "Novo código identificador da chave.")
                    ),
                    List.of("code", "newCode")
            ));

            declarations.add(buildDeclaration(
                    "atualizar_usuario",
                    isOwner(currentUser)
                            ? "Atualiza dados de um usuário (COMMON ou ADMIN) da unidade."
                            : "Atualiza dados de um usuário comum (COMMON) da unidade (ADMIN não pode editar ADMIN nem OWNER).",
                    Map.of(
                            "username", prop("STRING", "Login (username), e-mail, nome ou ID do usuário a ser atualizado."),
                            "newName", prop("STRING", "Novo nome completo (opcional)."),
                            "newUsername", prop("STRING", "Novo login (opcional)."),
                            "newEmail", prop("STRING", "Novo e-mail (opcional)."),
                            "newPassword", prop("STRING", "Nova senha com no mínimo 6 caracteres (opcional)."),
                            "phone", prop("STRING", "Novo telefone (opcional)."),
                            "cpf", prop("STRING", "Novo CPF (opcional)."),
                            "role", prop("STRING", isOwner(currentUser)
                                    ? "Novo perfil: COMMON ou ADMIN (opcional; OWNER não permitido)."
                                    : "Perfil mantido como COMMON (ADMIN não pode alterar perfil).")
                    ),
                    List.of("username")
            ));
        }

        toolObj.set("functionDeclarations", declarations);
        toolsWrapper.add(toolObj);
        return toolsWrapper;
    }

    private ObjectNode buildDeclaration(String name, String description, Map<String, ObjectNode> properties, List<String> required) {
        ObjectNode decl = objectMapper.createObjectNode();
        decl.put("name", name);
        decl.put("description", description);

        ObjectNode params = objectMapper.createObjectNode();
        params.put("type", "OBJECT");

        ObjectNode propsNode = objectMapper.createObjectNode();
        properties.forEach(propsNode::set);
        params.set("properties", propsNode);

        if (!required.isEmpty()) {
            ArrayNode reqNode = objectMapper.createArrayNode();
            required.forEach(reqNode::add);
            params.set("required", reqNode);
        }

        decl.set("parameters", params);
        return decl;
    }

    private ObjectNode prop(String type, String description) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("type", type);
        node.put("description", description);
        return node;
    }

    private ObjectNode propArray(String itemType, String description) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("type", "ARRAY");
        node.put("description", description);
        node.set("items", objectMapper.createObjectNode().put("type", itemType));
        return node;
    }
}
