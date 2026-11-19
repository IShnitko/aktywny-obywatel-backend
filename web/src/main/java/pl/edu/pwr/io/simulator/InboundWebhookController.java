package pl.edu.pwr.io.simulator;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Publiczny punkt wejścia WEBHOOK od systemów zewnętrznych instytucji
 * (WF-88, scenariusz S7). Instytucja (np. ZZM po kanale REST PUSH) odsyła
 * asynchronicznie aktualizację statusu WE WŁASNYM FORMACIE — kod zewnętrzny
 * (np. EKIPA_W_TERENIE, ZAMKNIĘTE_POZYTYWNIE) zostaje zmapowany na status
 * kanoniczny portalu; nieznane kody i cofnięcia są odrzucane z wpisem w dzienniku.
 */
@RestController
@RequestMapping("/inbound")
@RequiredArgsConstructor
@Tag(name = "Webhooki instytucji", description = "Punkt wejścia webhooków systemów zewnętrznych (format własny urzędu)")
public class InboundWebhookController {

    private final InboundWebhookService webhookService;

    @PostMapping("/{institutionCode}")
    @Operation(summary = "Webhook instytucji: aktualizacja statusu we własnym formacie (mapowanie WF-85)")
    public ResponseEntity<InboundWebhookService.WebhookResult> inbound(
            @PathVariable String institutionCode,
            @RequestBody InboundWebhookService.ExternalStatusUpdate body) {

        InboundWebhookService.WebhookResult result =
                webhookService.process(institutionCode, body, "WEBHOOK");

        return ResponseEntity
                .status(result.accepted()
                        ? org.springframework.http.HttpStatus.OK
                        : org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY)
                .body(result);
    }
}
