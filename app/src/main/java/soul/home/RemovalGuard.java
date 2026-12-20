package soul.home;

import java.util.HashSet;
import java.util.Set;

/** Newer scans supersede older ones. Failures and locks break the confirmation chain. */
final class RemovalGuard {
    private final Set<String> suspects = new HashSet<>();

    Set<String> confirm(Set<String> missing) {
        Set<String> confirmed = new HashSet<>(missing);
        confirmed.retainAll(suspects);
        suspects.clear();
        suspects.addAll(missing);
        suspects.removeAll(confirmed);
        return confirmed;
    }
    boolean needsRetry() { return !suspects.isEmpty(); }
    void reset() { suspects.clear(); }
}
