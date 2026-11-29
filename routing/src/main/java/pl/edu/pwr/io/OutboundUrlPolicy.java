package pl.edu.pwr.io;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class OutboundUrlPolicy {
    private final Set<String> allowedHosts;

    public OutboundUrlPolicy(@Value("${integration.allowed-hosts:}") String configuredHosts) {
        allowedHosts = Arrays.stream(configuredHosts.split(","))
                .map(String::trim)
                .filter(host -> !host.isEmpty())
                .map(host -> host.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public URI validate(String value) {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid integration URL", e);
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null
                || uri.getUserInfo() != null
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || !allowedHosts.contains(host.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Integration URL host or scheme is not allowed");
        }
        return uri;
    }
}
