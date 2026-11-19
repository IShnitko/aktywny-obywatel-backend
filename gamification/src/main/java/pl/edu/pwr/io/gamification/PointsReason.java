package pl.edu.pwr.io.gamification;

import java.util.Arrays;
import java.util.Optional;

/**
 * Kody powodów przyznawania punktów wraz z wartościami (regulamin gamifikacji):
 * utworzenie zgłoszenia +20, oddany głos +5, potwierdzony udział w akcji +150,
 * zorganizowanie udanej inicjatywy z raportem +300. REDEEM służy wyłącznie
 * do księgowania wydatków w sklepie nagród (kwota ujemna).
 */
public enum PointsReason {

    CREATE_REPORT(20),
    VOTE(5),
    JOIN_INITIATIVE(150),
    ORGANIZE_SUCCESS(300),
    REDEEM(0);

    private final int defaultAmount;

    PointsReason(int defaultAmount) {
        this.defaultAmount = defaultAmount;
    }

    public int defaultAmount() {
        return defaultAmount;
    }

    public static Optional<PointsReason> parse(String code) {
        return Arrays.stream(values())
                .filter(r -> r.name().equalsIgnoreCase(code))
                .findFirst();
    }
}
