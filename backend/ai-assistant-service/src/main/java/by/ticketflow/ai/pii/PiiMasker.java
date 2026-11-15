package by.ticketflow.ai.pii;

import java.util.regex.Pattern;

/**
 * Маскирование персональных данных перед отправкой текста во внешнюю LLM (SPEC §9).
 *
 * <p>Заменяет:</p>
 * <ul>
 *   <li>адреса электронной почты — на {@code [EMAIL]};</li>
 *   <li>телефоны: международные с «+» ({@code +375 29 123-45-67}, {@code +7 (495) 123-45-67})
 *       и белорусские через «80» ({@code 8029 1234567}, {@code 8 (029) 123-45-67}) — на {@code [PHONE]};</li>
 *   <li>номера банковских карт: 13–19 цифр подряд или группами по 4 через пробел или дефис —
 *       на {@code [CARD]}.</li>
 * </ul>
 *
 * <p>Порядок важен: сначала почта, затем телефоны, затем карты. Иначе длинный международный
 * номер был бы принят за карту. Номера обращений ({@code TF-000123}), даты и суммы не изменяются:
 * в них меньше цифр подряд и нет ведущего «+» или «80».</p>
 */
public class PiiMasker {

    public static final String EMAIL = "[EMAIL]";
    public static final String PHONE = "[PHONE]";
    public static final String CARD = "[CARD]";

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}-]+(?:\\.[\\p{L}\\p{N}-]+)*\\.\\p{L}{2,}");

    /** «+», код страны и ещё 8–14 цифр с пробелами, скобками и дефисами между ними. */
    private static final Pattern INTERNATIONAL_PHONE = Pattern.compile(
            "\\+\\d(?:[\\s()-]{0,2}\\d){8,14}(?!\\d)");

    /** Белорусский формат через «8-0»: 80 29 123 45 67, 8 (029) 123-45-67. */
    private static final Pattern NATIONAL_PHONE = Pattern.compile(
            "(?<![\\p{L}\\d-])8[\\s(-]{0,2}0[\\s(-]{0,2}\\d{2}[\\s)-]{0,2}\\d{3}[\\s-]?\\d{2}[\\s-]?\\d{2}(?!\\d)");

    private static final Pattern CARD_PATTERN = Pattern.compile(
            "(?<![\\p{L}\\d-])(?:\\d{4}[ -]){3}\\d{1,7}(?![\\d-])|(?<![\\p{L}\\d-])\\d{13,19}(?![\\d-])");

    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = EMAIL_PATTERN.matcher(text).replaceAll(java.util.regex.Matcher.quoteReplacement(EMAIL));
        masked = INTERNATIONAL_PHONE.matcher(masked).replaceAll(java.util.regex.Matcher.quoteReplacement(PHONE));
        masked = NATIONAL_PHONE.matcher(masked).replaceAll(java.util.regex.Matcher.quoteReplacement(PHONE));
        return CARD_PATTERN.matcher(masked).replaceAll(java.util.regex.Matcher.quoteReplacement(CARD));
    }
}
