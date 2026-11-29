package pl.edu.pwr.io.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

/**
 * Serwis niezmiennego dziennika audytu (Faza 4, RODO/audyt).
 *
 * Wyłącznie ZAPIS nowych wpisów — nie ma metod aktualizacji ani usuwania
 * (niezaprzeczalność: audyt musi przeżyć próbę „wyczyszczenia śladów”).
 * Metadane serializowane do JSON; pełny adres IP nigdy nie trafia do bazy —
 * tylko skrócony hash SHA-256 ({@link #hashIp}).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper;

    /**
     * Rejestruje zdarzenie audytu. Wykonywane w bieżącej transakcji — wpis audytu
     * jest trwały dokładnie wtedy, gdy trwała jest akcja, którą audytuje.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditAction action, Long actorId, String actorRole,
                       String targetType, String targetId,
                       Map<String, Object> metadata, String ipHash) {
        try {
            repository.save(AuditLog.of(action, actorId, actorRole, targetType, targetId,
                    metadata == null ? null : writeJson(metadata), ipHash));
        } catch (RuntimeException ex) {
            // Audyt NIGDY nie łamie akcji biznesowej, ale jej brak musi być widoczny w logach.
            log.error("Nie udało się zapisać wpisu audytu (action={}, target={}/{})",
                    action, targetType, targetId, ex);
            throw ex;
        }
    }

    /** Wariant z celem liczbowym (zgłoszenie, konto, wiadomość…). */
    public void record(AuditAction action, Long actorId, String actorRole,
                       String targetType, Long targetId,
                       Map<String, Object> metadata, String ipHash) {
        record(action, actorId, actorRole, targetType,
                targetId == null ? null : String.valueOf(targetId), metadata, ipHash);
    }

    /** Cel nieokreślony (np. eksport całości) — jawna identyfikacja sygnatury dla null. */
    public void record(AuditAction action, Long actorId, String actorRole, String targetType,
                       Map<String, Object> metadata, String ipHash) {
        record(action, actorId, actorRole, targetType, (String) null, metadata, ipHash);
    }

    /** Hash IP do audytu: SHA-256 skrócony do 32 znaków (bez pełnego adresu). */
    public static String hashIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(ip.getBytes(StandardCharsets.UTF_8)))
                    .substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 niedostępny", e);
        }
    }

    private String writeJson(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            log.warn("Metadane audytu nie są serializowalne do JSON – zapisuję nazwy kluczy", e);
            return metadata.keySet().toString();
        }
    }
}
