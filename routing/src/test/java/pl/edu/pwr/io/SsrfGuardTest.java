package pl.edu.pwr.io;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SsrfGuard – blokada loopback/link-local/RFC1918/metadata dla wywołań wychodzących")
class SsrfGuardTest {

    @Test
    @DisplayName("Publiczny adres instytucji dozwolony (HTTPS)")
    void publicUrlAllowed() {
        SsrfGuard guard = new SsrfGuard(false, true);
        // przykładowa domena instytucji z migracji V11 (adres publiczny)
        SsrfGuard.Verdict verdict = guard.check("https://8.8.8.8/inbox"); // publiczny IP (DNS nie zawsze dostępny w CI)
        assertTrue(verdict.allowed(), () -> "oczekiwano dozwolone: " + verdict.reason());
    }

    @Test
    @DisplayName("Loopback zablokowany w trybie prod (allow-private=false)")
    void loopbackBlockedInProdMode() {
        SsrfGuard guard = new SsrfGuard(false, false);
        SsrfGuard.Verdict verdict = guard.check("http://localhost:8080/external-simulator/inbox");
        assertFalse(verdict.allowed());
    }

    @Test
    @DisplayName("RFC1918 i link-local (metadata AWS/GCP/Azure) zablokowane w trybie prod")
    void privateRangesBlockedInProdMode() {
        SsrfGuard guard = new SsrfGuard(false, false);
        for (String url : new String[]{
                "http://10.0.0.5/api",
                "http://172.16.3.9/api",
                "http://192.168.1.1/api",
                "http://169.254.169.254/latest/meta-data/"}) {
            assertFalse(guard.check(url).allowed(), "ma być zablokowany: " + url);
        }
    }

    @Test
    @DisplayName("Profil prod: HTTP odrzucone (wymagany HTTPS)")
    void httpRejectedWhenHttpsOnly() {
        SsrfGuard guard = new SsrfGuard(false, true);
        assertFalse(guard.check("http://8.8.8.8/inbox").allowed());
        assertTrue(guard.check("https://8.8.8.8/inbox").allowed());
    }

    @Test
    @DisplayName("Dev/demo: prywatne adresy świadomie dopuszczone (symulator na localhost)")
    void privateAllowedForDev() {
        SsrfGuard guard = new SsrfGuard(true, false);
        assertTrue(guard.check("http://localhost:8080/external-simulator/institutions/ZDIUM/inbox").allowed());
    }

    @Test
    @DisplayName("Schematy spoza http/https odrzucane (file://, gopher://)")
    void exoticSchemesRejected() {
        SsrfGuard guard = new SsrfGuard(true, false);
        assertFalse(guard.check("file:///etc/passwd").allowed());
        assertFalse(guard.check("gopher://127.0.0.1").allowed());
        assertFalse(guard.check("").allowed());
    }
}
