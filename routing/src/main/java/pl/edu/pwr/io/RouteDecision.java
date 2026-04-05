package pl.edu.pwr.io;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "route_decisions")
@Data
@NoArgsConstructor
public class RouteDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long complaintId;
    private String departmentCode;
    private String departmentEmail;
    private String departmentName;
    private LocalDateTime decidedAt;
}