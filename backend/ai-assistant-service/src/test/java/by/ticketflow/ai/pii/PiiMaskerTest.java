package by.ticketflow.ai.pii;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PiiMaskerTest {

    private final PiiMasker masker = new PiiMasker();

    @Test
    @DisplayName("E-mail заменяется на [EMAIL]")
    void mask_email() {
        assertThat(masker.mask("Пишите на ivan.petrov+work@example.by или office@фирма.бел."))
                .isEqualTo("Пишите на [EMAIL] или [EMAIL].");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "+375 29 123-45-67",
            "+375291234567",
            "+375 (29) 123 45 67",
            "8029 1234567",
            "80 29 123 45 67",
            "8 (029) 123-45-67",
            "+7 495 123-45-67",
            "+4915112345678"
    })
    @DisplayName("Телефоны заменяются на [PHONE]")
    void mask_phones(String phone) {
        assertThat(masker.mask("Мой номер " + phone + ", звоните.")).isEqualTo("Мой номер [PHONE], звоните.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "4111111111111111",
            "4111 1111 1111 1111",
            "4111-1111-1111-1111",
            "4000001234567",
            "6304000000000000000"
    })
    @DisplayName("Номера карт заменяются на [CARD]")
    void mask_cards(String card) {
        assertThat(masker.mask("Оплата с карты " + card + " не прошла")).isEqualTo("Оплата с карты [CARD] не прошла");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Обращение TF-000123 всё ещё открыто",
            "Счёт от 16.11.2026 на 1 250,50 руб.",
            "Заказ 2026-11-16 09:30, сумма 12 345 рублей",
            "Договор № 123456789 от 01.02.2025",
            "Версия 10.0.19045, сборка 8000",
            "Осталось 80 000 рублей на счёте",
            "Инвентарный номер 2026-0001-0042"
    })
    @DisplayName("Номера обращений, даты и суммы не изменяются")
    void mask_keepsNonPersonalNumbers(String text) {
        assertThat(masker.mask(text)).isEqualTo(text);
    }

    @Test
    @DisplayName("Несколько видов данных в одном тексте")
    void mask_mixedText() {
        String text = "Клиент anna@mail.ru, тел. +375 44 765-43-21, карта 5555 4444 3333 2222, обращение TF-000777.";

        assertThat(masker.mask(text))
                .isEqualTo("Клиент [EMAIL], тел. [PHONE], карта [CARD], обращение TF-000777.");
    }

    @Test
    @DisplayName("Пустой текст и null возвращаются как есть")
    void mask_emptyInput() {
        assertThat(masker.mask(null)).isNull();
        assertThat(masker.mask("")).isEmpty();
    }
}
