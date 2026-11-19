package pl.edu.pwr.io.community;

/**
 * Opcje głosu w konsultacji (WF-36).
 */
public enum VoteOption {
    /** „Możliwe do rozwiązania przez mieszkańców”. */
    POSSIBLE_BY_RESIDENTS,
    /** „Wymaga interwencji instytucji”. */
    NEEDS_INSTITUTION,
    /** „Brak zdania” – nie liczy się do kworum ani do poparcia (WF-37). */
    NO_OPINION
}
