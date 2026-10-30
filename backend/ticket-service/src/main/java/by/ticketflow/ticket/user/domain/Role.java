package by.ticketflow.ticket.user.domain;

import by.ticketflow.ticket.common.domain.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "roles")
public class Role {

    @Id
    private Short id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole code;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 255)
    private String description;

    public Role() {
    }
}
