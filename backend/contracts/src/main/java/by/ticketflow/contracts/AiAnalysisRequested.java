package by.ticketflow.contracts;

import java.util.List;

/**
 * Запрос на ИИ-анализ нового обращения (топик {@link Topics#AI_ANALYSIS_REQUESTED}).
 */
public record AiAnalysisRequested(
        Long ticketId,
        String number,
        String subject,
        String description,
        List<CategoryRef> categories,
        List<String> priorities) {

    /** Активная категория, из которых ИИ выбирает ответ. */
    public record CategoryRef(Long id, String code, String name, String description) {
    }
}
