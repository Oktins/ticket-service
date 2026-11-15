package by.ticketflow.ai.config;

import by.ticketflow.ai.assist.TextResponseParser;
import by.ticketflow.ai.classification.LlmResponseParser;
import by.ticketflow.ai.llm.LlmClient;
import by.ticketflow.ai.llm.MockLlmClient;
import by.ticketflow.ai.llm.OpenAiCompatibleLlmClient;
import by.ticketflow.ai.pii.PiiMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Выбор реализации {@link LlmClient} по настройке {@code AI_PROVIDER} (паттерн Strategy).
 */
@Slf4j
@Configuration
public class LlmConfig {

    @Bean
    public LlmClient llmClient(AiProperties properties) {
        if (properties.openrouter()) {
            AiProperties.Llm llm = properties.llm();
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(llm.connectTimeout());
            factory.setReadTimeout(llm.readTimeout());
            RestClient restClient = RestClient.builder()
                    .baseUrl(trimTrailingSlash(llm.baseUrl()))
                    .requestFactory(factory)
                    .build();
            log.info("LLM provider: openrouter, model {}", llm.model());
            return new OpenAiCompatibleLlmClient(restClient, llm);
        }
        log.info("LLM provider: mock");
        return new MockLlmClient(properties.mock().latencyMs());
    }

    @Bean
    public PiiMasker piiMasker() {
        return new PiiMasker();
    }

    @Bean
    public TextResponseParser textResponseParser() {
        return new TextResponseParser();
    }

    @Bean
    public LlmResponseParser llmResponseParser() {
        return new LlmResponseParser();
    }

    private static String trimTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
