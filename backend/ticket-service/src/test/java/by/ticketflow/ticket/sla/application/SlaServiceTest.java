package by.ticketflow.ticket.sla.application;

import by.ticketflow.ticket.common.domain.DayType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.sla.domain.SlaCalculator;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import by.ticketflow.ticket.sla.infrastructure.SlaPolicyRepository;
import by.ticketflow.ticket.ticket.domain.Ticket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SlaServiceTest {

    private static final ZoneId MINSK = ZoneId.of("Europe/Minsk");
    private static final Instant CREATED = at(LocalDate.of(2026, 3, 2), 10, 0);
    private static final Instant PAUSE_START = at(LocalDate.of(2026, 3, 2), 11, 0);
    private static final Instant RESUME = at(LocalDate.of(2026, 3, 3), 11, 0);
    /** Вторник 14:00, константа из SPEC §8, не результат калькулятора. */
    private static final Instant TUESDAY_14_00 = Instant.parse("2026-03-03T11:00:00Z");

    private SlaPolicyRepository repository;
    private SlaPolicyProvider policies;
    private SlaService service;

    @BeforeEach
    void setUp() {
        repository = mock(SlaPolicyRepository.class);
        policies = mock(SlaPolicyProvider.class);
        SlaPolicy policy = new SlaPolicy();
        policy.setId(1L);
        when(repository.getReferenceById(1L)).thenReturn(policy);
        when(policies.active(Priority.CRITICAL)).thenReturn(new SlaPolicyView(1L, Priority.CRITICAL, "Критический", 30, 240, true));
        when(policies.active(Priority.HIGH)).thenReturn(new SlaPolicyView(2L, Priority.HIGH, "Высокий", 60, 540, true));
        service = new SlaService(repository, policies, new SlaCalculator(date -> DayType.WORKING), java.time.Clock.fixed(CREATED, MINSK));
    }


    @Test
    void recalculate_returnsToOnTrackOnlyWhenWarningIsNowInTheFuture() {
        Ticket ticket = newTicket(Priority.HIGH);
        ticket.setSlaStatus(SlaStatus.AT_RISK);
        service.recalculate(ticket, CREATED);
        assertThat(ticket.getSlaStatus()).isEqualTo(SlaStatus.ON_TRACK);

        ticket.setSlaStatus(SlaStatus.BREACHED);
        service.recalculate(ticket, CREATED);
        assertThat(ticket.getSlaStatus()).isEqualTo(SlaStatus.BREACHED);
    }

    @Test
    @DisplayName("Пауза пн 11:00 → вт 11:00 сдвигает срок решения 240 мин на вторник 14:00")
    void applyPause_controlExample_dueIsTuesday14() {
        Ticket ticket = newTicket(Priority.CRITICAL);
        service.applyInitial(ticket, CREATED);
        ticket.setSlaPausedAt(PAUSE_START);

        service.applyPause(ticket, ticket.getSlaPausedAt(), RESUME);

        assertThat(ticket.getResolutionDueAt()).isEqualTo(TUESDAY_14_00);
        assertThat(ticket.getSlaPausedMinutes()).isEqualTo(540);
        assertThat(ticket.getSlaPausedAt()).isNull();
    }

    @Test
    void applyInitial_withoutPause_dueIsMonday14() {
        Ticket ticket = newTicket(Priority.CRITICAL);
        service.applyInitial(ticket, CREATED);

        assertThat(ticket.getResolutionDueAt()).isEqualTo(at(LocalDate.of(2026, 3, 2), 14, 0));
        assertThat(ticket.getSlaPausedMinutes()).isZero();
    }

    @Test
    void applyPause_twoPauses_sumMinutes() {
        Ticket ticket = newTicket(Priority.CRITICAL);
        service.applyInitial(ticket, CREATED);
        service.applyPause(ticket, PAUSE_START, RESUME);
        ticket.setSlaPausedAt(at(LocalDate.of(2026, 3, 3), 12, 0));

        service.applyPause(ticket, ticket.getSlaPausedAt(), at(LocalDate.of(2026, 3, 3), 13, 0));

        assertThat(ticket.getSlaPausedMinutes()).isEqualTo(540 + 60);
    }

    @Test
    void recalculate_afterPause_keepsAccumulatedMinutes() {
        Ticket ticket = newTicket(Priority.CRITICAL);
        service.applyInitial(ticket, CREATED);
        service.applyPause(ticket, PAUSE_START, RESUME);
        ticket.setPriority(Priority.HIGH);

        service.recalculate(ticket, ticket.getCreatedAt());

        assertThat(ticket.getSlaPausedMinutes()).isEqualTo(540);
        assertThat(ticket.getResolutionDueAt()).isEqualTo(Instant.parse("2026-03-04T07:00:00Z"));
    }

    private static Ticket newTicket(Priority priority) {
        Ticket ticket = new Ticket();
        ticket.setPriority(priority);
        ticket.setCreatedAt(CREATED);
        return ticket;
    }

    private static Instant at(LocalDate date, int hour, int minute) {
        return ZonedDateTime.of(date, LocalTime.of(hour, minute), MINSK).toInstant();
    }
}
