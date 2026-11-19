package pl.edu.pwr.io.simulator;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stan symulatora systemów zewnętrznych (Chaos Engineering, scenariusz S7).
 * Dla każdej instytucji trzymamy tryb pracy zewnętrznego serwera:
 *  - ONLINE  — normalna praca (200 OK),
 *  - DELAY   — odpowiedź opóźniona (>5 s) → timeout klienta PUSH,
 *  - DOWN    — awaria serwera instytucji (503 Service Unavailable).
 * Stan jest w pamięci symulatora — jak awaria prawdziwego serwera, znika
 * po restarcie; rejestr dostarczeń portalu (baza) zachowuje historię prób.
 */
@Service
public class InstitutionSimulatorService {

    public enum Mode { ONLINE, DELAY, DOWN }

    public record InstitutionState(String code, String mode, String modeChangedAt, int inboxCount) {}

    private final Map<String, Mode> modes = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> changedAt = new ConcurrentHashMap<>();
    /** Opóźnienie odpowiedzi w trybie DELAY (musi przekraczać read-timeout klienta PUSH = 5 s). */
    static final long DELAY_MILLIS = 6500;

    public Mode modeOf(String institutionCode) {
        return modes.getOrDefault(normalize(institutionCode), Mode.ONLINE);
    }

    public void setMode(String institutionCode, Mode mode) {
        String code = normalize(institutionCode);
        modes.put(code, mode);
        changedAt.put(code, LocalDateTime.now());
    }

    /** Symulacja zachowania zewnętrznego serwera — rzucenie wyjątku 503 lub sen w trybie DELAY. */
    public void applyChaos(String institutionCode) {
        Mode mode = modeOf(institutionCode);
        if (mode == Mode.DOWN) {
            throw new SimulatorUnavailableException(institutionCode);
        }
        if (mode == Mode.DELAY) {
            try {
                Thread.sleep(DELAY_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public record InstitutionStateView(String code, String mode, String modeChangedAt) {}

    public static class SimulatorUnavailableException extends RuntimeException {
        public SimulatorUnavailableException(String institutionCode) {
            super("Symulator instytucji " + institutionCode + ": awaria serwera (503)");
        }
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase();
    }
}
