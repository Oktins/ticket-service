package by.ticketflow.ticket.ticket.domain;

import by.ticketflow.ticket.common.domain.CommentSource;
import by.ticketflow.ticket.common.domain.CommentVisibility;
import by.ticketflow.ticket.user.domain.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "ticket_comments")
public class TicketComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    private Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private UserAccount author;

    @Column(nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CommentVisibility visibility;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CommentSource source = CommentSource.MANUAL;

    @Column(name = "ai_suggestion_id")
    private Long aiSuggestionId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public TicketComment() {
    }
}
