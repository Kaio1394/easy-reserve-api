package br.com.easyreserve.features.chatbot.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.text.Normalizer;
import java.util.*;

@Component
public class ManualKnowledgeService {

    private static final Logger log = LoggerFactory.getLogger(ManualKnowledgeService.class);

    public record ManualSection(
            String slug,
            String group,
            String title,
            String url,
            String content
    ) {
    }

    private final ObjectMapper objectMapper;

    @Value("${app.manual.url:https://easy-reserve-manual.72-60-158-216.sslip.io}")
    private String manualBaseUrl;

    private List<ManualSection> sections = List.of();
    private String fullPromptSummary = "";

    public ManualKnowledgeService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        ClassPathResource resource = new ClassPathResource("manual/user-manual.json");
        if (!resource.exists()) {
            log.warn("Arquivo manual/user-manual.json não encontrado no classpath.");
            return;
        }

        try (InputStream is = resource.getInputStream()) {
            List<ManualSection> loaded = objectMapper.readValue(is, new TypeReference<>() {
            });
            String cleanBase = normalizeBaseUrl(manualBaseUrl);

            List<ManualSection> normalized = new ArrayList<>();
            StringBuilder sb = new StringBuilder();
            for (ManualSection s : loaded) {
                String sectionUrl = cleanBase + "/#" + s.slug();
                String updatedContent = s.content()
                        .replace("https://easy-reserve.72-60-158-216.sslip.io/manual/#", cleanBase + "/#");
                ManualSection sec = new ManualSection(s.slug(), s.group(), s.title(), sectionUrl, updatedContent);
                normalized.add(sec);

                sb.append("\n--- SEÇÃO DO MANUAL: ").append(sec.title())
                        .append(" (Link: ").append(sec.url()).append(") ---\n")
                        .append(sec.content()).append("\n");
            }

            this.sections = Collections.unmodifiableList(normalized);
            this.fullPromptSummary = sb.toString();
            log.info("Base de conhecimento do Manual do Usuário carregada com {} seções.", sections.size());
        } catch (Exception e) {
            log.error("Falha ao carregar manual/user-manual.json: {}", e.getMessage(), e);
        }
    }

    public String getManualBaseUrl() {
        return normalizeBaseUrl(manualBaseUrl);
    }

    public String getFullPromptSummary() {
        return fullPromptSummary;
    }

    public Map<String, Object> searchManual(String query) {
        if (sections.isEmpty()) {
            return Map.of(
                    "found", false,
                    "manualUrl", getManualBaseUrl(),
                    "message", "A base do manual não está carregada no momento."
            );
        }

        if (query == null || query.isBlank()) {
            List<Map<String, String>> allTopics = sections.stream()
                    .map(s -> Map.of(
                            "slug", s.slug(),
                            "group", s.group(),
                            "title", s.title(),
                            "url", s.url(),
                            "content", s.content()
                    ))
                    .toList();
            return Map.of(
                    "found", true,
                    "manualUrl", getManualBaseUrl(),
                    "sections", allTopics
            );
        }

        String normQuery = normalizeText(query);
        String[] tokens = Arrays.stream(normQuery.split("\\s+"))
                .filter(t -> t.length() >= 2)
                .toArray(String[]::new);

        List<Map<String, Object>> scored = new ArrayList<>();
        for (ManualSection s : sections) {
            String normTitle = normalizeText(s.title());
            String normSlug = normalizeText(s.slug());
            String normContent = normalizeText(s.content());

            int score = 0;
            if (normTitle.contains(normQuery) || normSlug.contains(normQuery)) {
                score += 15;
            }
            if (normContent.contains(normQuery)) {
                score += 8;
            }
            for (String token : tokens) {
                if (normTitle.contains(token)) score += 5;
                if (normSlug.contains(token)) score += 4;
                if (normContent.contains(token)) score += 2;
            }

            if (score > 0) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("score", score);
                entry.put("slug", s.slug());
                entry.put("group", s.group());
                entry.put("title", s.title());
                entry.put("url", s.url());
                entry.put("content", s.content());
                scored.add(entry);
            }
        }

        scored.sort((a, b) -> Integer.compare((Integer) b.get("score"), (Integer) a.get("score")));

        List<Map<String, Object>> topMatches = scored.isEmpty()
                ? sections.stream().map(s -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("slug", s.slug());
                    m.put("group", s.group());
                    m.put("title", s.title());
                    m.put("url", s.url());
                    m.put("content", s.content());
                    return m;
                }).toList()
                : scored.subList(0, Math.min(4, scored.size()));

        return Map.of(
                "found", !scored.isEmpty(),
                "manualUrl", getManualBaseUrl(),
                "matches", topMatches
        );
    }

    private String normalizeBaseUrl(String url) {
        if (url == null || url.isBlank()) {
            return "https://easy-reserve-manual.72-60-158-216.sslip.io";
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private String normalizeText(String input) {
        if (input == null) return "";
        String nfd = Normalizer.normalize(input, Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
