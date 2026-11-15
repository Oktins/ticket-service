package by.ticketflow.ticket.knowledge.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeQueryTest {

    @Test
    @DisplayName("Слова вопроса соединяются через or, без знаков и повторов")
    void toQuery_joinsWordsWithOr() {
        assertThat(KnowledgeSearchService.toQuery("Не могу войти, забыл пароль! Пароль не подходит."))
                .isEqualTo("не or могу or войти or забыл or пароль or подходит");
        assertThat(KnowledgeSearchService.toQuery("VPN-клиент: \"ошибка\" (809) or -сбой"))
                .isEqualTo("vpn or клиент or ошибка or 809 or сбой");
    }

    @Test
    @DisplayName("Пустой текст и одни знаки дают пустой запрос")
    void toQuery_empty() {
        assertThat(KnowledgeSearchService.toQuery(null)).isEmpty();
        assertThat(KnowledgeSearchService.toQuery("  ?! — ")).isEmpty();
        assertThat(KnowledgeSearchService.toQuery("я и в")).isEmpty();
    }
}
