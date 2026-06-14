package pl.edu.pwr.io;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Dane adresowe z OpenStreetMap")
public record AddressDto(
        @NotBlank(message = "Display name is required")
        @Schema(description = "Pełny sformatowany adres", example = "Plac Grunwaldzki 1, 50-377 Wrocław, Polska")
        String displayName,
        
        @NotNull(message = "Latitude is required")
        @Schema(description = "Szerokość geograficzna", example = "51.107883")
        Double latitude,
        
        @NotNull(message = "Longitude is required")
        @Schema(description = "Długość geograficzna", example = "17.038538")
        Double longitude,
        
        @NotNull(message = "OSM Place ID is required")
        @Schema(description = "Identyfikator miejsca OSM", example = "123456789")
        Long osmPlaceId,
        
        @Schema(description = "Ulica", example = "Plac Grunwaldzki")
        String street,
        
        @Schema(description = "Numer budynku", example = "1")
        String houseNumber,
        
        @Schema(description = "Miasto", example = "Wrocław")
        String city,
        
        @Schema(description = "Kod pocztowy", example = "50-377")
        String postalCode,
        
        @Schema(description = "Kraj", example = "Polska")
        String country
) {}
