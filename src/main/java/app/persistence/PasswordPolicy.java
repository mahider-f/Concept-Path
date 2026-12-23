package app.persistence;

public final class PasswordPolicy {
  private PasswordPolicy() {}

  public static final int MIN_LENGTH = 10, MAX_LENGTH = 128;

  public static void check(char[] password, String email) {
    if (password == null || password.length < MIN_LENGTH)
      throw new IllegalArgumentException("Password must be at least " + MIN_LENGTH + " characters");
    if (password.length > MAX_LENGTH)
      throw new IllegalArgumentException("Password must be at most " + MAX_LENGTH + " characters");
    boolean allSame = true;
    for (char c : password)
      if (c != password[0]) {
        allSame = false;
        break;
      }
    if (allSame) throw new IllegalArgumentException("Password is too simple");
    if (email != null && sameIgnoringCase(password, email.trim()))
      throw new IllegalArgumentException("Password must not be your email address");
  }

  private static boolean sameIgnoringCase(char[] a, String b) {
    if (a.length != b.length()) return false;
    for (int i = 0; i < a.length; i++)
      if (Character.toLowerCase(a[i]) != Character.toLowerCase(b.charAt(i))) return false;
    return true;
  }
}
