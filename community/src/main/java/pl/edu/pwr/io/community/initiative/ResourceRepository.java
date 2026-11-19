package pl.edu.pwr.io.community.initiative;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ResourceRepository extends JpaRepository<Resource, Long> {
    List<Resource> findByInitiativeId(Long initiativeId);
}
