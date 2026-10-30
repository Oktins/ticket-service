package by.ticketflow.ticket.sla.domain;

import by.ticketflow.ticket.common.domain.DayType;

import java.time.LocalDate;

/**
 * Источник типа дня для расчёта SLA. Реализация читает производственный календарь.
 */
public interface BusinessDayClassifier {

    DayType dayType(LocalDate date);
}
