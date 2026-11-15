package by.ticketflow.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Настройки ИИ-ассистента.
 *
 * @param provider {@code openrouter} — OpenAI-совместимый API; любое другое значение — {@code mock}
 */
@ConfigurationProperties(prefix = "ticketflow.ai")
public record AiProperties(
        @DefaultValue("mock") String provider,
        @DefaultValue Llm llm,
        @DefaultValue Mock mock,
        @DefaultValue("") String internalApiKey) {

    public static final String OPENROUTER = "openrouter";
    public static final String MOCK = "mock";

    public boolean openrouter() {
        return OPENROUTER.equalsIgnoreCase(provider == null ? "" : provider.trim());
    }

    /**
     * Параметры OpenAI-совместимого API.
     *
     * @param maxTokens     лимит ответа для классификации
     * @param textMaxTokens лимит ответа для черновика и самообслуживания
     * @param maxRetries   число повторов на 429, 5xx и таймаут
     * @param retryBackoff пауза перед первым повтором, затем удваивается
     */
    public record Llm(
            @DefaultValue("https://openrouter.ai/api/v1") String baseUrl,
            @DefaultValue("") String apiKey,
            @DefaultValue("openai/gpt-4o-mini") String model,
            @DefaultValue("400") int maxTokens,
            @DefaultValue("1200") int textMaxTokens,
            @DefaultValue("0.1") double temperature,
            @DefaultValue("5s") Duration connectTimeout,
            @DefaultValue("30s") Duration readTimeout,
            @DefaultValue("2") int maxRetries,
            @DefaultValue("1s") Duration retryBackoff) {
    }

    /** Параметры детерминированного провайдера. */
    public record Mock(@DefaultValue("400") long latencyMs) {
    }
}
