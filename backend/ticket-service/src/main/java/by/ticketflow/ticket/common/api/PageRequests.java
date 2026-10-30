package by.ticketflow.ticket.common.api;

import by.ticketflow.ticket.common.exception.RequestValidationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Map;
import java.util.Set;

/**
 * Разбирает параметры пагинации и сортировки. Поле сортировки обязано входить в белый список.
 */
public final class PageRequests {

    public static final Map<String, String> TICKET_SORT = Map.of(
            "createdAt", "createdAt",
            "updatedAt", "updatedAt",
            "resolutionDueAt", "resolutionDueAt",
            "priority", "priorityRank",
            "status", "status",
            "number", "number");

    public static final Map<String, String> USER_SORT = Map.of(
            "createdAt", "createdAt",
            "fullName", "fullName",
            "email", "email");

    private PageRequests() {
    }

    public static Pageable of(int page, int size, String sort, Map<String, String> allowed, String defaultField) {
        if (page < 0) {
            throw new RequestValidationException("Номер страницы не может быть отрицательным");
        }
        if (size < 1 || size > 100) {
            throw new RequestValidationException("Размер страницы должен быть от 1 до 100");
        }
        return PageRequest.of(page, size, resolve(sort, allowed, defaultField));
    }

    public static Sort resolve(String sort, Map<String, String> allowed, String defaultField) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.DESC, allowed.get(defaultField));
        }
        String[] parts = sort.split(",", 2);
        String field = parts[0].trim();
        if (!allowed.containsKey(field)) {
            throw new RequestValidationException(
                    "Сортировка по полю «" + field + "» запрещена. Допустимы: " + String.join(", ", allowed.keySet()));
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2 && !parts[1].isBlank()) {
            String raw = parts[1].trim();
            if (!raw.equalsIgnoreCase("asc") && !raw.equalsIgnoreCase("desc")) {
                throw new RequestValidationException("Направление сортировки должно быть asc или desc");
            }
            direction = Sort.Direction.fromString(raw);
        }
        return Sort.by(direction, allowed.get(field));
    }

    public static Set<String> allowedFields(Map<String, String> allowed) {
        return allowed.keySet();
    }
}
