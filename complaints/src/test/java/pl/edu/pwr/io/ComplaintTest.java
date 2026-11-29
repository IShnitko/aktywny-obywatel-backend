package pl.edu.pwr.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Complaint Entity Tests")
class ComplaintTest extends PostgresMinioTestcontainers {

    @Autowired
    private ComplaintRepository repository;

    private AddressData createTestAddress() {
        return new AddressData(
                "123 Main, Wroclaw", 51.1, 17.0, 111L,
                "Main", "123", "Wroclaw", "50-001", "Poland"
        );
    }

    @Test
    @DisplayName("Should create complaint with default status NEW")
    void testCreateComplaint() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(createTestAddress());
        complaint.setCategory("road");
        complaint.setDescription("Test description");

        // Act
        Complaint saved = repository.save(complaint);

        // Assert
        assertNotNull(saved.getId());
        assertEquals("Test", saved.getTitle());
        assertEquals(ComplaintStatus.NEW, saved.getStatus());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());
        assertNotNull(saved.getAddress());
        assertEquals("123 Main, Wroclaw", saved.getAddress().getDisplayName());
    }

    @Test
    @DisplayName("Should retrieve complaint by ID")
    void testRetrieveComplaint() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(createTestAddress());
        complaint.setCategory("road");
        complaint.setDescription("Test description");

        Complaint saved = repository.save(complaint);

        // Act
        Complaint retrieved = repository.findById(saved.getId()).orElse(null);

        // Assert
        assertNotNull(retrieved);
        assertEquals(saved.getId(), retrieved.getId());
        assertEquals("Test", retrieved.getTitle());
    }

    @Test
    @DisplayName("Should update complaint status")
    void testUpdateComplaintStatus() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(createTestAddress());
        complaint.setCategory("road");

        Complaint saved = repository.save(complaint);

        // Act
        saved.setStatus(ComplaintStatus.ROUTED);
        Complaint updated = repository.save(saved);

        // Assert
        assertEquals(ComplaintStatus.ROUTED, updated.getStatus());
    }

    @Test
    @DisplayName("Should delete complaint")
    void testDeleteComplaint() {
        // Arrange
        Complaint complaint = new Complaint();
        complaint.setTitle("Test");
        complaint.setAddress(createTestAddress());
        complaint.setCategory("road");

        Complaint saved = repository.save(complaint);
        Long id = saved.getId();

        // Act
        repository.deleteById(id);

        // Assert
        assertFalse(repository.findById(id).isPresent());
    }
}
