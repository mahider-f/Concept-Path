package app;

import app.domain.*;
import app.persistence.SqliteStore;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public final class SqliteIntegrationTests {
  private static void check(boolean condition, String name) {
    if (!condition) throw new AssertionError(name);
    System.out.println("PASS: " + name);
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("conceptpath-test");
    Path path = dir.resolve("test.db");
    try {
      try (SqliteStore db = app.TestAccounts.open(path)) {
        List<User> users = db.load();
        Instructor t = (Instructor) users.get(0);
        Student s = (Student) users.get(1);
        check(
            db.authenticate(users, t.getEmail(), TestAccounts.TEACHER_PASSWORD.toCharArray()) == t
                && db.authenticate(users, t.getEmail(), "wrong".toCharArray()) == null,
            "seeded accounts and password checks");
        Course c = t.createCourse("Integration course");
        Concept a = new Concept(1, "A"), b = new Concept(2, "B");
        t.addConcept(c, a);
        t.addConcept(c, b);
        t.addLink(c, new ConceptLink(a, b, "requires", true));
        t.setConceptPosition(c, a, 100, 120);
        s.enroll(c);
        ConceptMap map = s.getPersonalMap(c);
        map.removeLink(map.getLinks().get(0));
        map.setPosition(a, 200, 220);
        Quiz q =
            t.createQuiz(
                c, a, "A quiz", List.of(new Question("Original", new String[] {"Yes", "No"}, 0)));
        s.submitQuiz(q, List.of(0));
        t.replaceQuestion(c, q, 0, new Question("Edited", new String[] {"Yes", "No"}, 1));
        t.archiveQuiz(c, q);
        db.save(users);
      }
      try (SqliteStore db = app.TestAccounts.open(path)) {
        List<User> users = db.load();
        Instructor t = (Instructor) users.get(0);
        Student s = (Student) users.get(1);
        Course c = t.getAuthoredCourses().get(1);
        check(
            c.getTitle().equals("Integration course")
                && c.getConcepts().size() == 2
                && c.getLinks().size() == 1,
            "curriculum restored after restart");
        check(
            s.getEnrolledCourses().contains(c) && s.getPersonalMap(c).getLinks().isEmpty(),
            "enrollment and personal map restored separately");
        check(
            c.getPosition(c.findConcept(1))[0] == 100
                && s.getPersonalMap(c).getPosition(c.findConcept(1))[0] == 200,
            "authored and personal layout restored");
        check(
            c.getQuizzes().isEmpty()
                && c.getArchivedQuizzes().size() == 1
                && s.getAttempts().get(0).getFeedback().get(0).getPrompt().equals("Original")
                && s.getAttempts().get(0).accuracy() == 1,
            "archived quiz and original score restored");

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + path);
            Statement st = conn.createStatement()) {
          st.execute(
              "CREATE TRIGGER fail_write BEFORE INSERT ON concepts BEGIN SELECT RAISE(ABORT,'forced"
                  + " failure'); END");
        }
        t.addConcept(c, new Concept(3, "Unsaved"));
        boolean failed = false;
        try {
          db.save(users);
        } catch (SQLException expected) {
          failed = true;
        }
        check(failed, "injected failure detected");
        check(
            ((Instructor) db.load().get(0)).getAuthoredCourses().get(1).getConcepts().size() == 2,
            "failed save rolls back complete snapshot");
      }
      System.out.println("7 SQLite integration tests passed.");
    } finally {
      try (var tree = Files.walk(dir)) {
        for (Path file : tree.sorted(Comparator.reverseOrder()).toList())
          Files.deleteIfExists(file);
      }
    }
  }
}
