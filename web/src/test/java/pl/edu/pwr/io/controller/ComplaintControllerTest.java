package pl.edu.pwr.io.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import pl.edu.pwr.io.*;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ComplaintController.class)
@org.springframework.test.context.ActiveProfiles("test")
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc(addFilters = false)
@DisplayName("ComplaintController Integration Tests")
class ComplaintControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ComplaintsService complaintService;

    @MockitoBean
    private FileUploadService fileUploadService;

    @MockitoBean
    private pl.edu.pwr.io.RoutingAdminService routingAdminService;

    @MockitoBean
    private pl.edu.pwr.io.controller.CurrentUserResolver currentUser;

    @MockitoBean
    private pl.edu.pwr.io.CategoryService categoryService;

    private ComplaintResponseDto complaintDto;
    private ComplaintRequestDto requestDto;
    private FileAttachmentDto fileDto;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.when(currentUser.requireUserId()).thenReturn(1L);
        org.mockito.Mockito.when(currentUser.currentUserIdOrNull()).thenReturn(1L);
        AddressDto testAddress = new AddressDto(
                "123 Main St, Wroclaw", 51.1, 17.0, 111L,
                "Main St", "123", "Wroclaw", "50-001", "Poland"
        );

        requestDto = new ComplaintRequestDto(
                "Test Complaint",
                testAddress,
                "road",
                "Test description",
                false,
                1L
        );

        complaintDto = new ComplaintResponseDto(
                1L,
                "Test Complaint",
                testAddress,
                "road",
                "Test description",
                ComplaintStatus.NEW,
                java.time.LocalDateTime.now(),
                java.time.LocalDateTime.now(),
                1L,
                null,
                0,
                false,
                0L,
                null,
                java.util.Collections.emptyList()
        );

        fileDto = new FileAttachmentDto(
                1L,
                "test.pdf",
                "complaint-1/uuid_test.pdf",
                "application/pdf",
                1024L,
                java.time.LocalDateTime.now().toString()
        );
    }

    @Test
    @DisplayName("Should create complaint successfully")
    void testCreateComplaint() throws Exception {
        // Arrange
        when(complaintService.create(any(ComplaintRequestDto.class))).thenReturn(complaintDto);

        // Act & Assert
        mockMvc.perform(post("/api/complaints")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.title").value("Test Complaint"));

        verify(complaintService, times(1)).create(any(ComplaintRequestDto.class));
    }

    @Test
    @DisplayName("Should get complaint by ID")
    void testGetComplaintById() throws Exception {
        // Arrange
        when(complaintService.getById(1L)).thenReturn(complaintDto);

        // Act & Assert
        mockMvc.perform(get("/api/complaints/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.title").value("Test Complaint"));

        verify(complaintService, times(1)).getById(1L);
    }

    @Test
    @DisplayName("Should fetch all complaints")
    void testGetAllComplaints() throws Exception {
        // Arrange
        List<ComplaintResponseDto> complaints = List.of(complaintDto);
        pl.edu.pwr.io.PagedResponseDto<ComplaintResponseDto> paged = new pl.edu.pwr.io.PagedResponseDto<>(complaints, 0, 20, 1, 1);
        when(complaintService.getAll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(paged);

        // Act & Assert
        mockMvc.perform(get("/api/complaints")
                .param("page", "0")
                .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1L))
                .andExpect(jsonPath("$.content[0].title").value("Test Complaint"))
                .andExpect(jsonPath("$.pageNumber").value(0))
                .andExpect(jsonPath("$.pageSize").value(20));

        verify(complaintService, times(1)).getAll(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Should upload file attachment")
    void testUploadAttachment() throws Exception {
        // Arrange
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.pdf",
                "application/pdf",
                "test content".getBytes()
        );

        when(fileUploadService.uploadAttachment(1L, file)).thenReturn(fileDto);

        // Act & Assert
        mockMvc.perform(multipart("/api/complaints/1/attachments")
                .file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("test.pdf"));

        verify(fileUploadService, times(1)).uploadAttachment(anyLong(), any());
    }

    @Test
    @DisplayName("Should get complaint attachments")
    void testGetAttachments() throws Exception {
        // Arrange
        List<FileAttachmentDto> files = List.of(fileDto);
        when(fileUploadService.getAttachmentsByComplaint(1L)).thenReturn(files);

        // Act & Assert
        mockMvc.perform(get("/api/complaints/1/attachments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1L))
                .andExpect(jsonPath("$[0].fileName").value("test.pdf"));

        verify(fileUploadService, times(1)).getAttachmentsByComplaint(1L);
    }

    @Test
    @DisplayName("Should delete attachment")
    void testDeleteAttachment() throws Exception {
        // Arrange
        doNothing().when(fileUploadService).deleteAttachment(1L);

        // Act & Assert
        mockMvc.perform(delete("/api/complaints/attachments/1"))
                .andExpect(status().isOk());

        verify(fileUploadService, times(1)).deleteAttachment(1L);
    }
}

