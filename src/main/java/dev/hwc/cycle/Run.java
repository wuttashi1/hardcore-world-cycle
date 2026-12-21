package dev.hwc.cycle;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public record Run(UUID id, long number, long seed, long startedAt) {
    public Run {
        if (id == null || number < 1) throw new IllegalArgumentException("Invalid run identity");
    }
    public static Run fresh(long number) {
        return new Run(UUID.randomUUID(), number, ThreadLocalRandom.current().nextLong(), System.currentTimeMillis());
    }
    public Run restoredCopy() { return new Run(UUID.randomUUID(), number, seed, startedAt); }
    public String path() { return "run_" + id.toString().replace("-", ""); }
}
