package by.ticketflow.ai.llm;

import by.ticketflow.ai.prompt.Prompt;

/**
 * Порт языковой модели (паттерн Strategy): реализация выбирается настройкой {@code AI_PROVIDER}.
 */
public interface LlmClient {

    /**
     * @throws LlmException модель недоступна или вернула непригодный ответ транспорта
     */
    LlmResponse complete(Prompt prompt);

    /** Имя провайдера для метрик и поля {@code provider} результата. */
    String provider();

    /** Имя модели. */
    String model();
}
