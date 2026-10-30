package by.ticketflow.ticket.user.api;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;

public record UserResponse(
        Long id,
        String email,
        String fullName,
        String phone,
        UserRole role,
        UserStatus status
) {
}
