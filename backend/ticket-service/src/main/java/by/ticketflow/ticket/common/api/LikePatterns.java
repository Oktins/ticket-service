package by.ticketflow.ticket.common.api;

import java.util.Locale;

public final class LikePatterns {

    private LikePatterns() {
    }

    public static String contains(String raw) {
        return "%" + escape(raw.trim().toLowerCase(Locale.ROOT)) + "%";
    }

    public static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
