package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.UserProfileDto;

@Schema(description = "Zgłoszenie w widoku dla administratora (zawiera dane autora)")
public record AdminComplaintResponseDto(
        @Schema(description = "Dane zgłoszenia")
        ComplaintResponseDto complaint,
        
        @Schema(description = "Dane autora zgłoszenia")
        UserProfileDto author
) {
}
