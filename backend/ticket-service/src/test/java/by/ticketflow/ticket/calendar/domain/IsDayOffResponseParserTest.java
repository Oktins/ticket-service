package by.ticketflow.ticket.calendar.domain;

import by.ticketflow.ticket.common.domain.DayType;
import by.ticketflow.ticket.common.exception.ExternalServiceUnavailableException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IsDayOffResponseParserTest {

    private final IsDayOffResponseParser parser = new IsDayOffResponseParser();

    @Test
    void parse_workingShortenedHolidayAndSpecial_mapsCodes() {
        String body = "0".repeat(362) + "124";
        List<DayType> days = parser.parse(2025, body);

        assertThat(days).hasSize(365);
        assertThat(days.get(362)).isEqualTo(DayType.NON_WORKING);
        assertThat(days.get(363)).isEqualTo(DayType.SHORTENED);
        assertThat(days.get(364)).isEqualTo(DayType.WORKING);
    }

    @Test
    void parse_leapYear_expects366Days() {
        assertThat(parser.parse(2024, "0".repeat(366))).hasSize(366);
    }

    @Test
    void parse_serviceCodes_areUnavailable() {
        assertThatThrownBy(() -> parser.parse(2026, "100")).isInstanceOf(ExternalServiceUnavailableException.class);
        assertThatThrownBy(() -> parser.parse(2026, "101")).isInstanceOf(ExternalServiceUnavailableException.class);
        assertThatThrownBy(() -> parser.parse(2026, "199")).isInstanceOf(ExternalServiceUnavailableException.class);
    }

    @Test
    void parse_wrongLengthOrUnknownCode_isUnavailable() {
        assertThatThrownBy(() -> parser.parse(2026, "0".repeat(10))).isInstanceOf(ExternalServiceUnavailableException.class);
        assertThatThrownBy(() -> parser.parse(2026, "3".repeat(365))).isInstanceOf(ExternalServiceUnavailableException.class);
    }
}
