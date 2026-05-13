package pl.edu.pwr.io;

public record LoginRequest(
    String email,
    String password,
    Boolean apiToken
){ }