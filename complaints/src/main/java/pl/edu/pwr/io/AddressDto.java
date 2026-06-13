package pl.edu.pwr.io;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AddressDto(
        @NotBlank(message = "Display name is required")
        String displayName,
        
        @NotNull(message = "Latitude is required")
        Double latitude,
        
        @NotNull(message = "Longitude is required")
        Double longitude,
        
        @NotNull(message = "OSM Place ID is required")
        Long osmPlaceId,
        
        @NotBlank(message = "Street is required")
        String street,
        
        @NotBlank(message = "House number is required")
        String houseNumber,
        
        @NotBlank(message = "City is required")
        String city,
        
        @NotBlank(message = "Postal code is required")
        String postalCode,
        
        @NotBlank(message = "Country is required")
        String country
) {}
