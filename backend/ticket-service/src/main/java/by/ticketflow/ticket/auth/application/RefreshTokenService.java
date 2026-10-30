package by.ticketflow.ticket.auth.application;

import by.ticketflow.ticket.auth.domain.RefreshToken;
import by.ticketflow.ticket.auth.infrastructure.RefreshTokenRepository;
import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.exception.UnauthorizedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository repository;
    private final SecurityProperties properties;
    private final Clock clock;
    private final TransactionTemplate requiresNew;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(
            RefreshTokenRepository repository,
            SecurityProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public String issue(Long userId, UUID familyId, String userAgent, String ipAddress) {
        return create(userId, familyId, userAgent, ipAddress).raw();
    }

    private Issued create(Long userId, UUID familyId, String userAgent, String ipAddress) {
        String raw = newToken();
        RefreshToken token = new RefreshToken();
        token.setUserId(userId);
        token.setTokenHash(sha256(raw));
        token.setFamilyId(familyId);
        token.setExpiresAt(clock.instant().plus(properties.refreshTokenTtl()));
        token.setUserAgent(clip(userAgent, 255));
        token.setIpAddress(clip(ipAddress, 45));
        token.setCreatedAt(clock.instant());
        return new Issued(raw, repository.save(token));
    }

    /**
     * Проверяет предъявленный токен. Повтор отозванного токена фиксируется отдельной
     * транзакцией, чтобы отзыв семейства сохранился даже при ответе 401.
     */
    @Transactional
    public RefreshToken authenticate(String rawToken) {
        RefreshToken existing = repository.findByTokenHash(sha256(rawToken))
                .orElseThrow(() -> new UnauthorizedException("Недействительный refresh-токен"));
        if (existing.getRevokedAt() != null) {
            UUID familyId = existing.getFamilyId();
            requiresNew.executeWithoutResult(status -> repository.revokeFamily(familyId, clock.instant()));
            throw new UnauthorizedException("Refresh-токен уже использован, сессия отозвана");
        }
        if (!existing.getExpiresAt().isAfter(clock.instant())) {
            throw new UnauthorizedException("Срок refresh-токена истёк");
        }
        return existing;
    }

    /**
     * Атомарно помечает токен использованным. Ноль затронутых строк — параллельный запрос
     * уже ротировал его: это повторное использование, семейство отзывается.
     */
    @Transactional
    public String rotate(RefreshToken existing, String userAgent, String ipAddress) {
        Long id = existing.getId();
        Long userId = existing.getUserId();
        UUID familyId = existing.getFamilyId();
        Instant now = clock.instant();
        int updated = repository.revokeIfActive(id, now);
        if (updated == 0) {
            requiresNew.executeWithoutResult(status -> repository.revokeFamily(familyId, clock.instant()));
            throw new UnauthorizedException("Refresh-токен уже использован, сессия отозвана");
        }
        Issued next = create(userId, familyId, userAgent, ipAddress);
        repository.linkReplacement(id, next.token().getId());
        return next.raw();
    }

    @Transactional
    public java.util.Optional<Long> revokePresent(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return java.util.Optional.empty();
        }
        return repository.findByTokenHash(sha256(rawToken)).map(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(clock.instant());
            }
            return token.getUserId();
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void revokeAllForUser(Long userId) {
        repository.revokeAllForUser(userId, clock.instant());
    }

    public String sha256(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 недоступен", exception);
        }
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private record Issued(String raw, RefreshToken token) {
    }

    private static String clip(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

}
