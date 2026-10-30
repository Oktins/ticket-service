package by.ticketflow.ticket.sla.domain;

import by.ticketflow.ticket.common.domain.DayType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SlaCalculatorTest {

    private static final ZoneId MINSK = SlaCalculator.MINSK;

    @Test
    @DisplayName("Пятница 17:30 + 60 минут — понедельник 09:30")
    void addBusinessMinutes_fridayEvening_movesToMonday() {
        LocalDate friday = LocalDate.of(2026, 3, 6);
        SlaCalculator calculator = calculator(Map.of(
                friday, DayType.WORKING,
                friday.plusDays(1), DayType.NON_WORKING,
                friday.plusDays(2), DayType.NON_WORKING,
                friday.plusDays(3), DayType.WORKING));

        Instant result = calculator.addBusinessMinutes(at(friday, 17, 30), 60);

        assertThat(result).isEqualTo(at(friday.plusDays(3), 9, 30));
    }

    @Test
    @DisplayName("Сокращённый день 16:30 + 60 минут переносит остаток на следующий рабочий день")
    void addBusinessMinutes_shortenedBeforeHoliday_movesToNextWorkingDay() {
        LocalDate shortened = LocalDate.of(2026, 3, 6);
        LocalDate holiday = shortened.plusDays(1);
        LocalDate next = shortened.plusDays(2);
        SlaCalculator calculator = calculator(Map.of(
                shortened, DayType.SHORTENED,
                holiday, DayType.NON_WORKING,
                next, DayType.WORKING));

        Instant result = calculator.addBusinessMinutes(at(shortened, 16, 30), 60);

        assertThat(result).isEqualTo(at(next, 9, 30));
    }

    @Test
    @DisplayName("Старт в выходной переносится на открытие следующего рабочего дня")
    void addBusinessMinutes_startOnWeekend_startsNextWorkingMorning() {
        LocalDate saturday = LocalDate.of(2026, 3, 7);
        SlaCalculator calculator = calculator(Map.of(
                saturday, DayType.NON_WORKING,
                saturday.plusDays(1), DayType.NON_WORKING,
                saturday.plusDays(2), DayType.WORKING));

        Instant result = calculator.addBusinessMinutes(at(saturday, 12, 0), 60);

        assertThat(result).isEqualTo(at(saturday.plusDays(2), 10, 0));
    }

    @Test
    @DisplayName("Старт до 09:00 считается от открытия окна")
    void addBusinessMinutes_beforeOpening_startsAtNine() {
        LocalDate day = LocalDate.of(2026, 3, 4);
        SlaCalculator calculator = calculator(Map.of(day, DayType.WORKING));

        Instant result = calculator.addBusinessMinutes(at(day, 8, 15), 30);

        assertThat(result).isEqualTo(at(day, 9, 30));
    }

    @Test
    @DisplayName("Пауза с пятницы 17:00 до понедельника 10:00 — 120 рабочих минут")
    void businessMinutesBetween_pauseAcrossWeekend_countsOnlyWorkingWindows() {
        LocalDate friday = LocalDate.of(2026, 3, 6);
        SlaCalculator calculator = calculator(Map.of(
                friday, DayType.WORKING,
                friday.plusDays(1), DayType.NON_WORKING,
                friday.plusDays(2), DayType.NON_WORKING,
                friday.plusDays(3), DayType.WORKING));

        long minutes = calculator.businessMinutesBetween(at(friday, 17, 0), at(friday.plusDays(3), 10, 0));

        assertThat(minutes).isEqualTo(120);
    }

    @Test
    void addBusinessMinutes_exactlyAtClosing_rollsToNextWorkingDay() {
        LocalDate day = LocalDate.of(2026, 3, 4);
        SlaCalculator calculator = calculator(Map.of(day, DayType.WORKING, day.plusDays(1), DayType.WORKING));

        assertThat(calculator.addBusinessMinutes(at(day, 18, 0), 30)).isEqualTo(at(day.plusDays(1), 9, 30));
    }

    @Test
    void addBusinessMinutes_exactlyAtOpening_staysInWindow() {
        LocalDate day = LocalDate.of(2026, 3, 4);
        SlaCalculator calculator = calculator(Map.of(day, DayType.WORKING));

        assertThat(calculator.addBusinessMinutes(at(day, 9, 0), 60)).isEqualTo(at(day, 10, 0));
    }

    @Test
    void addBusinessMinutes_zero_returnsStartWithoutSeconds() {
        LocalDate day = LocalDate.of(2026, 3, 4);
        SlaCalculator calculator = calculator(Map.of(day, DayType.WORKING));
        Instant start = ZonedDateTime.of(day, LocalTime.of(11, 15, 45), MINSK).toInstant();

        assertThat(calculator.addBusinessMinutes(start, 0)).isEqualTo(at(day, 11, 15));
    }

    @Test
    void addBusinessMinutes_shortenedExactHour_endsAtSeventeen() {
        LocalDate day = LocalDate.of(2026, 3, 4);
        SlaCalculator calculator = calculator(Map.of(day, DayType.SHORTENED));

        assertThat(calculator.addBusinessMinutes(at(day, 16, 0), 60)).isEqualTo(at(day, 17, 0));
    }

    @Test
    void addBusinessMinutes_spansTwoWorkingDays() {
        LocalDate monday = LocalDate.of(2026, 3, 9);
        SlaCalculator calculator = calculator(Map.of(monday, DayType.WORKING, monday.plusDays(1), DayType.WORKING));

        assertThat(calculator.addBusinessMinutes(at(monday, 17, 0), 120)).isEqualTo(at(monday.plusDays(1), 10, 0));
    }

    private static SlaCalculator calculator(Map<LocalDate, DayType> days) {
        Map<LocalDate, DayType> known = new HashMap<>(days);
        return new SlaCalculator(date -> known.getOrDefault(date, DayType.WORKING));
    }

    private static Instant at(LocalDate date, int hour, int minute) {
        return ZonedDateTime.of(date, LocalTime.of(hour, minute), MINSK).toInstant();
    }
}
