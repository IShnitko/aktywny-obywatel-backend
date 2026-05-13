package pl.edu.pwr.io;

public record LoginResponse(
    String token,
    String email,
    String role,
    Boolean apiToken
) {}