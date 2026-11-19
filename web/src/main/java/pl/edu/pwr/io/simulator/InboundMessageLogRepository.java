package pl.edu.pwr.io.simulator;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InboundMessageLogRepository extends JpaRepository<InboundMessageLog, Long> {

    List<InboundMessageLog> findTop100ByOrderByReceivedAtDesc();

    List<InboundMessageLog> findTop50ByInstitutionCodeOrderByReceivedAtDesc(String institutionCode);
}
