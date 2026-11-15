package by.ticketflow.ticket.admin.infrastructure;

import by.ticketflow.ticket.admin.domain.CategoryKeyword;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CategoryKeywordRepository extends JpaRepository<CategoryKeyword, Long> {

    List<CategoryKeyword> findByCategoryIdOrderByKeywordAsc(Long categoryId);

    @org.springframework.data.jpa.repository.Query(
            "select keyword from CategoryKeyword keyword join fetch keyword.category category where category.active = true")
    List<CategoryKeyword> findAllOfActiveCategories();

    void deleteByCategoryId(Long categoryId);
}
