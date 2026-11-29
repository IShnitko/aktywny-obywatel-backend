package pl.edu.pwr.io.events;

/**
 * Zdarzenie awaryjnego kanału e-mail (Faza 5): publikowane przez odporny pipeline
 * dostarczeń (routing) po wyczerpaniu prób REST / otwarciu CircuitBreaker /
 * błędzie niepodlegającym ponowieniu. Konsument (warstwa notyfikacji) wysyła
 * treść zgłoszenia kanałem e-mail (WF-26) przez EmailSender.
 *
 * Klucz idempotencji doręczenia pozostaje w rejestrze delivery — zdarzenie jest
 * notyfikacją o fallbacku, nie duplikuje klucza.
 */
public record DeliveryEmailFallbackEvent(
        Long complaintId,
        String institutionCode,
        String institutionName,
        String email,
        String subject,
        String body,
        String reason) {}
