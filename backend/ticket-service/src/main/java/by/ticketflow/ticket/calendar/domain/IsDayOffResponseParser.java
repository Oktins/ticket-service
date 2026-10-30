package by.ticketflow.ticket.calendar.domain;

import by.ticketflow.ticket.common.domain.DayType;
import by.ticketflow.ticket.common.exception.ExternalServiceUnavailableException;

import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/**
 * Разбирает строку isdayoff.ru: по одному символу на день года.
 * {@code 0} и {@code 4} — рабочий день, {@code 1} — нерабочий, {@code 2} — сокращённый.
 * Коды {@code 100}, {@code 101} и {@code 199} означают отказ сервиса.
 */
public final class IsDayOffResponseParser {

    public List<DayType> parse(int year, String body) {
        String value = body == null ? "" : body.trim();
        if (value.equals("100") || value.equals("101") || value.equals("199")) {
            throw new ExternalServiceUnavailableException(messageForCode(value));
        }
        int expected = Year.of(year).length();
        if (value.length() != expected) {
            throw new ExternalServiceUnavailableException(
                    "Ответ isdayoff за " + year + " год имеет длину " + value.length()
                            + ", ожидалось " + expected);
        }
        List<DayType> days = new ArrayList<>(expected);
        for (int i = 0; i < value.length(); i++) {
            days.add(map(value.charAt(i), year));
        }
        return days;
    }

    private static DayType map(char code, int year) {
        return switch (code) {
            case '0', '4' -> DayType.WORKING;
            case '1' -> DayType.NON_WORKING;
            case '2' -> DayType.SHORTENED;
            default -> throw new ExternalServiceUnavailableException(
                    "Неизвестный код дня «" + code + "» в календаре " + year);
        };
    }

    private static String messageForCode(String code) {
        return switch (code) {
            case "100" -> "isdayoff вернул 100: неверная дата";
            case "101" -> "isdayoff вернул 101: нет данных за запрошенный год";
            default -> "isdayoff вернул 199: ошибка сервиса";
        };
    }
}
