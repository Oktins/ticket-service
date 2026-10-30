package by.ticketflow.ticket.user.application;

import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.user.api.UserMapper;
import by.ticketflow.ticket.user.api.UserResponse;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserAccountService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    @Transactional(readOnly = true)
    public UserAccount require(Long id) {
        return userRepository.findWithRoleById(id)
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));
    }

    @Transactional(readOnly = true)
    public UserResponse response(Long id) {
        return userMapper.toResponse(require(id));
    }

    @Transactional(readOnly = true)
    public Map<Long, String> names(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getFullName));
    }
}
