package dev.hwc;

import dev.hwc.cinematic.SkipVotes;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SkipVotesTest {
    @Test void sixtyPercentOfFourRequiresThreeDistinctConnectedPlayers() {
        var votes = new SkipVotes();
        var people = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var online = new HashSet<>(people);
        votes.vote(people.get(0)); votes.vote(people.get(0));
        assertEquals(1, votes.count(online)); assertFalse(votes.passed(online, 60));
        votes.vote(people.get(1)); assertFalse(votes.passed(online, 60));
        votes.vote(people.get(2)); assertTrue(votes.passed(online, 60));
        votes.remove(people.get(2)); assertFalse(votes.passed(online, 60)); votes.vote(people.get(2));
        online.remove(people.get(0)); online.remove(people.get(1));
        assertFalse(votes.passed(online, 60));
        votes.clear(); assertEquals(0, votes.count(online));
    }
    @Test void emptyServerNeverAutoVotes() { assertFalse(new SkipVotes().passed(Set.of(), 60)); }
}
