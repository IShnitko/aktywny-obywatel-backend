package pl.edu.pwr.io.observability;

import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Konwerter Logbacka „%maskedEx" (Faza 6): stos wyjątków (w tym komunikaty
 * exception, które często zawierają e-maile / klucze w treści błędu) maskowany
 * przez {@link PiiMasker}. Używany w layoutcie JSON profilu prod i we wzorcu dev.
 */
public class PiiMaskingThrowableConverter extends ThrowableProxyConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return PiiMasker.mask(super.convert(event));
    }
}
