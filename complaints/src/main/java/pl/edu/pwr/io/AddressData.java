package pl.edu.pwr.io;

import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AddressData {

    private String displayName;
    private Double latitude;
    private Double longitude;
    private Long osmPlaceId;
    private String street;
    private String houseNumber;
    private String city;
    private String postalCode;
    private String country;
}
