package app;

import app.domain.*;
import app.persistence.*;
import java.io.IOException;
import java.nio.file.*;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class DatabaseHardeningTests {
  private static int passed;

  private static void check(boolean condition, String name) {
    if (!condition) throw new AssertionError(name);
    passed++;
    System.out.println("PASS: " + name);
  }

  private static <T extends Throwable> void expect(
      Class<T> type, String name, ThrowingRunnable action) {
    try {
      action.run();
    } catch (Throwable t) {
      if (type.isInstance(t)) {
        check(true, name);
        return;
      }
      throw new AssertionError(name + " threw " + t, t);
    }
    throw new AssertionError(name + " did not throw");
  }

  @FunctionalInterface
  private interface ThrowingRunnable {
    void run() throws Exception;
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("conceptpath-hardening");
    try {
      freshDatabaseIsMigrated(dir.resolve("fresh.db"));
      legacyDatabaseIsUpgraded(dir.resolve("legacy.db"));
      secondInstanceIsRefused(dir.resolve("lock.db"));
      accountsAndPasswords(dir.resolve("accounts.db"));
      throttleLocksAfterRepeatedFailures(dir.resolve("throttle.db"));
      databaseEnforcesRelationshipRules(dir.resolve("rules.db"));
      corruptFileIsRejectedAndLockReleased(dir.resolve("corrupt.db"));
      migrationFailureRollsBack(dir.resolve("rollback.db"));
      backupsAreRolling(dir.resolve("rolling.db"));
      System.out.println(passed + " database hardening checks passed.");
    } finally {
      try (var tree = Files.walk(dir)) {
        for (Path p : tree.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
      }
    }
  }

  private static int count(Connection c, String sql) throws SQLException {
    try (Statement s = c.createStatement();
        ResultSet r = s.executeQuery(sql)) {
      r.next();
      return r.getInt(1);
    }
  }

  private static String scalar(Connection c, String sql) throws SQLException {
    try (Statement s = c.createStatement();
        ResultSet r = s.executeQuery(sql)) {
      return r.next() ? r.getString(1) : null;
    }
  }

  private static void freshDatabaseIsMigrated(Path path) throws Exception {
    try (SqliteStore db = app.TestAccounts.open(path)) {
      db.load();
    }
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + path)) {
      check(
          Migrations.currentVersion(c) == Migrations.LATEST,
          "fresh database is stamped with the latest schema version");
      check(
          count(
                  c,
                  "SELECT count(*) FROM sqlite_master WHERE type='index' AND name IN"
                      + " ('idx_quizzes_course','idx_concept_links_course','idx_map_links_map','idx_attempts_student','idx_attempts_quiz','ux_concept_links_prereq')")
              == 6,
          "migration created indexes");
      check(
          scalar(c, "SELECT password_hash FROM users WHERE id=1")
              .startsWith("pbkdf2-sha256$600000$"),
          "seeded passwords use the self-describing hash format");
    }
  }

  private static void legacyDatabaseIsUpgraded(Path path) throws Exception {
    byte[] salt = new byte[16];
    new SecureRandom().nextBytes(salt);
    PBEKeySpec spec = new PBEKeySpec("OldPassword1!".toCharArray(), salt, 600_000, 256);
    String legacy =
        Base64.getEncoder().encodeToString(salt)
            + ":"
            + Base64.getEncoder()
                .encodeToString(
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec)
                        .getEncoded());
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + path);
        Statement s = c.createStatement()) {
      for (String sql :
          new String(SqliteStore.class.getResourceAsStream("/schema.sql").readAllBytes())
              .split(";")) if (!sql.isBlank()) s.execute(sql);
      s.execute(
          "INSERT INTO users VALUES(1,'Old Student','old@example.test','STUDENT','"
              + legacy
              + "')");
      check(Migrations.currentVersion(c) == 0, "pre-migration database has version 0");
    }
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      check(
          db.authenticate(users, "OLD@example.test", "wrong".toCharArray()) == null,
          "legacy hash rejects a wrong password");
      check(
          db.authenticate(users, "OLD@example.test", "OldPassword1!".toCharArray()) == users.get(0),
          "legacy hash still signs in (email is case-insensitive)");
    }
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + path)) {
      check(
          Migrations.currentVersion(c) == Migrations.LATEST,
          "existing database is migrated in place");
      check(
          scalar(c, "SELECT password_hash FROM users WHERE id=1").startsWith("pbkdf2-sha256$"),
          "legacy hash was rewritten to the new format after sign-in");
    }
    try (var backups = Files.list(path.resolveSibling("backups"))) {
      check(
          backups.anyMatch(p -> p.getFileName().toString().contains("pre-migration-v0")),
          "a pre-migration backup was taken");
    }
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      check(
          db.authenticate(users, "old@example.test", "OldPassword1!".toCharArray()) != null,
          "upgraded hash verifies");
    }
  }

  private static void secondInstanceIsRefused(Path path) throws Exception {
    try (SqliteStore first = app.TestAccounts.open(path)) {
      expect(
          IOException.class,
          "second instance on the same file is refused",
          () -> app.TestAccounts.open(path).close());
      check(first.load().size() == 3, "first instance keeps working");
    }
    try (SqliteStore again = app.TestAccounts.open(path)) {
      check(again.load().size() == 3, "lock is released on close");
    }
  }

  private static void accountsAndPasswords(Path path) throws Exception {
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      Student s =
          (Student)
              db.register(
                  users,
                  "New Learner",
                  "learner@example.test",
                  Role.STUDENT,
                  "a-long-password".toCharArray());
      check(users.contains(s) && s.getId() == 4, "register creates and returns the account");
      expect(
          IllegalArgumentException.class,
          "duplicate email (any case) rejected",
          () ->
              db.register(
                  users,
                  "X",
                  "LEARNER@example.test",
                  Role.STUDENT,
                  "another-long-pass".toCharArray()));
      expect(
          IllegalArgumentException.class,
          "short password rejected",
          () -> db.register(users, "X", "x@example.test", Role.STUDENT, "short".toCharArray()));
      expect(
          IllegalArgumentException.class,
          "malformed email rejected",
          () ->
              db.register(
                  users, "X", "not-an-email", Role.STUDENT, "a-long-password".toCharArray()));
      check(users.size() == 4, "rejected registrations leave no trace");
      s.enroll(
          users.stream()
              .filter(u -> u instanceof Instructor)
              .map(u -> (Instructor) u)
              .findFirst()
              .get()
              .getAuthoredCourses()
              .get(0));
      db.save(users);
    }
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      User learner =
          db.authenticate(users, "learner@example.test", "a-long-password".toCharArray());
      check(
          learner != null && learner.getName().equals("New Learner"),
          "new account survives restart and signs in");
      check(
          !db.changePassword(
              learner, "wrong-current".toCharArray(), "brand-new-password".toCharArray()),
          "change password needs the current password");
      expect(
          IllegalArgumentException.class,
          "weak replacement rejected",
          () -> db.changePassword(learner, "a-long-password".toCharArray(), "short".toCharArray()));
      check(
          db.changePassword(
              learner, "a-long-password".toCharArray(), "brand-new-password".toCharArray()),
          "password changed");
      check(
          db.authenticate(users, "learner@example.test", "a-long-password".toCharArray()) == null
              && db.authenticate(users, "learner@example.test", "brand-new-password".toCharArray())
                  != null,
          "old password stops working, new one works");
    }
  }

  private static void throttleLocksAfterRepeatedFailures(Path path) throws Exception {
    long[] now = {1_000};
    LoginThrottle t = new LoginThrottle(3, 10_000, () -> now[0]);
    for (int i = 0; i < 3; i++) t.failure("A@x.test");
    expect(
        LoginThrottle.LockedOutException.class,
        "throttle locks after N failures (case-insensitive key)",
        () -> t.check("a@x.test"));
    now[0] += 10_001;
    t.check("a@x.test");
    check(true, "lock expires");
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      for (int i = 0; i < 5; i++)
        check(
            db.authenticate(users, "student@example.test", "bad".toCharArray()) == null,
            "wrong password #" + (i + 1) + " returns null");
      expect(
          LoginThrottle.LockedOutException.class,
          "store refuses even the correct password while locked",
          () ->
              db.authenticate(
                  users, "student@example.test", TestAccounts.STUDENT_PASSWORD.toCharArray()));
      check(
          db.authenticate(
                  users, "teacher@example.test", TestAccounts.TEACHER_PASSWORD.toCharArray())
              != null,
          "other accounts are unaffected");
    }
  }

  private static void databaseEnforcesRelationshipRules(Path path) throws Exception {
    try (SqliteStore db = app.TestAccounts.open(path)) {
      List<User> users = db.load();
      Instructor t = (Instructor) users.get(0);
      Course c = t.getAuthoredCourses().get(0);
      db.save(users);
      try (Connection raw = DriverManager.getConnection("jdbc:sqlite:" + path);
          Statement s = raw.createStatement()) {
        s.execute("PRAGMA foreign_keys=ON");
        try {
          s.execute(
              "INSERT INTO concept_links(course_id,source_id,target_id,phrase,prerequisite)"
                  + " VALUES(1,1,2,'another phrase',1)");
          check(false, "duplicate prerequisite is rejected by the database");
        } catch (SQLException expected) {
          check(true, "duplicate prerequisite is rejected by the database");
        }
        try {
          s.execute(
              "INSERT INTO concept_links(course_id,source_id,target_id,phrase,prerequisite)"
                  + " VALUES(1,6,5,'SUPPORTS',0)");
          check(false, "duplicate descriptive link is rejected (case-insensitive)");
        } catch (SQLException expected) {
          check(true, "duplicate descriptive link is rejected (case-insensitive)");
        }
        s.execute(
            "INSERT INTO concept_links(course_id,source_id,target_id,phrase,prerequisite)"
                + " VALUES(1,6,5,'illustrates',0)");
        check(true, "a differently-worded descriptive link is allowed");
      }
      check(c.getLinks().size() == 5, "domain state unchanged by raw experiments");
    }
  }

  private static void corruptFileIsRejectedAndLockReleased(Path path) throws Exception {
    try (SqliteStore db = app.TestAccounts.open(path)) {
      db.load();
    }
    byte[] garbage = new byte[4096];
    new Random(7).nextBytes(garbage);
    Files.write(path, garbage);
    expect(
        SQLException.class,
        "corrupt database file is reported",
        () -> app.TestAccounts.open(path).close());
    Files.delete(path);
    try (SqliteStore db = app.TestAccounts.open(path)) {
      check(db.load().size() == 3, "failed open released the lock; fresh database can be created");
    }
  }

  private static void migrationFailureRollsBack(Path path) throws Exception {
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + path)) {
      expect(
          SQLException.class,
          "a failing migration statement raises",
          () -> Migrations.apply(c, List.of("CREATE TABLE t(a)", "THIS IS NOT SQL")));
      check(
          Migrations.currentVersion(c) == 0
              && count(c, "SELECT count(*) FROM sqlite_master WHERE name='t'") == 0,
          "failed migration leaves version and schema untouched");
    }
  }

  private static void backupsAreRolling(Path path) throws Exception {
    for (int i = 0; i < 10; i++)
      try (SqliteStore db = app.TestAccounts.open(path)) {
        db.load();
        Thread.sleep(5);
      }
    try (var files = Files.list(path.resolveSibling("backups"))) {
      long n = files.filter(f -> f.getFileName().toString().startsWith("rolling-")).count();
      check(n == 7, "only the newest 7 backups are kept (found " + n + ")");
    }
    try (var files = Files.list(path.resolveSibling("backups"))) {
      Path any =
          files.filter(f -> f.getFileName().toString().startsWith("rolling-")).findFirst().get();
      try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + any)) {
        check(
            count(c, "SELECT count(*) FROM users") == 3,
            "a backup is a complete, openable database");
      }
    }
  }
}
