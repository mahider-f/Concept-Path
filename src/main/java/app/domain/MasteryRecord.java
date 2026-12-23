package app.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.OptionalDouble;

public record MasteryRecord(
    Concept concept, long correct, long total, int attempts, Instant latest) {
  public static final double THRESHOLD = 0.70;

  public MasteryRecord {
    if (concept == null
        || attempts < 0
        || attempts > 5
        || correct < 0
        || total < correct
        || total < attempts
        || (attempts == 0) != (total == 0)
        || (attempts == 0) != (latest == null)) {
      throw new IllegalArgumentException("Invalid mastery evidence");
    }
  }

  public OptionalDouble mastery() {
    return total == 0 ? OptionalDouble.empty() : OptionalDouble.of((double) correct / total);
  }

  public boolean mastered() {
    return mastery().orElse(-1) >= THRESHOLD;
  }

  public String status() {
    if (attempts == 0) return "Not assessed";
    return mastered() ? "Mastered" : "Needs practice";
  }

  public String evidence() {
    if (attempts == 0) return "Not assessed";
    return String.format(
        Locale.ROOT,
        "%d/%d correct (%.1f%%) across %d recent %s",
        correct,
        total,
        100 * mastery().getAsDouble(),
        attempts,
        attempts == 1 ? "attempt" : "attempts");
  }
}
