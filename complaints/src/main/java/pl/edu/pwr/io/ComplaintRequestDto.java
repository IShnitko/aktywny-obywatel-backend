package pl.edu.pwr.io;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ComplaintRequestDto(
         @NotBlank(message = "Title is required")
         String title,
         
         @Valid
         @NotNull(message = "Address is required")
         AddressDto address,
         
         @NotBlank(message = "Category is required")
         String category,
         
         @NotBlank(message = "Description is required")
         String description,
         
         @NotNull(message = "User ID is required")
         Long userId
) {}
