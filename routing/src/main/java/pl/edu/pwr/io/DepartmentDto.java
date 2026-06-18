package pl.edu.pwr.io;

public record DepartmentDto(
        Long id,
        String name,
        String email,
        String apiUrl
) {
    public static DepartmentDto from(Department d) {
        return new DepartmentDto(d.getId(), d.getName(), d.getEmail(), d.getApiUrl());
    }
}
