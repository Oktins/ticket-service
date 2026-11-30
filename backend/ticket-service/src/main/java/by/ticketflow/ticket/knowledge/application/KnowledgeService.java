package by.ticketflow.ticket.knowledge.application;

import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.common.api.PageRequests;
import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.ArticleStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.AccessDeniedBusinessException;
import by.ticketflow.ticket.common.exception.ConflictException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.exception.RequestValidationException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleDetails;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleInput;
import by.ticketflow.ticket.knowledge.api.KnowledgeDtos.ArticleSummary;
import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import by.ticketflow.ticket.knowledge.infrastructure.KnowledgeArticleRepository;
import by.ticketflow.ticket.knowledge.infrastructure.KnowledgeListRepository;
import by.ticketflow.ticket.user.application.UserAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class KnowledgeService {

    private static final Map<String, String> SORT = Map.of(
            "title", "title", "publishedAt", "publishedAt", "updatedAt", "updatedAt");

    private final KnowledgeArticleRepository articles;
    private final KnowledgeListRepository search;
    private final CatalogAdminService catalog;
    private final UserAccountService users;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<ArticleSummary> list(String query, Long categoryId, ArticleStatus status,
            int page, int size, String sort) {
        var actor = SecurityUtils.current();
        return search.list(actor.role(), actor.id(), categoryId, actor.role() == UserRole.CLIENT ? null : status,
                KnowledgeSearchService.toQuery(query), PageRequests.of(page, size, sort, SORT, "updatedAt"));
    }

    @Transactional(readOnly = true)
    public ArticleDetails get(long id) {
        return details(requireVisible(articles.findById(id).orElse(null), SecurityUtils.current()));
    }

    @Transactional
    public ArticleDetails create(ArticleInput input) {
        KnowledgeArticle article = new KnowledgeArticle();
        article.setAuthor(users.require(SecurityUtils.current().id()));
        edit(article, input);
        return details(articles.saveAndFlush(article));
    }

    @Transactional
    public ArticleDetails update(long id, ArticleInput input) {
        var actor = SecurityUtils.current();
        var article = requireVisible(articles.findForUpdate(id).orElse(null), actor);
        if (actor.role() == UserRole.AGENT
                && (article.getStatus() != ArticleStatus.DRAFT || !article.getAuthor().getId().equals(actor.id()))) {
            throw new AccessDeniedBusinessException("Агент может редактировать только свой черновик");
        }
        if (article.getStatus() == ArticleStatus.ARCHIVED) {
            throw new ConflictException("Архивную статью нельзя редактировать");
        }
        edit(article, input);
        articles.flush();
        return details(article);
    }

    @Transactional
    public ArticleDetails publish(long id) {
        var article = articles.findForUpdate(id).orElseThrow(KnowledgeService::missing);
        if (article.getStatus() != ArticleStatus.DRAFT) {
            throw new ConflictException("Опубликовать можно только черновик");
        }
        article.setStatus(ArticleStatus.PUBLISHED);
        article.setPublishedAt(clock.instant());
        articles.flush();
        return details(article);
    }

    @Transactional
    public ArticleDetails archive(long id) {
        var article = articles.findForUpdate(id).orElseThrow(KnowledgeService::missing);
        if (article.getStatus() == ArticleStatus.ARCHIVED) {
            throw new ConflictException("Статья уже в архиве");
        }
        article.setStatus(ArticleStatus.ARCHIVED);
        articles.flush();
        return details(article);
    }

    private void edit(KnowledgeArticle article, ArticleInput input) {
        String title = input.title().strip();
        String content = input.content().strip();
        if (title.length() < 5 || content.length() < 20) {
            throw new RequestValidationException("Укажите заголовок от 5 и текст от 20 символов");
        }
        article.setTitle(title);
        article.setContent(content);
        article.setCategory(input.categoryId() == null ? null : catalog.requireActiveCategory(input.categoryId()));
    }

    private static KnowledgeArticle requireVisible(KnowledgeArticle article, CurrentUser actor) {
        if (article == null) {
            throw missing();
        }
        return switch (actor.role()) {
            case SUPERVISOR, ADMIN -> article;
            case CLIENT -> {
                if (article.getStatus() != ArticleStatus.PUBLISHED) {
                    throw missing();
                }
                yield article;
            }
            case AGENT -> {
                if (article.getStatus() != ArticleStatus.PUBLISHED
                        && (article.getStatus() != ArticleStatus.DRAFT || !article.getAuthor().getId().equals(actor.id()))) {
                    throw missing();
                }
                yield article;
            }
        };
    }

    private static ArticleDetails details(KnowledgeArticle article) {
        var category = article.getCategory();
        var author = article.getAuthor();
        return new ArticleDetails(article.getId(), article.getTitle(), article.getContent(),
                category == null ? null : category.getId(), category == null ? null : category.getName(),
                author.getId(), author.getFullName(), article.getStatus(), article.getPublishedAt(), article.getUpdatedAt());
    }

    private static NotFoundException missing() {
        return new NotFoundException("Статья не найдена");
    }
}
