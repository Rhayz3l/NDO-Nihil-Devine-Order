package dev.nihil.divineorder.platform;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-thread only. Limits view refreshes and repeated affiliation requests per connection. */
public final class RequestGate {
    private static final long INTERVAL = 5;
    private final Map<UUID, Long> last = new HashMap<>();
    public boolean allow(UUID player, long tick) {
        if (tick < 0) return false;
        Long previous = last.get(player);
        if (previous != null && tick >= previous && tick - previous < INTERVAL) return false;
        last.put(player, tick);
        return true;
    }
    public void remove(UUID player) { last.remove(player); }
    public void clear() { last.clear(); }
}
