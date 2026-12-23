package app.persistence;

import java.util.*;
import java.util.function.LongSupplier;

public final class LoginThrottle {
  public static final class LockedOutException extends RuntimeException {
    LockedOutException(long seconds) {
      super("Too many failed sign-in attempts. Try again in " + seconds + " seconds.");
    }
  }

  private static final class State {
    int failures;
    long lockedUntil;
  }

  private final Map<String, State> states = new HashMap<>();
  private final int maxFailures;
  private final long lockMillis;
  private final LongSupplier clock;

  public LoginThrottle() {
    this(5, 30_000, System::currentTimeMillis);
  }

  public LoginThrottle(int maxFailures, long lockMillis, LongSupplier clock) {
    this.maxFailures = maxFailures;
    this.lockMillis = lockMillis;
    this.clock = clock;
  }

  private static String key(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  public synchronized void check(String email) {
    State s = states.get(key(email));
    if (s == null || s.lockedUntil == 0) return;
    long now = clock.getAsLong();
    if (s.lockedUntil > now) throw new LockedOutException((s.lockedUntil - now + 999) / 1000);
    states.remove(key(email));
  }

  public synchronized void failure(String email) {
    if (states.size() > 1000) states.clear();
    State s = states.computeIfAbsent(key(email), k -> new State());
    if (++s.failures >= maxFailures) {
      s.lockedUntil = clock.getAsLong() + lockMillis;
      s.failures = 0;
    }
  }

  public synchronized void success(String email) {
    states.remove(key(email));
  }
}
