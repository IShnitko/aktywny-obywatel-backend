package pl.edu.pwr.io;

public record DepartmentDto(
        Long id,
        String name,
        String email,
        String apiUrl,
        String integrationType,
        String oauthTokenUrl,
        String oauthClientId,
        String oauthSecretReference,
        String oauthScope,
        String open311ServiceCode
) {
    public static DepartmentDto from(Department d) {
        return new DepartmentDto(
                d.getId(),
                d.getName(),
                d.getEmail(),
                d.getApiUrl(),
                d.getIntegrationType(),
                d.getOauthTokenUrl(),
                d.getOauthClientId(),
                d.getOauthSecretReference(),
                d.getOauthScope(),
                d.getOpen311ServiceCode());
    }
}
