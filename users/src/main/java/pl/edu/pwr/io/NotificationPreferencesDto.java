package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Preferencje powiadomień użytkownika")
public record NotificationPreferencesDto(
        @Schema(description = "Kanały powiadomień") Channels channels,
        @Schema(description = "Zdarzenia, o których użytkownik chce być informowany") Events events
) {
    public record Channels(
            @Schema(description = "Kanał e-mail (zawsze aktywny)", example = "true") boolean email,
            @Schema(description = "Powiadomienia push", example = "false") boolean push,
            @Schema(description = "Powiadomienia w aplikacji", example = "true") boolean inApp
    ) {}

    public record Events(
            @Schema(description = "Zmiana statusu zgłoszenia", example = "true") boolean statusChange,
            @Schema(description = "Odpowiedź instytucji", example = "true") boolean authorityReply,
            @Schema(description = "Tygodniowe podsumowanie", example = "false") boolean weeklyDigest
    ) {}
}
