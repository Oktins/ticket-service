package by.ticketflow.ticket.sla.domain;

import by.ticketflow.ticket.common.domain.DayType;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Расчёт сроков SLA в рабочих минутах по производственному календарю (алгоритм 2).
 * <p>
 * Рабочее окно обычного дня — 09:00–18:00, сокращённого — 09:00–17:00, часовой пояс Europe/Minsk.
 * Нерабочий день пропускается целиком. Момент вне окна переносится к ближайшему открытию.
 * <p>
 * {@link #addBusinessMinutes(Instant, long)} прибавляет к старту заданное число рабочих минут.
 * {@link #businessMinutesBetween(Instant, Instant)} считает рабочие минуты между двумя моментами
 * (пауза SLA и отчёты). Секунды отбрасываются: расчёт идёт целыми минутами.
 */
public final class SlaCalculator {

    public static final ZoneId MINSK = ZoneId.of("Europe/Minsk");
    private static final LocalTime OPEN = LocalTime.of(9, 0);
    private static final LocalTime CLOSE_FULL = LocalTime.of(18, 0);
    private static final LocalTime CLOSE_SHORT = LocalTime.of(17, 0);
    private static final int GUARD_DAYS = 4000;

    private final BusinessDayClassifier days;

    public SlaCalculator(BusinessDayClassifier days) {
        this.days = days;
    }

    /**
     * Возвращает момент, который наступает через {@code minutes} рабочих минут после {@code start}.
     * Ноль минут возвращает исходный момент. Отрицательное значение недопустимо.
     */
    public Instant addBusinessMinutes(Instant start, long minutes) {
        if (minutes < 0) {
            throw new IllegalArgumentException("Число рабочих минут не может быть отрицательным");
        }
        ZonedDateTime cursor = start.atZone(MINSK).withSecond(0).withNano(0);
        if (minutes == 0) {
            return cursor.toInstant();
        }
        long remaining = minutes;
        for (int step = 0; step < GUARD_DAYS && remaining > 0; step++) {
            LocalDate date = cursor.toLocalDate();
            DayType dayType = days.dayType(date);
            if (dayType == DayType.NON_WORKING) {
                cursor = nextDay(date);
                continue;
            }
            ZonedDateTime open = date.atTime(OPEN).atZone(MINSK);
            ZonedDateTime close = date.atTime(close(dayType)).atZone(MINSK);
            if (cursor.isBefore(open)) {
                cursor = open;
            }
            if (!cursor.isBefore(close)) {
                cursor = nextDay(date);
                continue;
            }
            long available = Duration.between(cursor, close).toMinutes();
            if (remaining <= available) {
                return cursor.plusMinutes(remaining).toInstant();
            }
            remaining -= available;
            cursor = nextDay(date);
        }
        throw new IllegalStateException("Расчёт SLA не сошёлся за " + GUARD_DAYS + " дней");
    }

    /**
     * Сумма пересечений интервала {@code [from, to)} с рабочими окнами.
     * Если {@code to} не позже {@code from}, результат равен нулю.
     */
    public long businessMinutesBetween(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) {
            return 0;
        }
        ZonedDateTime start = from.atZone(MINSK);
        ZonedDateTime end = to.atZone(MINSK);
        long total = 0;
        LocalDate date = start.toLocalDate();
        LocalDate last = end.toLocalDate();
        int guard = 0;
        while (!date.isAfter(last)) {
            if (++guard > GUARD_DAYS) {
                throw new IllegalStateException("Подсчёт рабочих минут не сошёлся");
            }
            DayType dayType = days.dayType(date);
            if (dayType != DayType.NON_WORKING) {
                ZonedDateTime open = date.atTime(OPEN).atZone(MINSK);
                ZonedDateTime close = date.atTime(close(dayType)).atZone(MINSK);
                ZonedDateTime sliceStart = start.isAfter(open) ? start : open;
                ZonedDateTime sliceEnd = end.isBefore(close) ? end : close;
                if (sliceStart.isBefore(sliceEnd)) {
                    total += Duration.between(sliceStart, sliceEnd).toMinutes();
                }
            }
            date = date.plusDays(1);
        }
        return total;
    }

    /**
     * Считает N следующих рабочих дней, сохраняя местное время. Старт вне рабочего окна
     * нормализуется к ближайшему открытию. В сокращённый целевой день срок ограничен закрытием.
     */
    public Instant addBusinessDays(Instant start, int count) {
        if (count < 0 || count >= GUARD_DAYS) {
            throw new IllegalArgumentException("Недопустимое число рабочих дней");
        }
        ZonedDateTime local = start.atZone(MINSK);
        LocalDate date = local.toLocalDate();
        LocalTime time = local.toLocalTime();
        boolean baselineFound = false;
        for (int step = 0; step < GUARD_DAYS; step++, date = date.plusDays(1)) {
            DayType type = days.dayType(date);
            if (type == DayType.NON_WORKING) {
                continue;
            }
            if (!baselineFound) {
                if (date.equals(local.toLocalDate()) && !time.isBefore(OPEN) && time.isBefore(close(type))) {
                    baselineFound = true;
                } else if (!date.equals(local.toLocalDate())) {
                    baselineFound = true;
                    time = OPEN;
                }
                if (baselineFound && count == 0) {
                    return date.atTime(time).atZone(MINSK).toInstant();
                }
            } else if (--count == 0) {
                LocalTime due = time.isAfter(close(type)) ? close(type) : time;
                return date.atTime(due).atZone(MINSK).toInstant();
            }
        }
        throw new IllegalStateException("Расчёт рабочих дней не сошёлся");
    }

    private static LocalTime close(DayType dayType) {
        return dayType == DayType.SHORTENED ? CLOSE_SHORT : CLOSE_FULL;
    }

    private static ZonedDateTime nextDay(LocalDate date) {
        return date.plusDays(1).atStartOfDay(MINSK);
    }
}
