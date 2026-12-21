package dev.hwc.cinematic;

import java.util.*;

/** Denominator is currently connected participants; repeated presses never add votes. */
public final class SkipVotes {
    private final Set<UUID> votes = new HashSet<>();
    public void clear() { votes.clear(); }
    public void vote(UUID player) { votes.add(player); }
    public void remove(UUID player) { votes.remove(player); }
    public int count(Set<UUID> online) { return (int) votes.stream().filter(online::contains).count(); }
    public int required(int players, int percentage) { return Math.max(1, (players * percentage + 99) / 100); }
    public boolean passed(Set<UUID> online, int percentage) { return count(online) >= required(online.size(), percentage); }
}
