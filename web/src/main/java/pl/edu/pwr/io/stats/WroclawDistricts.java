package pl.edu.pwr.io.stats;

/**
 * Przybliżony podział Wrocławia na 5 dzielnic administracyjnych na podstawie
 * współrzędnych zgłoszenia (szerokość/długość geograficzna). Prostokąty
 * odzwierciedlają główne granice dzielnic; dla punktów poza prostokątami
 * wybierana jest najbliższa dzielnica (centroid). To przybliżenie demo —
 * dokładne granice wymagałyby pełnych poligonów OSM.
 */
public final class WroclawDistricts {

    public static final String STARE_MIASTO = "Stare Miasto";
    public static final String SRODMIESCIE = "Śródmieście";
    public static final String KRZYKI = "Krzyki";
    public static final String FABRYCZNA = "Fabryczna";
    public static final String PSIE_POLE = "Psie Pole";
    public static final String POZA_WROCLAWIEM = "Poza Wrocławiem";

    private record District(String name, double minLng, double maxLng, double minLat, double maxLat,
                            double centroidLng, double centroidLat) {
        boolean contains(double lng, double lat) {
            return lng >= minLng && lng < maxLng && lat >= minLat && lat < maxLat;
        }

        double distance(double lng, double lat) {
            double dLng = lng - centroidLng;
            double dLat = lat - centroidLat;
            return dLng * dLng + dLat * dLat;
        }
    }

    private static final District[] DISTRICTS = {
            new District(PSIE_POLE, 17.07, 17.25, 51.125, 51.20, 17.15, 51.15),
            new District(SRODMIESCIE, 17.05, 17.11, 51.095, 51.125, 17.08, 51.11),
            new District(STARE_MIASTO, 16.995, 17.05, 51.095, 51.15, 17.02, 51.115),
            new District(KRZYKI, 16.96, 17.11, 51.04, 51.095, 17.04, 51.07),
            new District(FABRYCZNA, 16.88, 16.995, 51.095, 51.15, 16.96, 51.115),
    };

    private WroclawDistricts() {
    }

    /** Dzielnica dla współrzędnych; punkty daleko od miasta → {@link #POZA_WROCLAWIEM}. */
    public static String resolve(double lng, double lat) {
        for (District d : DISTRICTS) {
            if (d.contains(lng, lat)) {
                return d.name;
            }
        }
        District nearest = null;
        double best = Double.MAX_VALUE;
        for (District d : DISTRICTS) {
            double dist = d.distance(lng, lat);
            if (dist < best) {
                best = dist;
                nearest = d;
            }
        }
        // Granica rozsądku: ~0.05° od centroidu dzielnicy to nadal miasto (demo)
        return best < 0.005 ? nearest.name : POZA_WROCLAWIEM;
    }

    public static boolean isKnownDistrict(String name) {
        return !POZA_WROCLAWIEM.equals(name) && name != null;
    }
}
