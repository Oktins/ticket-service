package by.ticketflow.ticket.auth.application;

import by.ticketflow.ticket.auth.api.AuthRequests.AuthResponse;
import by.ticketflow.ticket.auth.api.AuthRequests.LoginRequest;
import by.ticketflow.ticket.auth.api.AuthRequests.RegisterRequest;
import by.ticketflow.ticket.auth.domain.RefreshToken;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.common.exception.UnauthorizedException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.common.security.JwtService;
import by.ticketflow.ticket.common.security.LoginAttemptLimiter;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.common.validation.Emails;
import by.ticketflow.ticket.user.api.UserMapper;
import by.ticketflow.ticket.user.api.UserResponse;
import by.ticketflow.ticket.user.domain.Role;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.RoleRepository;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final UserMapper userMapper;
    private final Clock clock;
    private String dummyPasswordHash;

    @PostConstruct
    void initDummyPasswordHash() {
        dummyPasswordHash = passwordEncoder.encode("ticketflow-dummy-password");
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = Emails.normalize(request.email());
        String fullName = request.fullName().trim();
        if (fullName.length() < 2 || fullName.length() > 150) {
            throw new RequestValidationException("ФИО должно содержать от 2 до 150 символов");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Пользователь с таким e-mail уже зарегистрирован");
        }
        Role role = roleRepository.findByCode(UserRole.CLIENT)
                .orElseThrow(() -> new IllegalStateException("Роль CLIENT не загружена"));
        UserAccount user = new UserAccount();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(fullName);
        user.setPhone(blankToNull(request.phone()));
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        log.info("User {} registered", user.getId());
        return userMapper.toResponse(user);
    }

    @Transactional
    public IssuedSession login(LoginRequest request, String userAgent, String ipAddress) {
        String email = Emails.normalize(request.email());
        loginAttemptLimiter.checkAllowed(email);
        UserAccount user = userRepository.findWithRoleByEmail(email).orElse(null);
        String hash = user == null ? dummyPasswordHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !passwordMatches) {
            loginAttemptLimiter.recordFailure(email);
            throw new UnauthorizedException("Неверный e-mail или пароль");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new UnauthorizedException("Учётная запись заблокирована");
        }
        loginAttemptLimiter.recordSuccess(email);
        user.setLastLoginAt(clock.instant());
        String refresh = refreshTokenService.issue(user.getId(), UUID.randomUUID(), userAgent, ipAddress);
        log.info("User {} logged in", user.getId());
        return new IssuedSession(tokens(user), refresh);
    }

    @Transactional
    public IssuedSession refresh(String rawRefreshToken, String userAgent, String ipAddress) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new UnauthorizedException("Нет refresh-токена");
        }
        RefreshToken current = refreshTokenService.authenticate(rawRefreshToken);
        UserAccount user = userRepository.findWithRoleById(current.getUserId())
                .orElseThrow(() -> new UnauthorizedException("Пользователь не найден"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            refreshTokenService.revokeAllForUser(user.getId());
            throw new UnauthorizedException("Учётная запись заблокирована");
        }
        String next = refreshTokenService.rotate(current, userAgent, ipAddress);
        return new IssuedSession(tokens(user), next);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revokePresent(rawRefreshToken).ifPresentOrElse(
                userId -> log.info("User {} logged out", userId),
                () -> log.info("Logout without an active refresh token"));
    }

    @Transactional(readOnly = true)
    public UserResponse me() {
        return userMapper.toResponse(userRepository.findWithRoleById(SecurityUtils.current().id())
                .orElseThrow(() -> new UnauthorizedException("Пользователь не найден")));
    }

    private AuthResponse tokens(UserAccount user) {
        CurrentUser current = new CurrentUser(user.getId(), user.getEmail(), user.getRole().getCode());
        return new AuthResponse(jwtService.issue(current), jwtService.expiresInSeconds(), userMapper.toResponse(user));
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    public record IssuedSession(AuthResponse response, String refreshToken) {
    }
}
