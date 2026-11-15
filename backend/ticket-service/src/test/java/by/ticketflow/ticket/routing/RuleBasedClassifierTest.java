package by.ticketflow.ticket.routing;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier.CategoryRules;
import by.ticketflow.ticket.routing.domain.RuleBasedClassifier.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RuleBasedClassifierTest {

    private static final long ACCESS = 1;
    private static final long NETWORK = 2;
    private static final long EMAIL = 3;
    private static final long BILLING = 6;
    private static final long GENERAL = 8;

    private static final List<CategoryRules> CATEGORIES = List.of(
            new CategoryRules(GENERAL, "GENERAL", Map.of("вопрос", 1, "подскаж", 1)),
            new CategoryRules(BILLING, "BILLING", Map.of("счет", 3, "счёт", 3, "оплат", 3)),
            new CategoryRules(EMAIL, "EMAIL", Map.of("почт", 3, "письм", 2)),
            new CategoryRules(NETWORK, "NETWORK", Map.of("vpn", 3, "сеть", 2, "интернет", 2)),
            new CategoryRules(ACCESS, "ACCESS", Map.of("парол", 3, "вход", 1, "учетн", 2)));

    private final RuleBasedClassifier classifier = new RuleBasedClassifier();

    @Test
    @DisplayName("Оценка — сумма весов ключевых слов, найденных в теме и описании")
    void classify_sumsWeights() {
        Result result = classifier.classify(
                "Не могу выполнить вход", "Забыл пароль, а письмо для сброса не приходит", CATEGORIES, null);

        // ACCESS: вход 1 + парол 3 = 4; EMAIL: письм 2.
        assertThat(result.categoryId()).isEqualTo(ACCESS);
        assertThat(result.score()).isEqualTo(4);
    }

    @Test
    @DisplayName("Регистр не важен, ключевое слово ищется как подстрока")
    void classify_ignoresCaseAndMatchesSubstring() {
        Result result = classifier.classify("VPN", "ИНТЕРНЕТ-соединение рвётся через впн-клиент", CATEGORIES, null);

        assertThat(result.categoryId()).isEqualTo(NETWORK);
        assertThat(result.score()).isEqualTo(5);
    }

    @Test
    @DisplayName("ё приравнивается к е в тексте и в ключевых словах, дубль слова не удваивает вес")
    void classify_normalizesYo() {
        Result withYo = classifier.classify("Счёт", "Пришлите счёт за ноябрь", CATEGORIES, null);
        Result withE = classifier.classify("Счет", "Пришлите счет за ноябрь", CATEGORIES, null);
        Result accountYo = classifier.classify("Учётная запись", "Создайте учётную запись", CATEGORIES, null);

        assertThat(withYo).isEqualTo(new Result(BILLING, Priority.MEDIUM, 3));
        assertThat(withE).isEqualTo(withYo);
        assertThat(accountYo.categoryId()).isEqualTo(ACCESS);
    }

    @Test
    @DisplayName("При равенстве оценок выбирается категория с меньшим id")
    void classify_tie_prefersSmallerId() {
        Result result = classifier.classify("Пароль и почта", "Нужны пароль и почта", CATEGORIES, null);

        // ACCESS: парол 3; EMAIL: почт 3.
        assertThat(result.score()).isEqualTo(3);
        assertThat(result.categoryId()).isEqualTo(ACCESS);
    }

    @Test
    @DisplayName("Нет совпадений и нет подсказки клиента — GENERAL")
    void classify_noMatch_returnsGeneral() {
        Result result = classifier.classify("Странное", "Что-то случилось на рабочем месте", CATEGORIES, null);

        assertThat(result).isEqualTo(new Result(GENERAL, Priority.MEDIUM, 0));
    }

    @Test
    @DisplayName("Нет совпадений — берётся категория, указанная клиентом")
    void classify_noMatch_usesClientHint() {
        Result result = classifier.classify("Странное", "Что-то случилось на рабочем месте", CATEGORIES, BILLING);

        assertThat(result.categoryId()).isEqualTo(BILLING);
        assertThat(result.score()).isZero();
    }

    @Test
    @DisplayName("Совпадение по словам важнее подсказки клиента; неактивная подсказка игнорируется")
    void classify_hintDoesNotOverrideMatch() {
        assertThat(classifier.classify("VPN", "Не подключается vpn", CATEGORIES, BILLING).categoryId()).isEqualTo(NETWORK);
        assertThat(classifier.classify("Странное", "Что-то случилось", CATEGORIES, 999L).categoryId()).isEqualTo(GENERAL);
    }

    @Test
    @DisplayName("Без GENERAL и без совпадений категория не определяется")
    void classify_withoutGeneral_returnsNull() {
        List<CategoryRules> withoutGeneral = CATEGORIES.stream().filter(item -> item.id() != GENERAL).toList();

        assertThat(classifier.classify("Странное", "Что-то случилось", withoutGeneral, null).categoryId()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "Портал не работает у всех сотрудников, CRITICAL",
            "В офисе авария на сервере, CRITICAL",
            "Сервис полностью недоступен, CRITICAL",
            "Простой линии второй час, CRITICAL",
            "Срочно нужен доступ к отчёту, HIGH",
            "Принтер не работает, HIGH",
            "При покупке ошибка оплаты, HIGH",
            "Подскажите график работы, MEDIUM"
    })
    @DisplayName("Маркеры критичности и срочности задают приоритет")
    void classify_priorityMarkers(String description, Priority expected) {
        assertThat(classifier.classify("Тема", description, CATEGORIES, null).priority()).isEqualTo(expected);
    }

    @Test
    @DisplayName("Пустые тема и описание не приводят к ошибке")
    void classify_nullText() {
        assertThat(classifier.classify(null, null, CATEGORIES, null).categoryId()).isEqualTo(GENERAL);
    }
}
