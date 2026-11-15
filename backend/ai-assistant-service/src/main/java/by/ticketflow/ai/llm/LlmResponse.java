package by.ticketflow.ai.llm;

/**
 * Ответ модели: текст и число израсходованных токенов (если провайдер его сообщил).
 */
public record LlmResponse(String content, String model, Integer promptTokens, Integer completionTokens) {
}
