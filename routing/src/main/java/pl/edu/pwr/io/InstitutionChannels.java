package pl.edu.pwr.io;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Rejestr instytucji zewnętrznych (WF-85, scenariusz S7).
 * Każda instytucja ma przypisany kanał integracji:
 *  - REST_PULL  — system instytucji sam odpytuje nasze API (X-Api-Key),
 *  - REST_PUSH  — nasz moduł routingu wysyła zgłoszenie wywołaniem wychodzącym
 *                 (CanonicalComplaintPayload + Idempotency-Key) do systemu instytucji,
 *  - EMAIL      — strukturyzowane powiadomienie e-mail (kanał awaryjny WF-26).
 *
 * Klucz API instytucji (X-Api-Key) jest jawny wyłącznie w środowisku demo
 * (symulator dyplomowy) — w bazie przechowywany jest wyłącznie skrót BCrypt.
 */
public final class InstitutionChannels {

    public enum Channel { REST_PULL, REST_PUSH, EMAIL }

    public record Spec(String code, String fullName, Channel channel, String apiKey) {}

    public static final Spec ZDIUM = new Spec(
            "ZDIUM", "Zarząd Dróg i Utrzymania Miasta we Wrocławiu",
            Channel.REST_PULL, "zdium-int-key-2026");
    public static final Spec ZZM = new Spec(
            "ZZM", "Zarząd Zieleni Miejskiej we Wrocławiu",
            Channel.REST_PUSH, "zzm-int-key-2026");
    public static final Spec MPWIK = new Spec(
            "MPWIK", "Miejskie Przedsiębiorstwo Wodociągów i Kanalizacji we Wrocławiu",
            Channel.REST_PUSH, "mpwik-int-key-2026");
    public static final Spec EKOSYSTEM = new Spec(
            "EKOSYSTEM", "Ekosystem Sp. z o.o.",
            Channel.EMAIL, "ekosystem-int-key-2026");
    public static final Spec SM = new Spec(
            "SM", "Straż Miejska Wrocławia",
            Channel.EMAIL, "smw-int-key-2026");
    public static final Spec MPK = new Spec(
            "MPK", "Miejskie Przedsiębiorstwo Komunikacyjne we Wrocławiu",
            Channel.EMAIL, "mpk-int-key-2026");
    /** Faza 5: instytucja Open311 GeoReport v2 (otwarty standard service requests). */
    public static final Spec WRO311 = new Spec(
            "WRO-311", "Wrocław Geoportal 311 (Open311)",
            Channel.REST_PUSH, "wro311-int-key-2026");

    public static final List<Spec> ALL = List.of(ZDIUM, ZZM, MPWIK, EKOSYSTEM, SM, MPK, WRO311);

    private InstitutionChannels() {}

    /** Instytucja po pełnej nazwie wydziału (nazwa jest unikalna w tabeli departments). */
    public static Optional<Spec> byFullName(String fullName) {
        if (fullName == null) return Optional.empty();
        return ALL.stream().filter(s -> s.fullName().equalsIgnoreCase(fullName.trim())).findFirst();
    }

    /** Instytucja po kodzie (ZDIUM, ZZM, MPWIK, EKOSYSTEM, SM, MPK). */
    public static Optional<Spec> byCode(String code) {
        if (code == null) return Optional.empty();
        return ALL.stream().filter(s -> s.code().equalsIgnoreCase(code.trim())).findFirst();
    }

    /** Kanoniczny klucz idempotencji dla pary zgłoszenie + instytucja (WF-87, WNF-50). */
    public static String idempotencyKey(Long complaintId, String code) {
        return "idem-complaint-" + complaintId + "-" + code.toLowerCase();
    }
}
