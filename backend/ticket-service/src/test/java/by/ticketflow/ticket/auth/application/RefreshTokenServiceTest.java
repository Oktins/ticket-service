package by.ticketflow.ticket.auth.application;

import by.ticketflow.ticket.auth.domain.RefreshToken;
import by.ticketflow.ticket.auth.infrastructure.RefreshTokenRepository;
import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.common.exception.UnauthorizedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository repository;

    private final java.util.Map<String, RefreshToken> stored = new java.util.HashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-06T12:00:00Z"), ZoneOffset.UTC);
        SecurityProperties properties = new SecurityProperties(
                "secret", Duration.ofMinutes(15), Duration.ofDays(7), false, 5, Duration.ofMinutes(15));
        service = new RefreshTokenService(repository, properties, clock, new ImmediateTransactions());
        when(repository.save(any())).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            if (token.getId() == null) {
                token.setId(ids.incrementAndGet());
            }
            stored.put(token.getTokenHash(), token);
            return token;
        });
        when(repository.findByTokenHash(any())).thenAnswer(invocation ->
                Optional.ofNullable(stored.get(invocation.getArgument(0))));
    }

    @Test
    void rotate_replacesTokenAndKeepsFamily() {
        String raw = service.issue(5L, UUID.randomUUID(), "agent", "127.0.0.1");
        RefreshToken original = stored.get(service.sha256(raw));

        String next = service.rotate(service.authenticate(raw), "agent", "127.0.0.1");

        assertThat(next).isNotEqualTo(raw);
        assertThat(original.getRevokedAt()).isNotNull();
        assertThat(original.getReplacedBy()).isNotNull();
        assertThat(stored.get(service.sha256(next)).getFamilyId()).isEqualTo(original.getFamilyId());
    }

    @Test
    void authenticate_reusedRevokedToken_revokesFamily() {
        String raw = service.issue(5L, UUID.randomUUID(), "agent", "127.0.0.1");
        RefreshToken original = stored.get(service.sha256(raw));
        service.rotate(service.authenticate(raw), "agent", "127.0.0.1");

        assertThatThrownBy(() -> service.authenticate(raw))
                .isInstanceOf(UnauthorizedException.class);
        verify(repository).revokeFamily(org.mockito.ArgumentMatchers.eq(original.getFamilyId()), any());
    }

    private static final class ImmediateTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
