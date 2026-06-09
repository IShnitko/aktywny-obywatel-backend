package pl.edu.pwr.io;

public record RegisterUserResponseDto(
        Long userId,
        String verificationToken
) {
}