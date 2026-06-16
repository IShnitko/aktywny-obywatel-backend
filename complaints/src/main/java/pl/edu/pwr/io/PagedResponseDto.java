package pl.edu.pwr.io;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Stronicowana odpowiedź")
public record PagedResponseDto<T>(
        @Schema(description = "Lista elementów na danej stronie")
        List<T> content,
        
        @Schema(description = "Numer aktualnej strony (od 0)", example = "0")
        int pageNumber,
        
        @Schema(description = "Rozmiar strony", example = "20")
        int pageSize,
        
        @Schema(description = "Całkowita liczba elementów", example = "100")
        long totalElements,
        
        @Schema(description = "Całkowita liczba stron", example = "5")
        int totalPages
) {
}
