package by.ticketflow.ticket.admin.application;

import by.ticketflow.ticket.admin.api.CatalogDtos.CreateEmployeeRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.UpdateEmployeeRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.UserAdminResponse;
import by.ticketflow.ticket.auth.application.RefreshTokenService;
import by.ticketflow.ticket.common.api.LikePatterns;
import by.ticketflow.ticket.common.api.PageRequests;
import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.common.validation.Emails;
import by.ticketflow.ticket.user.domain.Role;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.RoleRepository;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private static final Set<UserRole> STAFF = EnumSet.of(UserRole.AGENT, UserRole.SUPERVISOR, UserRole.ADMIN);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    @Transactional(readOnly = true)
    public PageResponse<UserAdminResponse> list(
            String query,
            UserRole role,
            UserStatus status,
            int page,
            int size,
            String sort) {
        Specification<UserAccount> specification = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = LikePatterns.contains(query);
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("fullName")), pattern, '\\')));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role").get("code"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Page<UserAccount> result = userRepository.findAll(
                specification,
                PageRequests.of(page, size, sort, PageRequests.USER_SORT, "createdAt"));
        return PageResponse.of(result.map(this::toResponse));
    }

    @Transactional
    public UserAdminResponse create(CreateEmployeeRequest request) {
        if (!STAFF.contains(request.role())) {
            throw new BusinessRuleViolationException("Сотруднику можно назначить роль AGENT, SUPERVISOR или ADMIN");
        }
        String email = Emails.normalize(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Пользователь с таким e-mail уже есть");
        }
        UserAccount user = new UserAccount();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setPhone(blankToNull(request.phone()));
        user.setRole(requireRole(request.role()));
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        log.info("Employee {} created with role {}", user.getId(), request.role());
        return toResponse(user);
    }

    @Transactional
    public UserAdminResponse update(Long id, UpdateEmployeeRequest request) {
        if (!STAFF.contains(request.role())) {
            throw new BusinessRuleViolationException("Сотруднику можно назначить роль AGENT, SUPERVISOR или ADMIN");
        }
        UserAccount user = require(id);
        if (user.getRole().getCode() == UserRole.CLIENT) {
            throw new BusinessRuleViolationException("Роль клиента меняется только созданием сотрудника, не этой операцией");
        }
        if (user.getRole().getCode() == UserRole.ADMIN && request.role() != UserRole.ADMIN && isLastActiveAdmin(user)) {
            throw new BusinessRuleViolationException("Нельзя снять роль с последнего активного администратора");
        }
        user.setFullName(request.fullName().trim());
        user.setRole(requireRole(request.role()));
        return toResponse(user);
    }

    @Transactional
    public UserAdminResponse block(Long id) {
        UserAccount user = require(id);
        if (user.getId().equals(SecurityUtils.current().id())) {
            throw new BusinessRuleViolationException("Нельзя заблокировать свою учётную запись");
        }
        if (user.getRole().getCode() == UserRole.ADMIN && user.getStatus() == UserStatus.ACTIVE && isLastActiveAdmin(user)) {
            throw new BusinessRuleViolationException("Нельзя заблокировать последнего активного администратора");
        }
        user.setStatus(UserStatus.BLOCKED);
        refreshTokenService.revokeAllForUser(user.getId());
        log.info("User {} blocked", user.getId());
        return toResponse(user);
    }

    @Transactional
    public UserAdminResponse unblock(Long id) {
        UserAccount user = require(id);
        user.setStatus(UserStatus.ACTIVE);
        log.info("User {} unblocked", user.getId());
        return toResponse(user);
    }

    private boolean isLastActiveAdmin(UserAccount user) {
        return user.getStatus() == UserStatus.ACTIVE
                && userRepository.countByRole_CodeAndStatus(UserRole.ADMIN, UserStatus.ACTIVE) <= 1;
    }

    private UserAccount require(Long id) {
        return userRepository.findWithRoleById(id).orElseThrow(() -> new NotFoundException("Пользователь не найден"));
    }

    private Role requireRole(UserRole role) {
        return roleRepository.findByCode(role)
                .orElseThrow(() -> new RequestValidationException("Неизвестная роль"));
    }

    private UserAdminResponse toResponse(UserAccount user) {
        return new UserAdminResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getRole().getCode(),
                user.getStatus().name(),
                user.getLastLoginAt(),
                user.getCreatedAt());
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
