package by.ticketflow.ai.classification;

/**
 * Проверенный результат классификации обращения.
 */
public record ClassificationResult(
        Long categoryId,
        String categoryCode,
        String priority,
        String sentiment,
        String summary,
        double confidence) {
}
