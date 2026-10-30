package by.ticketflow.ticket.user.api;

import by.ticketflow.ticket.user.domain.UserAccount;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "role", source = "role.code")
    UserResponse toResponse(UserAccount user);
}
