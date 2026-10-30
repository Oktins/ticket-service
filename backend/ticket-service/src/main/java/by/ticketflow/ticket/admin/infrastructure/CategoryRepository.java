package by.ticketflow.ticket.admin.infrastructure;

import by.ticketflow.ticket.admin.domain.Category;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    @EntityGraph(attributePaths = "defaultGroup")
    Optional<Category> findWithGroupById(Long id);

    @EntityGraph(attributePaths = "defaultGroup")
    List<Category> findByActiveTrueOrderByNameAsc();

    @EntityGraph(attributePaths = "defaultGroup")
    List<Category> findAllByOrderByNameAsc();

    boolean existsByCode(String code);

    boolean existsByName(String name);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByNameAndIdNot(String name, Long id);
}
