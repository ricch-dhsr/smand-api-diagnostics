package main.java.net.osmand.osmandapidemo;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Recovery policy for the native production editor's own recorded AIDL layers.
 * It does not enumerate or remove arbitrary OsmAnd layers. A false remove can
 * mean absent OR failure. Re-add an empty layer with that exact registered ID,
 * then require removal acknowledgment. Never forget on uncertain failure. */
final class KnownGoodLayerCleanup {
    private static final Pattern OWNED = Pattern.compile(
        "production_known_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}_[0-9]+_[0-9]+");
    static final int MAX_ATTEMPTS = 64;

    interface Operations {
        boolean connected();
        boolean remove(String id);
        boolean addEmpty(String id);
        boolean forget(String id);
    }

    static final class Result {
        final Set<String> pending;
        final int attempted;
        final int acknowledged;
        Result(Set<String> pending, int attempted, int acknowledged) {
            this.pending = pending;
            this.attempted = attempted;
            this.acknowledged = acknowledged;
        }
    }

    static Set<String> targets(Collection<String> local, Collection<String> recorded, boolean sweep) {
        Set<String> out = new LinkedHashSet<>();
        for (String id : local) if (owned(id)) out.add(id);
        if (sweep) for (String id : recorded) if (owned(id)) out.add(id);
        return out;
    }

    private static boolean owned(String id) {
        return id != null && OWNED.matcher(id).matches();
    }

    static Result clear(Collection<String> ids, Operations ops) {
        Set<String> pending = new LinkedHashSet<>();
        for (String id : ids) if (owned(id)) pending.add(id);
        int attempted = 0, acknowledged = 0;
        for (String id : new LinkedHashSet<>(pending)) {
            if (attempted >= MAX_ATTEMPTS) break;
            try {
                if (!ops.connected()) break;
                ++attempted;
                boolean removed = ops.remove(id);
                if (!removed && ops.connected() && ops.addEmpty(id) && ops.connected()) {
                    removed = ops.remove(id);
                }
                if (removed) {
                    ++acknowledged;
                    if (ops.forget(id)) pending.remove(id);
                }
            } catch (RuntimeException failure) {
                // Keep recorded ID for later retry. Do not infer absence.
            }
        }
        return new Result(pending, attempted, acknowledged);
    }
}
