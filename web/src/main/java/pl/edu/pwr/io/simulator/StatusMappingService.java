package pl.edu.pwr.io.simulator;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mapowanie zewnętrznych słowników statusów instytucji na status kanoniczny
 * portalu (WF-85, scenariusz S7). Każda instytucja posługuje się własnym
 * słownikiem — system tłumaczy kody, a nieznane kody oraz niedozwolone
 * cofnięcia statusu odrzuca z wpisem w dzienniku komunikatów przychodzących.
 */
@Service
public class StatusMappingService {

    /** Kolejność kanonicznego cyklu życia: NEW → ROUTED → IN_PROGRESS → RESOLVED (→ ARCHIVED). */
    private static final Map<String, Integer> CANONICAL_RANK = Map.of(
            "NEW", 0,
            "ROUTED", 1,
            "IN_PROGRESS", 2,
            "RESOLVED", 3,
            "ARCHIVED", 4
    );

    /** Zewnętrzne słowniki statusów per instytucja (kod zewnętrzny → status kanoniczny). */
    private static final Map<String, Map<String, String>> DICTIONARIES = buildDictionaries();

    private static Map<String, Map<String, String>> buildDictionaries() {
        Map<String, Map<String, String>> all = new LinkedHashMap<>();

        // ZDiUM — kanał REST PULL: system urzędu pobiera zgłoszenia i odsyła status
        Map<String, String> zdium = new LinkedHashMap<>();
        zdium.put("ZGŁOSZENIE_PRZYJĘTE", "ROUTED");
        zdium.put("PRZYJĘTE_DO_REALIZACJI", "IN_PROGRESS");
        zdium.put("ZAMKNIĘTE_POZYTYWNIE", "RESOLVED");
        all.put("ZDIUM", zdium);

        // ZZM — kanał REST PUSH + webhook w formacie własnym urzędu
        Map<String, String> zzm = new LinkedHashMap<>();
        zzm.put("ZLECENIE_UTWORZONE", "ROUTED");
        zzm.put("EKIPA_W_TERENIE", "IN_PROGRESS");
        zzm.put("WYKONANO", "RESOLVED");
        all.put("ZZM", zzm);

        // MPWiK — kanał REST PUSH + webhook
        Map<String, String> mpwik = new LinkedHashMap<>();
        mpwik.put("ZGŁOSZENIE_PRZYJĘTE", "ROUTED");
        mpwik.put("AWARIA_USUWANA", "IN_PROGRESS");
        mpwik.put("NAPRAWIONO", "RESOLVED");
        all.put("MPWIK", mpwik);

        // Ekosystem — kanał e-mail
        Map<String, String> ekosystem = new LinkedHashMap<>();
        ekosystem.put("PRZYJĘTO_DO_WYKONANIA", "ROUTED");
        ekosystem.put("WYKONANO", "RESOLVED");
        all.put("EKOSYSTEM", ekosystem);

        // Straż Miejska — kanał e-mail
        Map<String, String> sm = new LinkedHashMap<>();
        sm.put("INTERWENCJA_ROZPOCZĘTA", "IN_PROGRESS");
        sm.put("ZAKOŃCZONO_INTERWENCJĘ", "RESOLVED");
        all.put("SM", sm);

        // MPK — kanał e-mail
        Map<String, String> mpk = new LinkedHashMap<>();
        mpk.put("PRZYJĘTO", "ROUTED");
        mpk.put("WYKONANO", "RESOLVED");
        all.put("MPK", mpk);

        // WRO-311 — Geoportal Wrocławia, adapter Open311 GeoReport v2 (Faza 5):
        // statusy kanoniczne Open311 (open/closed) + polskie kody rozszerzone urzędu
        Map<String, String> wro311 = new LinkedHashMap<>();
        wro311.put("open", "IN_PROGRESS");
        wro311.put("closed", "RESOLVED");
        wro311.put("OPEN", "IN_PROGRESS");
        wro311.put("CLOSED", "RESOLVED");
        wro311.put("W_PRZYGOTOWANIU", "ROUTED");
        all.put("WRO-311", wro311);

        // Ogólny słownik Open311 GeoReport v2 — fallback dla instytucji adaptowanych
        // do standardu, bez własnego słownika (Faza 5: polling service requests)
        Map<String, String> open311 = new LinkedHashMap<>();
        open311.put("open", "IN_PROGRESS");
        open311.put("closed", "RESOLVED");
        open311.put("OPEN", "IN_PROGRESS");
        open311.put("CLOSED", "RESOLVED");
        all.put("OPEN311", open311);

        return all;
    }

    /**
     * @return status kanoniczny lub null, gdy kod zewnętrzny jest nieznany
     * (np. BŁĄD_WEWNĘTRZNY_XYZ) — taki komunikat zostaje odrzucony z logiem.
     */
    public String map(String institutionCode, String externalStatus) {
        if (externalStatus == null || externalStatus.isBlank()) return null;
        Map<String, String> dict = DICTIONARIES.get(normalizeCode(institutionCode));
        if (dict == null) return null;
        return dict.get(externalStatus.trim());
    }

    /**
     * Czy przejście jest dozwolone? Odrzucamy cofnięcie w tył
     * (np. IN_PROGRESS → NEW) oraz skok do statusu ARCHIVED z zewnątrz.
     */
    public boolean isTransitionAllowed(String currentCanonical, String targetCanonical) {
        Integer current = CANONICAL_RANK.get(currentCanonical);
        Integer target = CANONICAL_RANK.get(targetCanonical);
        if (target == null || "ARCHIVED".equals(targetCanonical)) return false;
        if (current == null) return true; // brak statusu zewnętrznego — start od zera
        return target >= current;
    }

    public Map<String, String> dictionary(String institutionCode) {
        Map<String, String> dict = DICTIONARIES.get(normalizeCode(institutionCode));
        return dict != null ? dict : Map.of();
    }

    public static int rankOf(String canonical) {
        Integer rank = CANONICAL_RANK.get(canonical);
        return rank == null ? -1 : rank;
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase();
    }
}
