package pl.edu.pwr.io.events;

public record PasswordResetRequestedEvent(
        String email,
        String token
) {}
