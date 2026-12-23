package app;

import app.domain.*;
import app.persistence.*;
import app.service.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public final class LearningDatabaseTests {
  static int passed;

  static void check(boolean ok, String name) {
    if (!ok) throw new AssertionError(name);
    System.out.println("PASS: " + name);
    passed++;
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("conceptpath-learning"), path = dir.resolve("courses.db");
    var learning = new LearningService();
    String url = "jdbc:sqlite:" + path;
    try {
      try (var store = app.TestAccounts.open(path)) {
        var users = store.load();
        Student s = (Student) users.get(1);
        var c = s.getEnrolledCourses().get(0);
        var base = c.getQuizzes().get(0);
        s.submitQuiz(base, List.of(1, 0));
        for (int i = 0; i < 5; i++) s.submitQuiz(base, List.of(0, 1));
        s.submitQuiz(c.getQuizzes().get(2), List.of(1, 0, 0, 1, 0));
        var peer = (Student) users.get(2);
        var attempt = peer.submitQuiz(c.getQuizzes().get(2), List.of(1, 0, 2, 0, 0));
        check(attempt.accuracy() == .8, "4/5 scores 80%");
        store.save(users);
      }
      try (Connection db = DriverManager.getConnection(url);
          var st = db.createStatement()) {
        st.execute("DROP VIEW mastery_records");
        st.execute("PRAGMA user_version=2");
      }
      try (var store = app.TestAccounts.open(path)) {
        var users = store.load();
        Student s = (Student) users.get(1);
        Course course = s.getEnrolledCourses().get(0);
        var next = learning.recommend(s, course);
        check(
            next.title().equals("Encapsulation") && next.reason().contains("2/5"),
            "restore 2/5 explanation after v2 schema upgrade");
        try (Connection db = DriverManager.getConnection(url);
            var st = db.createStatement()) {
          check(
              Migrations.currentVersion(db) == Migrations.LATEST,
              "schema 2 upgrades to current version");
          try (var rows =
              st.executeQuery(
                  "SELECT * FROM mastery_records WHERE student_id=2 ORDER BY concept_id")) {
            int count = 0;
            var progress = learning.progress(s, course);
            while (rows.next()) {
              var r = progress.get(course.findConcept(rows.getLong("concept_id")));
              boolean matches =
                  rows.getInt("attempt_count") == r.attempts()
                      && rows.getInt("correct") == r.correct()
                      && rows.getInt("total") == r.total();
              matches &=
                  r.latest() == null
                      ? rows.getObject("mastery") == null && rows.getString("updated_at") == null
                      : r.mastery().orElseThrow() == rows.getDouble("mastery")
                          && r.latest().toString().equals(rows.getString("updated_at"));
              if (!matches) throw new AssertionError("SQL mismatch " + r);
              count++;
            }
            check(
                count == 6 && progress.get(course.findConcept(1)).correct() == 10,
                "view matches Java on unknown, 2/5 and six-attempt history");
          }
          try (var rows =
              st.executeQuery(
                  "SELECT mastery FROM mastery_records WHERE student_id=3 AND concept_id=3")) {
            check(rows.next() && rows.getDouble(1) == .8, "4/5 saved for the correct learner");
          }
          st.execute(
              "CREATE TRIGGER fail_attempt BEFORE INSERT ON attempts BEGIN SELECT RAISE(ABORT,'test"
                  + " failure'); END");
          s.submitQuiz(course.getQuizzes().get(2), List.of(1, 0, 2, 0, 1));
          try {
            store.save(users);
            throw new AssertionError("save should fail");
          } catch (SQLException expected) {
          }
          try (var rows =
              st.executeQuery(
                  "SELECT mastery FROM mastery_records WHERE student_id=2 AND concept_id=3")) {
            check(rows.next() && rows.getDouble(1) == .4, "failed save preserves earlier mastery");
          }
        }
      }
    } finally {
      try (var files = Files.walk(dir)) {
        for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
      }
    }
    System.out.println(passed + " mastery database checks passed.");
  }
}
