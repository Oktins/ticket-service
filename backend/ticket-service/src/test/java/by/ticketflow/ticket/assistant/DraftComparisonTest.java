package by.ticketflow.ticket.assistant;

import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.DraftComparison;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DraftComparisonTest {

    private static final String DRAFT = "Здравствуйте!\nСбросьте пароль по ссылке «Забыли пароль».\n\nЕсли не помогло, ответьте нам.";

    @Test
    @DisplayName("Тот же текст — ACCEPTED; переводы строк и пробелы по краям правкой не считаются")
    void sameText_accepted() {
        assertThat(DraftComparison.statusFor(DRAFT, DRAFT)).isEqualTo(AiSuggestionStatus.ACCEPTED);
        assertThat(DraftComparison.statusFor(DRAFT, "  " + DRAFT.replace("\n", "\r\n") + "\r\n"))
                .isEqualTo(AiSuggestionStatus.ACCEPTED);
        assertThat(DraftComparison.statusFor(DRAFT, DRAFT.replace('\n', '\r'))).isEqualTo(AiSuggestionStatus.ACCEPTED);
    }

    @Test
    @DisplayName("Любая правка текста — MODIFIED")
    void editedText_modified() {
        assertThat(DraftComparison.statusFor(DRAFT, DRAFT + " Спасибо!")).isEqualTo(AiSuggestionStatus.MODIFIED);
        assertThat(DraftComparison.statusFor(DRAFT, DRAFT.replace("Здравствуйте", "Добрый день")))
                .isEqualTo(AiSuggestionStatus.MODIFIED);
        assertThat(DraftComparison.statusFor(DRAFT, DRAFT.replace("\n\n", "\n"))).isEqualTo(AiSuggestionStatus.MODIFIED);
        assertThat(DraftComparison.statusFor(null, "Текст")).isEqualTo(AiSuggestionStatus.MODIFIED);
    }
}
