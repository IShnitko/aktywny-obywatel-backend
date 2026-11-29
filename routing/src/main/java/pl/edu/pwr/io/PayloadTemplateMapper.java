package pl.edu.pwr.io;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Konfigurowalne mapowanie pól ładunku kanonicznego (CanonicalComplaintPayload)
 * na format oczekiwany przez system instytucji (Faza 5):
 *
 *  - JSON: domyślnie ładunek kanoniczny 1:1; przy zadanym szablonie — treść
 *    szablonu z podstawionymi placeholderami ${pole} (np. ${complaintId},
 *    ${title}, ${address}, ${urgent}).
 *  - XML: domyślnie prosty dokument XML z mapy; przy szablonie — treść szablonu.
 *
 * Szablon jest kontrolowany przez administratora (panel integracji), więc
 * podstawienie działa na wartościach kanonicznych bez dodatkowego escapingu —
 * wartości tekstowe wstawiane są as-is (admin odpowiada za poprawność struktury
 * dokumentu). Placeholder ${complaintId} zawsze dostępny (fallback na brakujące
 * pola — pusty ciąg).
 */
@Component
public class PayloadTemplateMapper {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z0-9_.]+)}");

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Wyrenderowany treść żądania + Content-Type dla instytucji. */
    public record RenderedBody(String body, String contentType) {}

    /**
     * Renderuje treść żądania dla instytucji z konfiguracji adaptera.
     * @param format        JSON | XML
     * @param template      szablon z placeholderami ${pole} lub null (domyślny render)
     * @param canonical     kanoniczna mapa pól zgłoszenia
     */
    public RenderedBody render(String format, String template, Map<String, Object> canonical) {
        boolean xml = "XML".equalsIgnoreCase(format);
        if (template != null && !template.isBlank()) {
            return new RenderedBody(applyTemplate(template, canonical), xml ? "application/xml" : "application/json");
        }
        return xml ? new RenderedBody(toXml(canonical, "complaint"), "application/xml")
                : new RenderedBody(toJson(canonical), "application/json");
    }

    /** Podstawienie placeholderów ${pole} wartościami kanonicznymi. */
    public String applyTemplate(String template, Map<String, Object> canonical) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            Object value = canonical.get(key);
            String replacement = value == null ? "" : scalarOf(value);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** Prosty render XML dla mapy kanonicznej (domyślny, bez szablonu). */
    public String toXml(Map<String, Object> data, String rootElement) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<")
                .append(rootElement).append(">\n");
        for (var e : data.entrySet()) {
            if (e.getValue() == null) continue;
            String tag = xmlTag(e.getKey());
            sb.append("  <").append(tag).append('>')
                    .append(escapeXml(scalarOf(e.getValue())))
                    .append("</").append(tag).append(">\n");
        }
        return sb.append("</").append(rootElement).append('>').toString();
    }

    /** Kanoniczna mapa → JSON (deterministyczna kolejność kluczy). */
    public String toJson(Map<String, Object> data) {
        try {
            return new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(
                    new LinkedHashMap<>(data));
        } catch (Exception e) {
            return String.valueOf(data);
        }
    }

    /** Parsuje odpowiedź JSON instytucji na mapę (odporna na pustą treść). */
    public Map<String, Object> parseJson(String body) {
        try {
            return objectMapper.readValue(body == null || body.isBlank() ? "{}" : body, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** Minimalny wyciąg wartości z odpowiedzi XML (pierwszy element o zadanej nazwie). */
    public String extractXmlElement(String xml, String element) {
        if (xml == null) return null;
        Matcher m = Pattern.compile("(?is)<" + Pattern.quote(element) + "\\s*>(.*?)</" + Pattern.quote(element) + ">")
                .matcher(xml);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String scalarOf(Object value) {
        if (value instanceof Map<?, ?> || value instanceof java.util.Collection<?>) {
            try {
                return new ObjectMapper().writeValueAsString(value);
            } catch (Exception e) {
                return String.valueOf(value);
            }
        }
        return String.valueOf(value);
    }

    private static String xmlTag(String key) {
        return key.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }
}
