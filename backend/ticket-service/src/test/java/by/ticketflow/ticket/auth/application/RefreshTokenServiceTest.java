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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository repository;

    private final AtomicLong ids = new AtomicLong();
    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-06T12:00:00Z"), ZoneOffset.UTC);
        service = new RefreshTokenService(
                repository,
                new SecurityProperties("secret", Duration.ofMinutes(15), Duration.ofDays(7), false, 5, Duration.ofMinutes(15)),
                clock,
                new ImmediateTransactions());
    }

    @Test
    void rotate_marksTokenUsedAndLinksReplacement() {
        when(repository.revokeIfActive(anyLong(), any())).thenReturn(1);
        when(repository.save(any())).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            token.setId(ids.incrementAndGet());
            return token;
        });
        RefreshToken current = token(4L);

        String next = service.rotate(current, "agent", "127.0.0.1");

        assertThat(next).isNotBlank();
        verify(repository).revokeIfActive(eq(4L), any());
        verify(repository).linkReplacement(eq(4L), anyLong());
    }

    @Test
    void rotate_whenAlreadyUsed_revokesFamily() {
        when(repository.revokeIfActive(anyLong(), any())).thenReturn(0);
        RefreshToken current = token(4L);

        assertThatThrownBy(() -> service.rotate(current, "agent", "127.0.0.1"))
                .isInstanceOf(UnauthorizedException.class);
        verify(repository).revokeFamily(eq(current.getFamilyId()), any());
    }

    @Test
    void authenticate_reusedRevokedToken_revokesFamily() {
        RefreshToken current = token(4L);
        current.setRevokedAt(Instant.parse("2026-03-06T11:00:00Z"));
        when(repository.findByTokenHash(any())).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.authenticate("raw-token"))
                .isInstanceOf(UnauthorizedException.class);
        verify(repository).revokeFamily(eq(current.getFamilyId()), any());
    }

    private static RefreshToken token(Long id) {
        RefreshToken token = new RefreshToken();
        token.setId(id);
        token.setUserId(5L);
        token.setFamilyId(UUID.randomUUID());
        token.setExpiresAt(Instant.parse("2026-03-13T12:00:00Z"));
        return token;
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
