package by.ticketflow.ticket.assistant.domain;

/**
 * Сравнение отправленного комментария с черновиком ИИ: совпал текст — черновик принят как есть
 * ({@code ACCEPTED}), иначе сотрудник его изменил ({@code MODIFIED}). Различия в переводах строк
 * и пробелы по краям не считаются правкой.
 */
public final class DraftComparison {

    private DraftComparison() {
    }

    public static AiSuggestionStatus statusFor(String draft, String sent) {
        return normalize(draft).equals(normalize(sent)) ? AiSuggestionStatus.ACCEPTED : AiSuggestionStatus.MODIFIED;
    }

    static String normalize(String text) {
        return text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').trim();
    }
}
