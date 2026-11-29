package pl.edu.pwr.io.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import pl.edu.pwr.io.common.AuditAction;
import pl.edu.pwr.io.common.AuditLog;
import pl.edu.pwr.io.common.AuditLogRepository;
import pl.edu.pwr.io.common.AuditService;
import pl.edu.pwr.io.controller.CurrentUserResolver;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Przegląd niezmiennego dziennika audytu (Faza 4): filtry po działaniu, aktorze,
 * celu i przedziale czasu + eksport CSV. Każdy eksport sam jest rejestrowany
 * w dzienniku (AUDIT_LOG_EXPORTED) — dostęp do audytu jest audytowany.
 */
@RestController
@RequestMapping("/api/admin/audit")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Dziennik audytu", description = "Niezmienny dziennik zdarzeń (RODO/audyt)")
@SecurityRequirement(name = "bearerAuth")
public class AdminAuditController {

    private final AuditLogRepository auditLogRepository;
    private final AuditService audit;
    private final CurrentUserResolver currentUser;

    @GetMapping
    @Operation(summary = "Wpisy dziennika audytu z filtrami (działanie, aktor, cel, zakres czasu)")
    public ResponseEntity<?> list(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String actorRole,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {

        AuditAction parsedAction = parseAction(action);
        LocalDateTime fromDate = parseDateTime(from, "from");
        LocalDateTime toDate = parseDateTime(to, "to");
        int pageSize = Math.min(Math.max(size, 1), 200);

        Page<AuditLog> result = auditLogRepository.findAll(
                AuditLogRepository.Specifications.withFilters(
                        parsedAction, actorId, actorRole, targetType, targetId, fromDate, toDate),
                PageRequest.of(Math.max(page, 0), pageSize, Sort.by(Sort.Direction.DESC, "timestamp")));

        List<Map<String, Object>> entries = result.getContent().stream().map(AdminAuditController::toMap).toList();
        return ResponseEntity.ok(new PagedAuditResponse(entries, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages()));
    }

    @GetMapping("/export")
    @Operation(summary = "Eksport przefiltrowanego dziennika audytu do CSV (sam eksport jest audytowany)")
    public ResponseEntity<byte[]> exportCsv(
            HttpServletRequest request,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String actorRole,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        AuditAction parsedAction = parseAction(action);
        LocalDateTime fromDate = parseDateTime(from, "from");
        LocalDateTime toDate = parseDateTime(to, "to");

        List<AuditLog> entries = auditLogRepository.findAll(
                AuditLogRepository.Specifications.withFilters(
                        parsedAction, actorId, actorRole, targetType, targetId, fromDate, toDate),
                Sort.by(Sort.Direction.DESC, "timestamp"));

        Long actor = currentUser.currentUserIdOrNull();
        Map<String, Object> exportMetadata = new java.util.LinkedHashMap<>();
        exportMetadata.put("rows", entries.size());
        if (parsedAction != null) {
            exportMetadata.put("actionFilter", parsedAction.name());
        }
        audit.record(AuditAction.AUDIT_LOG_EXPORTED, actor, "ADMIN", "AUDIT_LOG",
                exportMetadata, AuditService.hashIp(request.getRemoteAddr()));

        StringBuilder csv = new StringBuilder();
        csv.append('\uFEFF');
        csv.append("ID;Data;Aktor ID;Rola aktora;Dzialanie;Typ celu;ID celu;Metadane;Hash IP\n");
        for (AuditLog entry : entries) {
            csv.append(String.format("%d;\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\";\"%s\"\n",
                    entry.getId(),
                    entry.getTimestamp(),
                    entry.getActorId(),
                    safe(entry.getActorRole()),
                    safe(entry.getAction()),
                    safe(entry.getTargetType()),
                    safe(entry.getTargetId()),
                    safe(entry.getMetadataJson()).replace("\"", "\"\""),
                    safe(entry.getIpHash())));
        }
        byte[] bytes = csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.parseMediaType("text/csv"));
        headers.setContentDispositionFormData("attachment", "dziennik-audytu.csv");
        return new ResponseEntity<>(bytes, headers, org.springframework.http.HttpStatus.OK);
    }

    public record PagedAuditResponse(List<Map<String, Object>> content, int pageNumber, int pageSize,
                                     long totalElements, int totalPages) {}

    private static Map<String, Object> toMap(AuditLog entry) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("id", entry.getId());
        map.put("timestamp", entry.getTimestamp());
        map.put("actorId", entry.getActorId());
        map.put("actorRole", entry.getActorRole());
        map.put("action", entry.getAction());
        map.put("targetType", entry.getTargetType());
        map.put("targetId", entry.getTargetId());
        map.put("metadataJson", entry.getMetadataJson());
        map.put("ipHash", entry.getIpHash());
        return map;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static AuditAction parseAction(String action) {
        if (action == null || action.isBlank() || "ALL".equals(action)) {
            return null;
        }
        try {
            return AuditAction.valueOf(action);
        } catch (IllegalArgumentException e) {
            throw new pl.edu.pwr.io.common.BusinessException(
                    "Nieznane działanie audytu: " + action,
                    org.springframework.http.HttpStatus.BAD_REQUEST);
        }
    }

    private static LocalDateTime parseDateTime(String value, String param) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new pl.edu.pwr.io.common.BusinessException(
                    "Nieprawidłowy format daty dla '" + param + "' (oczekiwano ISO-8601)",
                    org.springframework.http.HttpStatus.BAD_REQUEST);
        }
    }
}
