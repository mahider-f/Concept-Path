package app;

import app.domain.*;
import java.util.ArrayList;
import java.util.List;

public final class TestAccounts {
  private TestAccounts() {}

  public static final String TEACHER_PASSWORD = java.util.UUID.randomUUID().toString();
  public static final String STUDENT_PASSWORD = java.util.UUID.randomUUID().toString();

  public static List<User> createUsers() {
    Instructor teacher = new Instructor(1, "Taylor", "teacher@example.test");
    Student first = new Student(2, "Sam", "student@example.test");
    Student second = new Student(3, "Alex", "student2@example.test");
    Course course = StarterCourse.create(teacher);
    first.enroll(course);
    second.enroll(course);
    List<User> users = new ArrayList<>();
    users.add(teacher);
    users.add(first);
    users.add(second);
    return users;
  }

  public static app.persistence.SqliteStore open(java.nio.file.Path path) throws Exception {
    var db = new app.persistence.SqliteStore(path);
    try {
      var users = db.load();
      if (users.isEmpty()) {
        var fixtures = createUsers();
        for (User u : fixtures)
          db.register(
              users,
              u.getName(),
              u.getEmail(),
              u.getRole(),
              (u instanceof Instructor
                      ? TestAccounts.TEACHER_PASSWORD
                      : TestAccounts.STUDENT_PASSWORD)
                  .toCharArray());
        db.save(fixtures);
      }
      return db;
    } catch (Exception e) {
      db.close();
      throw e;
    }
  }
}
