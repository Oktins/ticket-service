package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            jwtService.parse(token).ifPresent(parsed -> authenticate(parsed));
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(CurrentUser parsed) {
        UserAccount user = userRepository.findWithRoleById(parsed.id()).orElse(null);
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return;
        }
        CurrentUser current = new CurrentUser(user.getId(), user.getEmail(), user.getRole().getCode());
        var authentication = new UsernamePasswordAuthenticationToken(
                current,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + current.role().name())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
