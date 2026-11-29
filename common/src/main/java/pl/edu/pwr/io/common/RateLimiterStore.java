package pl.edu.pwr.io.common;

import java.time.Duration;

/**
 * Port magazynu rate-limitera (Faza 2): abstrakcja nad licznikami/token-bucket,
 * by móc skalować horyzontalnie bez zmian w logice aplikacji.
 *
 * Implementacje:
 *  - {@link InMemoryRateLimiterStore} – domyślna, jedna instancja aplikacji;
 *  - RedisRateLimiterStore (moduł web) – aktywowany właściwością
 *    security.rate-limit.store=redis (adapters dla wielu instancji).
 */
public interface RateLimiterStore {

    /**
     * Próba pobrania jednego tokena z kubełka klucza (token bucket / okno).
     *
     * @param key                  unikalny klucz kubełka (np. „auth:1.2.3.4”)
     * @param capacity             pojemność kubełka
     * @param refillTokens         ile tokenów uzupełnia się w okresie
     * @param refillPeriod         okres uzupełniania
     * @return true – żądanie dozwolone (token pobrany); false – limit wyczerpany
     */
    boolean tryConsume(String key, long capacity, long refillTokens, Duration refillPeriod);
}
