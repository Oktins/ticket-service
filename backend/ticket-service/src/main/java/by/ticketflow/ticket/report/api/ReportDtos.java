package by.ticketflow.ticket.report.api;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class ReportDtos {

    private ReportDtos() {}

    public enum ColumnType { STRING, INT, DECIMAL, PERCENT, HOURS }

    public record Column(String key, String title, ColumnType type) {}

    public record ReportResponse(String code, String title, LocalDate from, LocalDate to, Long groupId,
            List<Column> columns, List<Map<String, Object>> rows, Map<String, Object> totals,
            List<Map<String, Object>> series) {}

    public record Counters(long active, long onTrack, long atRisk, long breached, long waitingCustomer, long unassigned) {}

    public record DueTicket(long id, String number, String subject, Priority priority, TicketStatus status,
            String groupName, String assigneeName, Instant resolutionDueAt, int overdueMinutes) {}

    public record AgentLoad(long agentId, String fullName, long active, int limit, List<String> groups) {}

    public record PriorityLoad(Priority priority, long active, long breached) {}

    public record DashboardResponse(Instant generatedAt, Counters counters, List<DueTicket> atRisk,
            List<DueTicket> breached, List<AgentLoad> agentLoad, List<PriorityLoad> byPriority) {}
}
