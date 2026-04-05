package pl.edu.pwr.io.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.ComplaintRequestDto;
import pl.edu.pwr.io.ComplaintResponseDto;
import pl.edu.pwr.io.ComplaintsService;
import pl.edu.pwr.io.common.ApiResponse;

import java.util.List;

@RestController
@RequestMapping("/api/complaints")
@RequiredArgsConstructor
public class ComplaintController {

    private final ComplaintsService complaintService;

    @PostMapping
    public ResponseEntity<ApiResponse<ComplaintResponseDto>> create(
            @RequestBody ComplaintRequestDto request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.ok(complaintService.create(request)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ComplaintResponseDto>> getById(
            @PathVariable Long id) {

        return ResponseEntity.ok(ApiResponse.ok(complaintService.getById(id)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ComplaintResponseDto>>> getAll() {

        return ResponseEntity.ok(ApiResponse.ok(complaintService.getAll()));
    }
}
