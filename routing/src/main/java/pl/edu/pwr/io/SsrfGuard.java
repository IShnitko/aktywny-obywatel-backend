package pl.edu.pwr.io;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;

/**
 * Ścisła ochrona SSRF dla wywołań wychodzących (Faza 2): zanim klient HTTP
 * połączy się z apiUrl instytucji, DNS jest rezolwowany i KAŻDY adres wynikowy
 * sprawdzany przeciw listom zablokowanych:
 *  - loopback (127.0.0.0/8, ::1, 0.0.0.0),
 *  - link-local (169.254.0.0/16, fe80::/10) – w tym cloud-metadata 169.254.169.254,
 *  - RFC1918 (10/8, 172.16/12, 192.168/16) oraz ULA IPv6 (fc00::/7),
 *  - CGNAT 100.64.0.0/10 (metadata niektórych chmur / NAT64).
 *
 * Profil prod: https-only (HTTP odrzucone) i brak wyjątków dla adresów
 * prywatnych. Dev/demo dopuszcza prywatne adresy (symulator instytucji działa
 * na localhost) – przełącznik security.ssrf.allow-private-hosts.
 */
@Component
public class SsrfGuard {

    private final boolean allowPrivateHosts;
    private final boolean httpsOnly;

    public SsrfGuard(
            @Value("${security.ssrf.allow-private-hosts:true}") boolean allowPrivateHosts,
            @Value("${security.ssrf.https-only:false}") boolean httpsOnly) {
        this.allowPrivateHosts = allowPrivateHosts;
        this.httpsOnly = httpsOnly;
    }

    /** Wynik walidacji URL przed wywołaniem wychodzącym. */
    public record Verdict(boolean allowed, String reason) {}

    /**
     * Walidacja adresu instytucji przed żądaniem PUSH/PULL.
     * @throws SsrfBlockedException gdy adres jest zabroniony
     */
    public void validate(String url) {
        Verdict verdict = check(url);
        if (!verdict.allowed()) {
            throw new SsrfBlockedException(verdict.reason());
        }
    }

    public Verdict check(String url) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            return new Verdict(false, "Nieprawidłowy URL: " + e.getMessage());
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return new Verdict(false, "Dozwolone są wyłącznie URL http/https (otrzymano: " + scheme + ")");
        }
        if (httpsOnly && !scheme.equals("https")) {
            return new Verdict(false, "Profil prod wymaga HTTPS – HTTP odrzucone (Faza 2)");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return new Verdict(false, "URL bez hosta");
        }

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            return new Verdict(false, "Nie można rozwiązać hosta: " + host);
        }
        if (addresses.length == 0) {
            return new Verdict(false, "Host bez adresów: " + host);
        }
        for (InetAddress address : addresses) {
            if (isForbidden(address)) {
                return new Verdict(false,
                        "Adres instytucji wskazuje na host prywatny/loopback/metadata: " + address.getHostAddress());
            }
        }
        return new Verdict(true, null);
    }

    private boolean isForbidden(InetAddress address) {
        if (allowPrivateHosts) {
            // Dev/demo: symulator instytucji działa na localhost – blokujemy tylko
            // multicast i „any”, reszta (loopback/RFC1918) dozwolona świadomie.
            return address.isMulticastAddress() || address.isAnyLocalAddress();
        }
        return address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isLinkLocalAddress()      // 169.254/16 + fe80::/10 (cloud-metadata)
                || address.isSiteLocalAddress()      // RFC1918
                || address.isMulticastAddress()
                || isCgnat(address)
                || isUniqueLocalIpv6(address);
    }

    /** 100.64.0.0/10 – CGNAT/metadata niektórych platform chmurowych. */
    private static boolean isCgnat(InetAddress address) {
        byte[] b = address.getAddress();
        return b.length == 4 && b[0] == 100 && (b[1] & 0xC0) == 64;
    }

    /** fc00::/7 – Unique Local Address IPv6. */
    private static boolean isUniqueLocalIpv6(InetAddress address) {
        byte[] b = address.getAddress();
        return b.length == 16 && (b[0] & 0xFE) == 0xFC;
    }

    /** Wyjątek blokady SSRF – mapowany na błąd dostarczenia, nie na kanał awaryjny. */
    public static class SsrfBlockedException extends RuntimeException {
        public SsrfBlockedException(String message) {
            super(message);
        }
    }
}
