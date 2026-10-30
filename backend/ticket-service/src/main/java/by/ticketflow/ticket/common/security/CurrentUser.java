package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.domain.UserRole;

public record CurrentUser(Long id, String email, UserRole role) {

    public boolean isStaff() {
        return role == UserRole.AGENT || role == UserRole.SUPERVISOR;
    }

    public boolean seesAllTickets() {
        return role == UserRole.SUPERVISOR || role == UserRole.ADMIN;
    }
}
