package pl.edu.pwr.io;

public record RegisterUserRequestDto(
        String email,
        String phoneNumber,
        String password,
        String firstName,
        String lastName
) {
}