package app;

import app.domain.*;
import app.persistence.*;
import app.service.MaterialReader;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;

public final class MaterialTests {
  private static int passed;

  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
    System.out.println("PASS: " + what);
    passed++;
  }

  private interface Action {
    void run() throws Exception;
  }

  private static void rejects(Class<? extends Exception> type, String what, Action action)
      throws Exception {
    try {
      action.run();
    } catch (Exception e) {
      if (!type.isInstance(e)) throw e;
      check(true, what);
      return;
    }
    throw new AssertionError(what);
  }

  private static void pdf(Path file) throws Exception {
    try (var doc = new PDDocument()) {
      doc.addPage(new PDPage());
      var page = new PDPage();
      doc.addPage(page);
      try (var stream = new PDPageContentStream(doc, page)) {
        stream.beginText();
        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        stream.newLineAtOffset(40, 700);
        stream.showText("Polymorphism allows dynamic dispatch.");
        stream.endText();
      }
      doc.save(file.toFile());
    }
  }

  public static void main(String[] args) throws Exception {
    var dir = Files.createTempDirectory("material-test");
    try {
      Path file = dir.resolve("Week 3.pdf");
      pdf(file);
      var pdf = MaterialReader.read(file);
      check(
          pdf.size() == 1
              && pdf.get(0).page() == 2
              && pdf.get(0).text().contains("dynamic dispatch"),
          "PDF preserves actual page number across blank pages");
      var md =
          MaterialReader.read(
              Files.writeString(
                  dir.resolve("lesson.md"),
                  "Class declarations use the class keyword. The new operator creates an object.\n"
                      + "An example. ".repeat(90)));
      check(md.size() > 1 && md.get(1).part() == 2, "Markdown split into readable sections");
      var txt =
          MaterialReader.read(
              Files.writeString(
                  dir.resolve("week.txt"), "Private fields protect account balances. ሰላም"));
      check(txt.get(0).text().endsWith("ሰላም"), "UTF-8 text");
      rejects(
          MaterialReader.InvalidDocument.class,
          "Blank document rejected",
          () -> MaterialReader.read(Files.writeString(dir.resolve("empty.txt"), "  ")));
      rejects(
          MaterialReader.InvalidDocument.class,
          "Unsupported file rejected",
          () -> MaterialReader.read(Files.writeString(dir.resolve("sample.exe"), "abc")));
      rejects(
          MaterialReader.InvalidDocument.class,
          "Oversize text rejected",
          () ->
              MaterialReader.read(Files.writeString(dir.resolve("large.txt"), "z".repeat(600001))));
      var path = dir.resolve("course.db");
      try (var db = new SqliteStore(path)) {
        var users = db.load();
        check(users.isEmpty(), "No preconfigured user accounts");
        var owner =
            (Instructor)
                db.initialize(
                    users,
                    "Instructor",
                    "first@example.org",
                    "A-new-secret-01".toCharArray(),
                    true);
        check(
            owner.getAuthoredCourses().size() == 1 && db.load().size() == 1,
            "First account owns starter course");
        rejects(
            IllegalArgumentException.class,
            "Setup cannot be repeated with a stale list",
            () ->
                db.initialize(
                    new ArrayList<>(),
                    "Other",
                    "other@example.org",
                    "secret-pass-00".toCharArray(),
                    true));
        var learner =
            (Student)
                db.register(
                    users,
                    "Learner",
                    "enrolled@example.org",
                    Role.STUDENT,
                    "student-pass-01".toCharArray());
        var other =
            (Instructor)
                db.register(
                    users,
                    "Another",
                    "second@example.org",
                    Role.INSTRUCTOR,
                    "second-pass-01".toCharArray());
        var course = owner.getAuthoredCourses().get(0);
        var same = other.createCourse(course.getTitle());
        var second = owner.createCourse("Networks");
        var store = db.materials();
        db.save(users);
        store.add(owner, course, md);
        store.add(owner, course, pdf);
        store.add(owner, course, txt);
        rejects(
            IllegalArgumentException.class,
            "Duplicate file protected",
            () -> store.add(owner, course, md));
        rejects(
            SecurityException.class,
            "Other instructor cannot edit",
            () -> store.remove(other, course, "lesson.md"));
        rejects(
            SecurityException.class,
            "Enrollment required for search",
            () -> store.find(learner, course, "Class", ""));
        check(
            store.names(other, same).isEmpty() && store.names(owner, second).isEmpty(),
            "Course and instructor isolation");
        learner.enroll(course);
        rejects(
            SecurityException.class,
            "Learners cannot upload",
            () -> store.add(learner, course, md));
        rejects(
            SecurityException.class,
            "Learners cannot remove",
            () -> store.remove(learner, course, "lesson.md"));
        check(
            store.read(learner, course, "lesson.md").equals(md),
            "Students can read complete material");
        check(
            store
                .find(learner, course, "Class", "Why is new incorrect when declaring a Java class?")
                .get(0)
                .filename()
                .equals("lesson.md"),
            "Question finds a matching class declaration");
        check(
            store.find(learner, course, "Class", "what is photosynthesis?").isEmpty(),
            "Unmatched question permits a general answer");
        check(
            store.find(learner, course, "Polymorphism", "").get(0).page() == 2,
            "Topic lookup for quiz generation");
        check(
            store
                .find(learner, course, "Object", "balances OR * \"")
                .get(0)
                .filename()
                .equals("week.txt"),
            "Search treats operators as plain text");
        db.save(users);
      }
      try (var db = new SqliteStore(path)) {
        var users = db.load();
        var owner = (Instructor) users.get(0);
        var course = owner.getAuthoredCourses().get(0);
        var store = db.materials();
        check(
            store.names(users.get(1), course).size() == 3,
            "Course material survives save and restart");
        store.remove(owner, course, "lesson.md");
        check(
            store.find(users.get(1), course, "Class", "declarations").isEmpty(),
            "Removal clears search results");
      }
      var migration = dir.resolve("old.db");
      try (var db = new SqliteStore(migration)) {
        db.initialize(
            db.load(), "Existing", "existing@example.org", "existing-pass-01".toCharArray(), false);
      }
      try (var conn = DriverManager.getConnection("jdbc:sqlite:" + migration);
          var st = conn.createStatement()) {
        st.execute("DROP TABLE material_passages");
        st.execute("PRAGMA user_version=3");
      }
      try (var db = new SqliteStore(migration)) {
        var users = db.load();
        var owner = (Instructor) users.get(0);
        check(
            owner.getAuthoredCourses().isEmpty()
                && db.authenticate(users, owner.getEmail(), "existing-pass-01".toCharArray())
                    == owner,
            "Migration preserves existing credentials and empty courses");
        var course = owner.createCourse("After upgrade");
        db.save(users);
        db.materials().add(owner, course, pdf);
        check(
            db.materials().names(owner, course).size() == 1,
            "Older installations receive the material index");
      }
      System.out.println(passed + " material and setup checks passed.");
    } finally {
      try (var tree = Files.walk(dir)) {
        for (var p : tree.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
      }
    }
  }
}
