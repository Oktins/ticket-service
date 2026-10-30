package by.ticketflow.ticket.knowledge.infrastructure;

import by.ticketflow.ticket.knowledge.domain.KnowledgeArticle;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeArticleRepository extends JpaRepository<KnowledgeArticle, Long> {

    long countByAuthor_Id(Long authorId);
}
