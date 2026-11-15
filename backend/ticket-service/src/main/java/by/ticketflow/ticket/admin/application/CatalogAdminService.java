package by.ticketflow.ticket.admin.application;

import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.GroupRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.GroupResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.KeywordItem;
import by.ticketflow.ticket.admin.api.CatalogDtos.KeywordResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.MemberResponse;
import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.admin.domain.CategoryKeyword;
import by.ticketflow.ticket.admin.domain.GroupMember;
import by.ticketflow.ticket.admin.domain.GroupMemberId;
import by.ticketflow.ticket.admin.domain.SupportGroup;
import by.ticketflow.ticket.admin.infrastructure.CategoryKeywordRepository;
import by.ticketflow.ticket.admin.infrastructure.CategoryRepository;
import by.ticketflow.ticket.admin.infrastructure.GroupMemberRepository;
import by.ticketflow.ticket.admin.infrastructure.SupportGroupRepository;
import by.ticketflow.ticket.common.config.CacheConfig;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.ticket.application.TicketUsageQuery;
import by.ticketflow.ticket.user.domain.UserAccount;
import by.ticketflow.ticket.user.infrastructure.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CatalogAdminService {

    private final SupportGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final CategoryRepository categoryRepository;
    private final CategoryKeywordRepository keywordRepository;
    private final UserRepository userRepository;
    private final TicketUsageQuery ticketUsageQuery;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<GroupResponse> listGroups(boolean activeOnly) {
        List<SupportGroup> groups = activeOnly
                ? groupRepository.findByActiveTrueOrderByNameAsc()
                : groupRepository.findAllByOrderByNameAsc();
        return groups.stream().map(CatalogAdminService::toGroup).toList();
    }

    @Transactional(readOnly = true)
    public GroupResponse getGroup(Long id) {
        return toGroup(requireGroup(id));
    }

    @Transactional
    public GroupResponse createGroup(GroupRequest request) {
        String name = request.name().trim();
        if (groupRepository.existsByName(name)) {
            throw new ConflictException("Группа с таким названием уже есть");
        }
        SupportGroup group = new SupportGroup();
        apply(group, request, name);
        return toGroup(groupRepository.save(group));
    }

    @Transactional
    public GroupResponse updateGroup(Long id, GroupRequest request) {
        SupportGroup group = requireGroup(id);
        String name = request.name().trim();
        groupRepository.findByName(name)
                .filter(found -> !found.getId().equals(id))
                .ifPresent(found -> {
                    throw new ConflictException("Группа с таким названием уже есть");
                });
        apply(group, request, name);
        return toGroup(group);
    }

    @Transactional
    public void deleteGroup(Long id) {
        SupportGroup group = requireGroup(id);
        boolean referenced = categoryRepository.findAll().stream()
                .anyMatch(category -> category.getDefaultGroup().getId().equals(id))
                || ticketUsageQuery.existsByGroupId(id);
        if (referenced) {
            throw new BusinessRuleViolationException(
                    "Группа используется категориями или обращениями. Деактивируйте её вместо удаления");
        }
        memberRepository.findByIdGroupId(id).forEach(memberRepository::delete);
        groupRepository.delete(group);
    }

    /**
     * Активные агенты группы для переназначения руководителем (UC-16).
     * Заблокированные и руководители в список не входят.
     */
    @Transactional(readOnly = true)
    public List<MemberResponse> activeAgents(Long groupId) {
        requireGroup(groupId);
        return memberRepository.findActiveAgents(groupId, UserStatus.ACTIVE, UserRole.AGENT).stream()
                .map(this::toMember)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> members(Long groupId) {
        requireGroup(groupId);
        return memberRepository.findByIdGroupId(groupId).stream()
                .map(this::toMember)
                .toList();
    }

    private MemberResponse toMember(GroupMember member) {
        return new MemberResponse(
                member.getUser().getId(),
                member.getUser().getFullName(),
                member.getUser().getRole().getCode(),
                member.getJoinedAt());
    }

    @Transactional
    public void addMember(Long groupId, Long userId) {
        SupportGroup group = requireGroup(groupId);
        UserAccount user = userRepository.findWithRoleById(userId)
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));
        UserRole role = user.getRole().getCode();
        if (role != UserRole.AGENT && role != UserRole.SUPERVISOR) {
            throw new BusinessRuleViolationException("В группу можно добавить только агента или руководителя");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessRuleViolationException("Нельзя добавить заблокированного пользователя");
        }
        if (memberRepository.existsByIdGroupIdAndIdUserId(groupId, userId)) {
            return;
        }
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(groupId, userId));
        member.setGroup(group);
        member.setUser(user);
        member.setJoinedAt(clock.instant());
        memberRepository.save(member);
    }

    @Transactional
    public void removeMember(Long groupId, Long userId) {
        requireGroup(groupId);
        if (!memberRepository.existsByIdGroupIdAndIdUserId(groupId, userId)) {
            throw new NotFoundException("Пользователь не состоит в группе");
        }
        memberRepository.deleteByIdGroupIdAndIdUserId(groupId, userId);
    }

    @Cacheable(cacheNames = CacheConfig.CATEGORIES, key = "'active'")
    @Transactional(readOnly = true)
    public List<CategoryResponse> listActiveCategories() {
        return categoryRepository.findByActiveTrueOrderByNameAsc().stream().map(CatalogAdminService::toCategory).toList();
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listAllCategories() {
        return categoryRepository.findAllByOrderByNameAsc().stream().map(CatalogAdminService::toCategory).toList();
    }

    @Transactional(readOnly = true)
    public Category requireActiveCategory(Long id) {
        Category category = categoryRepository.findWithGroupById(id)
                .orElseThrow(() -> new NotFoundException("Категория не найдена"));
        if (!category.isActive()) {
            throw new BusinessRuleViolationException("Категория неактивна");
        }
        return category;
    }

    /** Категория с группой по умолчанию; пусто, если такой нет. */
    @Transactional(readOnly = true)
    public java.util.Optional<Category> findCategory(Long id) {
        return id == null ? java.util.Optional.empty() : categoryRepository.findWithGroupById(id);
    }

    /** Категория для маршрутизации: пусто, если её нет или она неактивна. */
    @Transactional(readOnly = true)
    public java.util.Optional<Category> findActiveCategory(Long id) {
        if (id == null) {
            return java.util.Optional.empty();
        }
        return categoryRepository.findWithGroupById(id).filter(Category::isActive);
    }

    /**
     * Активные категории с ключевыми словами для классификации по правилам.
     * Результат кэшируется вместе со справочником категорий.
     */
    @Cacheable(cacheNames = CacheConfig.CATEGORIES, key = "'rules'")
    @Transactional(readOnly = true)
    public List<CategoryRulesView> categoryRules() {
        java.util.Map<Long, java.util.Map<String, Integer>> keywords = new java.util.HashMap<>();
        for (CategoryKeyword keyword : keywordRepository.findAllOfActiveCategories()) {
            keywords.computeIfAbsent(keyword.getCategory().getId(), id -> new java.util.LinkedHashMap<>())
                    .put(keyword.getKeyword(), (int) keyword.getWeight());
        }
        return categoryRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(category -> new CategoryRulesView(
                        category.getId(), category.getCode(),
                        java.util.Map.copyOf(keywords.getOrDefault(category.getId(), java.util.Map.of()))))
                .toList();
    }

    /**
     * Руководители группы: активные SUPERVISOR из её состава, а если таких нет — все активные руководители.
     */
    @Transactional(readOnly = true)
    public List<Long> supervisorIdsOf(Long groupId) {
        List<Long> members = groupId == null
                ? List.of()
                : memberRepository.findUserIds(groupId, UserStatus.ACTIVE, UserRole.SUPERVISOR);
        return members.isEmpty()
                ? userRepository.findIdsByRoleAndStatus(UserRole.SUPERVISOR, UserStatus.ACTIVE)
                : members;
    }

    @Transactional(readOnly = true)
    public SupportGroup requireActiveGroup(Long id) {
        SupportGroup group = requireGroup(id);
        if (!group.isActive()) {
            throw new BusinessRuleViolationException("Группа неактивна");
        }
        return group;
    }

    @Transactional(readOnly = true)
    public boolean isMember(Long userId, Long groupId) {
        return groupId != null && memberRepository.existsByIdGroupIdAndIdUserId(groupId, userId);
    }

    @Transactional(readOnly = true)
    public List<Long> groupIdsOf(Long userId) {
        return memberRepository.findGroupIdsByUserId(userId);
    }

    @CacheEvict(cacheNames = CacheConfig.CATEGORIES, allEntries = true)
    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String code = normalizeCode(request.code());
        String name = request.name().trim();
        if (categoryRepository.existsByCode(code)) {
            throw new ConflictException("Категория с таким кодом уже есть");
        }
        if (categoryRepository.existsByName(name)) {
            throw new ConflictException("Категория с таким названием уже есть");
        }
        Category category = new Category();
        category.setCode(code);
        category.setName(name);
        category.setDescription(blankToNull(request.description()));
        category.setDefaultGroup(requireGroup(request.defaultGroupId()));
        category.setActive(request.active() == null || request.active());
        return toCategory(categoryRepository.save(category));
    }

    @CacheEvict(cacheNames = CacheConfig.CATEGORIES, allEntries = true)
    @Transactional
    public CategoryResponse updateCategory(Long id, CategoryRequest request) {
        Category category = categoryRepository.findWithGroupById(id)
                .orElseThrow(() -> new NotFoundException("Категория не найдена"));
        String code = normalizeCode(request.code());
        String name = request.name().trim();
        if (categoryRepository.existsByCodeAndIdNot(code, id)) {
            throw new ConflictException("Категория с таким кодом уже есть");
        }
        if (categoryRepository.existsByNameAndIdNot(name, id)) {
            throw new ConflictException("Категория с таким названием уже есть");
        }
        category.setCode(code);
        category.setName(name);
        category.setDescription(blankToNull(request.description()));
        category.setDefaultGroup(requireGroup(request.defaultGroupId()));
        if (request.active() != null) {
            category.setActive(request.active());
        }
        return toCategory(category);
    }

    /**
     * @return ответ категории, если она деактивирована из-за связанных обращений; пусто, если запись удалена
     */
    @CacheEvict(cacheNames = CacheConfig.CATEGORIES, allEntries = true)
    @Transactional
    public java.util.Optional<CategoryResponse> deleteCategory(Long id) {
        Category category = categoryRepository.findWithGroupById(id)
                .orElseThrow(() -> new NotFoundException("Категория не найдена"));
        if (ticketUsageQuery.existsByCategoryId(id)) {
            category.setActive(false);
            return java.util.Optional.of(toCategory(category));
        }
        keywordRepository.deleteByCategoryId(id);
        categoryRepository.delete(category);
        return java.util.Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<KeywordResponse> keywords(Long categoryId) {
        if (!categoryRepository.existsById(categoryId)) {
            throw new NotFoundException("Категория не найдена");
        }
        return keywordRepository.findByCategoryIdOrderByKeywordAsc(categoryId).stream()
                .map(keyword -> new KeywordResponse(keyword.getId(), keyword.getKeyword(), keyword.getWeight()))
                .toList();
    }

    @CacheEvict(cacheNames = CacheConfig.CATEGORIES, allEntries = true)
    @Transactional
    public List<KeywordResponse> replaceKeywords(Long categoryId, List<KeywordItem> items) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Категория не найдена"));
        Set<String> seen = new HashSet<>();
        keywordRepository.deleteByCategoryId(categoryId);
        keywordRepository.flush();
        for (KeywordItem item : items) {
            String keyword = item.keyword().trim().toLowerCase(Locale.ROOT);
            if (!seen.add(keyword)) {
                throw new BusinessRuleViolationException("Ключевое слово повторяется: " + keyword);
            }
            CategoryKeyword entity = new CategoryKeyword();
            entity.setCategory(category);
            entity.setKeyword(keyword);
            entity.setWeight(item.weight());
            keywordRepository.save(entity);
        }
        return keywords(categoryId);
    }

    private SupportGroup requireGroup(Long id) {
        return groupRepository.findById(id).orElseThrow(() -> new NotFoundException("Группа не найдена"));
    }

    private static void apply(SupportGroup group, GroupRequest request, String name) {
        group.setName(name);
        group.setDescription(blankToNull(request.description()));
        group.setTelegramChatId(blankToNull(request.telegramChatId()));
        if (request.active() != null) {
            group.setActive(request.active());
        }
    }

    private static String normalizeCode(String code) {
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z][A-Z0-9_]{1,49}")) {
            throw new BusinessRuleViolationException("Код категории: латиница в верхнем регистре, цифры и подчёркивание");
        }
        return normalized;
    }

    private static GroupResponse toGroup(SupportGroup group) {
        return new GroupResponse(
                group.getId(), group.getName(), group.getDescription(),
                group.getTelegramChatId(), group.isActive(), group.getCreatedAt());
    }

    private static CategoryResponse toCategory(Category category) {
        return new CategoryResponse(
                category.getId(),
                category.getCode(),
                category.getName(),
                category.getDescription(),
                category.getDefaultGroup().getId(),
                category.getDefaultGroup().getName(),
                category.isActive());
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
