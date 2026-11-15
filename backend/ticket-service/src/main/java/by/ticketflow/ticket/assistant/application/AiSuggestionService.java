package by.ticketflow.ticket.assistant.application;

import by.ticketflow.contracts.ArticleRef;
import by.ticketflow.contracts.ReplyDraftRequest;
import by.ticketflow.contracts.ReplyDraftResponse;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.domain.Category;
import by.ticketflow.ticket.assistant.api.AssistantDtos.AiSuggestionResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.ArticleResponse;
import by.ticketflow.ticket.assistant.api.AssistantDtos.DecisionRequest;
import by.ticketflow.ticket.assistant.domain.AiDecisionRules;
import by.ticketflow.ticket.assistant.domain.AiSuggestion;
import by.ticketflow.ticket.assistant.domain.AiSuggestionStatus;
import by.ticketflow.ticket.assistant.domain.AiSuggestionType;
import by.ticketflow.ticket.assistant.domain.DraftComparison;
import by.ticketflow.ticket.assistant.infrastructure.AiSuggestionRepository;
import by.ticketflow.ticket.common.domain.CommentVisibility;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.AccessDeniedBusinessException;
import by.ticketflow.ticket.common.exception.BusinessRuleViolationException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService;
import by.ticketflow.ticket.knowledge.application.KnowledgeSearchService.FoundArticle;
import by.ticketflow.ticket.routing.application.RoutingService;
import by.ticketflow.ticket.ticket.application.TicketAccessService;
import by.ticketflow.ticket.ticket.application.TicketSupport;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.domain.TicketComment;
import by.ticketflow.ticket.ticket.infrastructure.TicketCommentRepository;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Подсказки ИИ по обращению: список, черновик ответа (FR-19) и решение сотрудника (FR-18).
 * ИИ ничего не публикует сам: черновик становится комментарием только после отправки сотрудником.
 */
@Slf4j
@Service
public class AiSuggestionService {

    public static final String BY_AI_COMMENT = "по подсказке ИИ";
    private static final int MAX_ARTICLES = 3;
    private static final Set<TicketStatus> FINAL = EnumSet.of(TicketStatus.CLOSED, TicketStatus.CANCELLED);
    private static final Set<TicketStatus> CLASSIFIABLE = EnumSet.of(
            TicketStatus.NEW, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_CUSTOMER);

    private final AiSuggestionRepository suggestions;
    private final TicketRepository tickets;
    private final TicketCommentRepository comments;
    private final TicketAccessService access;
    private final CatalogAdminService catalog;
    private final KnowledgeSearchService knowledge;
    private final AssistantClient client;
    private final RoutingService routing;
    private final Clock clock;
    private final TransactionTemplate readTransaction;
    private final TransactionTemplate writeTransaction;

    public AiSuggestionService(
            AiSuggestionRepository suggestions,
            TicketRepository tickets,
            TicketCommentRepository comments,
            TicketAccessService access,
            CatalogAdminService catalog,
            KnowledgeSearchService knowledge,
            AssistantClient client,
            RoutingService routing,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.suggestions = suggestions;
        this.tickets = tickets;
        this.comments = comments;
        this.access = access;
        this.catalog = catalog;
        this.knowledge = knowledge;
        this.client = client;
        this.routing = routing;
        this.clock = clock;
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public List<AiSuggestionResponse> list(Long ticketId) {
        CurrentUser actor = SecurityUtils.current();
        if (actor.role() == UserRole.CLIENT) {
            throw new AccessDeniedBusinessException("Подсказки ИИ видят только сотрудники");
        }
        Ticket ticket = access.require(ticketId, actor);
        return suggestions.findByTicket_IdOrderByCreatedAtDescIdDesc(ticket.getId()).stream()
                .map(suggestion -> response(suggestion, null))
                .toList();
    }

    /**
     * Черновик ответа клиенту. Обращение к ИИ-сервису идёт вне транзакции БД: вызов может длиться
     * до 35 секунд с повторами.
     */
    public AiSuggestionResponse generateReplyDraft(Long ticketId) {
        CurrentUser actor = requireStaff("Черновик ответа запрашивают агент и руководитель");
        DraftContext context = readTransaction.execute(status -> draftContext(ticketId, actor));
        ReplyDraftResponse draft = client.replyDraft(context.request());
        AiSuggestion saved = writeTransaction.execute(status -> {
            AiSuggestion suggestion = new AiSuggestion();
            suggestion.setTicket(tickets.getReferenceById(ticketId));
            suggestion.setType(AiSuggestionType.REPLY_DRAFT);
            suggestion.setStatus(AiSuggestionStatus.PENDING);
            suggestion.setRequestedBy(actor.id());
            suggestion.setGeneratedText(draft.text());
            suggestion.setProvider(draft.provider());
            suggestion.setModel(draft.model());
            suggestion.setLatencyMs(draft.latencyMs() == null ? null : draft.latencyMs().intValue());
            suggestion.setPromptTokens(draft.promptTokens());
            suggestion.setCompletionTokens(draft.completionTokens());
            suggestion.setCreatedAt(clock.instant());
            return suggestions.save(suggestion);
        });
        List<Long> used = draft.usedArticleIds() == null ? List.of() : draft.usedArticleIds();
        List<ArticleResponse> articles = context.articles().stream()
                .filter(article -> used.contains(article.id()))
                .map(article -> new ArticleResponse(article.id(), article.title(), article.excerpt()))
                .toList();
        log.info("Reply draft {} generated for ticket {} by user {}", saved.getId(), context.number(), actor.id());
        return response(saved, ticketId, articles);
    }

    /**
     * Решение по подсказке ({@link AiDecisionRules}). Категория и приоритет применяются тем же методом,
     * что и ручная смена классификации: с пересчётом SLA и повторной маршрутизацией.
     */
    @Transactional
    public AiSuggestionResponse decide(Long suggestionId, DecisionRequest request) {
        CurrentUser actor = requireStaff("Решение по подсказке принимают агент и руководитель");
        AiSuggestion suggestion = suggestions.findWithTicketById(suggestionId)
                .filter(found -> found.getTicket() != null)
                .orElseThrow(() -> new NotFoundException("Подсказка ИИ не найдена"));
        Ticket ticket = access.require(suggestion.getTicket().getId(), actor);
        TicketSupport.checkVersion(ticket, request.version());
        AiDecisionRules.Outcome outcome =
                AiDecisionRules.resolve(suggestion.getType(), suggestion.getStatus(), request.decision());

        switch (outcome.effect()) {
            case APPLY_SUGGESTED -> {
                Category category = suggestion.getSuggestedCategory();
                if (category == null || !category.isActive()) {
                    throw new BusinessRuleViolationException("Предложенная ИИ категория недоступна, выберите другую");
                }
                apply(ticket, category, suggestion.getSuggestedPriority(), actor);
            }
            case APPLY_GIVEN -> {
                if (request.categoryId() == null && request.priority() == null) {
                    throw new BusinessRuleViolationException("Укажите категорию или приоритет");
                }
                Category category = request.categoryId() == null
                        ? null
                        : catalog.requireActiveCategory(request.categoryId());
                apply(ticket, category, request.priority(), actor);
            }
            case NONE -> {
            }
        }
        suggestion.setStatus(outcome.status());
        suggestion.setDecidedBy(actor.id());
        suggestion.setDecidedAt(clock.instant());
        log.info("AI suggestion {} for ticket {} decided as {} by user {}",
                suggestion.getId(), ticket.getNumber(), outcome.status(), actor.id());
        return response(suggestion, null);
    }

    /**
     * Комментарий отправлен из черновика ИИ: черновик получает статус ACCEPTED, если текст не меняли,
     * иначе MODIFIED. Вызывается в транзакции добавления комментария.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void useDraft(Long suggestionId, Ticket ticket, TicketComment comment, Long actorId) {
        AiSuggestion draft = suggestions.findWithTicketById(suggestionId)
                .filter(found -> found.getType() == AiSuggestionType.REPLY_DRAFT
                        && found.getTicket() != null
                        && found.getTicket().getId().equals(ticket.getId()))
                .orElseThrow(() -> new NotFoundException("Черновик ИИ для этого обращения не найден"));
        if (draft.getStatus() != AiSuggestionStatus.PENDING) {
            throw new BusinessRuleViolationException("Этот черновик уже использован или отклонён");
        }
        if (comment.getVisibility() != CommentVisibility.PUBLIC) {
            throw new BusinessRuleViolationException("Черновик ИИ отправляется только публичным комментарием");
        }
        draft.setStatus(DraftComparison.statusFor(draft.getGeneratedText(), comment.getBody()));
        draft.setDecidedBy(actorId);
        draft.setDecidedAt(clock.instant());
    }

    private void apply(Ticket ticket, Category category, Priority priority, CurrentUser actor) {
        if (!CLASSIFIABLE.contains(ticket.getStatus())) {
            throw new BusinessRuleViolationException("Классификацию решённого или закрытого обращения не меняют");
        }
        routing.reclassify(ticket, category, priority, actor.id(), BY_AI_COMMENT);
    }

    private DraftContext draftContext(Long ticketId, CurrentUser actor) {
        Ticket ticket = access.require(ticketId, actor);
        if (FINAL.contains(ticket.getStatus())) {
            throw new BusinessRuleViolationException("Обращение закрыто, черновик ответа не нужен");
        }
        Long clientId = ticket.getClient().getId();
        List<ReplyDraftRequest.Message> conversation = comments.findByTicketIdOrderByCreatedAtAsc(ticketId).stream()
                .filter(comment -> comment.getVisibility() == CommentVisibility.PUBLIC && comment.getAuthor() != null)
                .map(comment -> new ReplyDraftRequest.Message(
                        comment.getAuthor().getId().equals(clientId)
                                ? ReplyDraftRequest.ROLE_CLIENT
                                : ReplyDraftRequest.ROLE_AGENT,
                        comment.getBody()))
                .toList();
        String text = ticket.getSubject() + " " + ticket.getDescription();
        Long categoryId = ticket.getCategory() == null ? null : ticket.getCategory().getId();
        List<FoundArticle> articles = categoryId == null ? List.of() : knowledge.search(text, categoryId, MAX_ARTICLES);
        if (articles.isEmpty()) {
            articles = knowledge.search(text, null, MAX_ARTICLES);
        }
        ReplyDraftRequest request = new ReplyDraftRequest(
                ticket.getId(), ticket.getSubject(), ticket.getDescription(), conversation,
                articles.stream().map(item -> new ArticleRef(item.id(), item.title(), item.excerpt())).toList());
        return new DraftContext(ticket.getNumber(), request, articles);
    }

    private static CurrentUser requireStaff(String message) {
        CurrentUser actor = SecurityUtils.current();
        if (!actor.isStaff()) {
            throw new AccessDeniedBusinessException(message);
        }
        return actor;
    }

    private static AiSuggestionResponse response(AiSuggestion suggestion, List<ArticleResponse> articles) {
        return response(suggestion, suggestion.getTicket() == null ? null : suggestion.getTicket().getId(), articles);
    }

    private static AiSuggestionResponse response(AiSuggestion suggestion, Long ticketId, List<ArticleResponse> articles) {
        Category category = suggestion.getSuggestedCategory();
        return new AiSuggestionResponse(
                suggestion.getId(),
                ticketId,
                suggestion.getType(),
                suggestion.getStatus(),
                category == null ? null : category.getId(),
                category == null ? null : category.getName(),
                suggestion.getSuggestedPriority(),
                suggestion.getSentiment(),
                suggestion.getSummary(),
                suggestion.getGeneratedText(),
                suggestion.getConfidence(),
                suggestion.getProvider(),
                suggestion.getModel(),
                suggestion.getLatencyMs(),
                suggestion.getErrorMessage(),
                suggestion.getDecidedBy(),
                suggestion.getDecidedAt(),
                suggestion.getCreatedAt(),
                articles);
    }

    private record DraftContext(String number, ReplyDraftRequest request, List<FoundArticle> articles) {
    }
}
