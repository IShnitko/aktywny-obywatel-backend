package pl.edu.pwr.io;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

//@Entity
//@Table(name = "analytics_stats")
@Data
@NoArgsConstructor
public class AnalyticsStat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String category;
    private Long totalComplaints;
    private Long totalRouted;

    public static AnalyticsStat init(String category) {
        AnalyticsStat stat = new AnalyticsStat();
        stat.category = category;
        stat.totalComplaints = 0L;
        stat.totalRouted = 0L;
        return stat;
    }

    public void incrementComplaints() { totalComplaints++; }
    public void incrementRouted()     { totalRouted++; }


}
