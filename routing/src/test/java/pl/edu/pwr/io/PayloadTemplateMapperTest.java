package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("PayloadTemplateMapper — konfigurowalne mapowanie pól JSON/XML (Faza 5)")
class PayloadTemplateMapperTest {

    private final PayloadTemplateMapper mapper = new PayloadTemplateMapper();

    private Map<String, Object> canonical() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("complaintId", 7L);
        payload.put("title", "Dziura w jezdni");
        payload.put("category", "roads");
        payload.put("address", "ul. Testowa 1");
        payload.put("urgent", true);
        return payload;
    }

    @Test
    @DisplayName("JSON bez szablonu: ładunek kanoniczny 1:1")
    void rendersCanonicalJsonByDefault() {
        PayloadTemplateMapper.RenderedBody body = mapper.render("JSON", null, canonical());
        assertEquals("application/json", body.contentType());
        assertTrue(body.body().contains("\"complaintId\" : 7"));
        assertTrue(body.body().contains("Dziura w jezdni"));
    }

    @Test
    @DisplayName("JSON z szablonem: placeholdery ${pole} podstawione wartościami kanonicznymi")
    void appliesJsonTemplate() {
        String template = "{\"externalId\":\"${complaintId}\",\"subject\":\"${title}\",\"cat\":\"${category}\"}";
        PayloadTemplateMapper.RenderedBody body = mapper.render("JSON", template, canonical());
        assertEquals("application/json", body.contentType());
        assertTrue(body.body().contains("\"externalId\":\"7\""));
        assertTrue(body.body().contains("\"subject\":\"Dziura w jezdni\""));
        assertTrue(body.body().contains("\"cat\":\"roads\""));
    }

    @Test
    @DisplayName("XML bez szablonu: dokument XML z mapy kanonicznej")
    void rendersXmlByDefault() {
        PayloadTemplateMapper.RenderedBody body = mapper.render("XML", null, canonical());
        assertEquals("application/xml", body.contentType());
        assertTrue(body.body().startsWith("<?xml"));
        assertTrue(body.body().contains("<complaintId>7</complaintId>"));
        assertTrue(body.body().contains("<address>ul. Testowa 1</address>"));
    }

    @Test
    @DisplayName("XML z szablonem: treść szablonu z podstawieniem")
    void appliesXmlTemplate() {
        String template = "<request><id>${complaintId}</id><urgent>${urgent}</urgent></request>";
        PayloadTemplateMapper.RenderedBody body = mapper.render("XML", template, canonical());
        assertEquals("application/xml", body.contentType());
        assertTrue(body.body().contains("<id>7</id>"));
        assertTrue(body.body().contains("<urgent>true</urgent>"));
    }

    @Test
    @DisplayName("Brakujące pole w kanonicznej mapie → pusty ciąg (brak NPE)")
    void missingPlaceholderRendersEmpty() {
        String out = mapper.applyTemplate("[${doesNotExist}]", canonical());
        assertEquals("[]", out);
    }

    @Test
    @DisplayName("parseJson: poprawny JSON → mapa, pusta treść → pusta mapa")
    void parsesJsonSafely() {
        Map<String, Object> parsed = mapper.parseJson("{\"service_request_id\":\"42\"}");
        assertEquals("42", parsed.get("service_request_id"));
        assertTrue(mapper.parseJson(null).isEmpty());
        assertTrue(mapper.parseJson("not-json{{").isEmpty());
    }

    @Test
    @DisplayName("extractXmlElement: wyciąga wartość elementu z odpowiedzi XML")
    void extractsXmlElement() {
        String xml = "<response><service_request_id>ABC-9</service_request_id><status>open</status></response>";
        assertEquals("ABC-9", mapper.extractXmlElement(xml, "service_request_id"));
        assertEquals("open", mapper.extractXmlElement(xml, "status"));
        assertNull(mapper.extractXmlElement(xml, "brak"));
        assertNull(mapper.extractXmlElement(null, "status"));
    }
}
