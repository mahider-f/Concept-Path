package app.persistence;

import java.security.*;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class PasswordHash {
  private PasswordHash() {}

  public static final int ITERATIONS = 600_000;
  private static final String PREFIX = "pbkdf2-sha256";
  private static final int MIN_ACCEPTED = 100_000, MAX_ACCEPTED = 10_000_000;
  private static final byte[] DUMMY_SALT = new byte[16];

  private record Parsed(byte[] salt, byte[] hash, int iterations, boolean legacy) {}

  public static String create(char[] password) {
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    byte[] hash = derive(password, salt, ITERATIONS);
    try {
      return PREFIX + "$" + ITERATIONS + "$" + b64(salt) + "$" + b64(hash);
    } finally {
      Arrays.fill(hash, (byte) 0);
    }
  }

  public static boolean verify(char[] password, String stored) {
    Parsed p = parse(stored);
    if (p == null) {
      burn(password);
      return false;
    }
    byte[] actual = derive(password, p.salt(), p.iterations());
    try {
      return MessageDigest.isEqual(p.hash(), actual);
    } finally {
      Arrays.fill(actual, (byte) 0);
    }
  }

  public static boolean needsRehash(String stored) {
    Parsed p = parse(stored);
    return p == null || p.legacy() || p.iterations() < ITERATIONS;
  }

  public static void burn(char[] password) {
    Arrays.fill(derive(password, DUMMY_SALT, ITERATIONS), (byte) 0);
  }

  private static Parsed parse(String stored) {
    if (stored == null) return null;
    try {
      if (stored.startsWith(PREFIX + "$")) {
        String[] parts = stored.split("\\$", -1);
        if (parts.length != 4) return null;
        int iterations = Integer.parseInt(parts[1]);
        if (iterations < MIN_ACCEPTED || iterations > MAX_ACCEPTED) return null;
        return new Parsed(
            Base64.getDecoder().decode(parts[2]),
            Base64.getDecoder().decode(parts[3]),
            iterations,
            false);
      }
      String[] parts = stored.split(":", -1);
      if (parts.length != 2) return null;
      return new Parsed(
          Base64.getDecoder().decode(parts[0]),
          Base64.getDecoder().decode(parts[1]),
          ITERATIONS,
          true);
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }

  private static String b64(byte[] bytes) {
    return Base64.getEncoder().encodeToString(bytes);
  }

  private static byte[] derive(char[] password, byte[] salt, int iterations) {
    PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    } finally {
      spec.clearPassword();
    }
  }
}
