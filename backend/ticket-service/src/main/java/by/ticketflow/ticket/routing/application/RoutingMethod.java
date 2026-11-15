package by.ticketflow.ticket.routing.application;

/**
 * Способ, которым алгоритм 1 определил категорию обращения.
 */
public enum RoutingMethod {
    AI("ИИ"),
    RULES("правила");

    private final String label;

    RoutingMethod(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
