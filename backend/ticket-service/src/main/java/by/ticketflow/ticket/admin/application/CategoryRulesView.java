package by.ticketflow.ticket.admin.application;

import java.util.Map;

/**
 * Активная категория с ключевыми словами (основа слова → вес) для классификации по правилам.
 */
public record CategoryRulesView(Long id, String code, Map<String, Integer> keywords) {
}
