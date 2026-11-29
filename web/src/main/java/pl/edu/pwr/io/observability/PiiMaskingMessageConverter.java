package pl.edu.pwr.io.observability;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Konwerter Logbacka „%maskedMsg" (Faza 6): komunikat zdarzenia logowania
 * przepuszczany przez {@link PiiMasker} przed zapisem. Rejestrowany w
 * logback-spring.xml regułą:
 * {@code <conversionRule conversionWord="maskedMsg"
 *         converterClass="pl.edu.pwr.io.observability.PiiMaskingMessageConverter"/>}
 */
public class PiiMaskingMessageConverter extends MessageConverter {

    @Override
    public String convert(ILoggingEvent event) {
        return PiiMasker.mask(event.getFormattedMessage());
    }
}
