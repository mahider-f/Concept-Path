package app;

import app.console.ConsoleApp;
import app.domain.*;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Scanner;

public final class CourseWorkflowTests {
  private static int passed;

  private static void test(String name, Runnable test) {
    test.run();
    passed++;
    System.out.println("PASS: " + name);
  }

  private static void check(boolean result) {
    if (!result) throw new AssertionError("Expected condition to hold");
  }

  private static void rejects(Class<? extends Throwable> type, Runnable action) {
    try {
      action.run();
    } catch (RuntimeException e) {
      if (type.isInstance(e)) return;
      throw e;
    }
    throw new AssertionError("Expected " + type.getSimpleName());
  }

  private static final class Fixture {
    final Instructor teacher = new Instructor(1, "Teacher", "t@test");
    final Student student = new Student(2, "Student", "s@test");
    final Course c = teacher.createCourse("Course");
    final Concept a = new Concept(1, "A"), b = new Concept(2, "B"), d = new Concept(3, "C");
    final Quiz q;

    Fixture() {
      teacher.addConcept(c, a);
      teacher.addConcept(c, b);
      teacher.addConcept(c, d);
      teacher.addLink(c, new ConceptLink(a, b, "before", true));
      teacher.addLink(c, new ConceptLink(b, d, "before", true));
      q = teacher.createQuiz(c, b, "Quiz", List.of(question()));
      student.enroll(c);
    }
  }

  private static Question question() {
    return new Question("Original?", new String[] {"Yes", "No"}, 0);
  }

  private static String console(List<User> users, String... lines) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (Scanner scanner = new Scanner(String.join("\n", lines) + "\n");
        PrintStream out = new PrintStream(bytes)) {
      new ConsoleApp(scanner, out, users).run();
    }
    return bytes.toString();
  }

  public static void main(String[] args) {
    test(
        "constructor overloading and concept lookup overloads",
        () -> {
          Fixture f = new Fixture();
          check(
              f.a.getDescription().equals("No description available")
                  && f.c.findConcept(1) == f.c.findConcept("a"));
        });
    test(
        "multilevel inheritance and interface dispatch",
        () -> {
          Fixture f = new Fixture();
          Assessment a = f.q;
          Gradable g = a;
          check(a instanceof MultipleChoiceQuiz && g.grade(List.of(0)).correct() == 1);
        });
    test(
        "options array is defensively copied",
        () -> {
          String[] opts = {"Yes", "No"};
          Question q = new Question("Q", opts, 0);
          opts[0] = "changed";
          check(q.getCorrectAnswer().equals("Yes"));
        });
    test(
        "duplicate course and concept titles rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(IllegalArgumentException.class, () -> f.teacher.createCourse("course"));
          rejects(
              IllegalArgumentException.class, () -> f.teacher.addConcept(f.c, new Concept(4, "a")));
        });
    test(
        "teacher concept edit and atomic invalid edit",
        () -> {
          Fixture f = new Fixture();
          f.teacher.updateConcept(f.c, f.a, "Updated", "New description");
          check(f.c.findConcept("Updated") == f.a);
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.updateConcept(f.c, f.a, "Another", " "));
          check(f.a.getTitle().equals("Updated"));
          rejects(
              IllegalArgumentException.class, () -> f.teacher.updateConcept(f.c, f.a, "B", "desc"));
        });
    test(
        "teacher concept removal respects links and quizzes",
        () -> {
          Fixture f = new Fixture();
          rejects(IllegalArgumentException.class, () -> f.teacher.removeConcept(f.c, f.b));
          rejects(IllegalArgumentException.class, () -> f.teacher.removeConcept(f.c, f.a));
          Concept free = new Concept(4, "Free");
          f.teacher.addConcept(f.c, free);
          f.teacher.removeConcept(f.c, free);
          check(f.c.getConcepts().size() == 3);
        });
    test(
        "relationship replacement validates without losing old link",
        () -> {
          Fixture f = new Fixture();
          ConceptLink old = f.c.getLinks().get(0);
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.replaceLink(f.c, old, new ConceptLink(f.d, f.b, "before", true)));
          check(f.c.getLinks().get(0) == old);
          f.teacher.replaceLink(f.c, old, new ConceptLink(f.a, f.b, "supports", true));
          check(f.c.getLinks().get(0).phrase().equals("supports"));
        });
    test(
        "teacher can remove relationship",
        () -> {
          Fixture f = new Fixture();
          f.teacher.removeLink(f.c, f.c.getLinks().get(0));
          check(f.c.getLinks().size() == 1);
        });
    test(
        "question add, replace and remove preserve historical feedback",
        () -> {
          Fixture f = new Fixture();
          QuizAttempt a = f.student.submitQuiz(f.q, List.of(0));
          f.teacher.replaceQuestion(
              f.c, f.q, 0, new Question("Changed?", new String[] {"Yes", "No"}, 1));
          f.teacher.addQuestion(f.c, f.q, question());
          f.teacher.removeQuestion(f.c, f.q, 1);
          check(
              a.isCorrect(0)
                  && a.getFeedback().get(0).getPrompt().equals("Original?")
                  && f.q.grade(List.of(0)).correct() == 0);
          rejects(IllegalArgumentException.class, () -> f.teacher.removeQuestion(f.c, f.q, 0));
        });
    test(
        "archive blocks new attempts and preserves old ones",
        () -> {
          Fixture f = new Fixture();
          f.student.submitQuiz(f.q, List.of(0));
          f.teacher.archiveQuiz(f.c, f.q);
          check(f.c.getQuizzes().isEmpty() && f.student.getAttempts().size() == 1);
          rejects(SecurityException.class, () -> f.student.submitQuiz(f.q, List.of(0)));
        });
    test(
        "concept cannot be shared across authored courses",
        () -> {
          Fixture f = new Fixture();
          Course other = f.teacher.createCourse("Other");
          rejects(IllegalArgumentException.class, () -> f.teacher.addConcept(other, f.a));
          check(other.getConcepts().isEmpty());
        });
    test(
        "ownership enforced on new instructor operations",
        () -> {
          Fixture f = new Fixture();
          Instructor other = new Instructor(3, "Other", "o@test");
          rejects(SecurityException.class, () -> other.updateConcept(f.c, f.a, "X", "Y"));
          rejects(SecurityException.class, () -> other.addQuestion(f.c, f.q, question()));
          rejects(SecurityException.class, () -> other.archiveQuiz(f.c, f.q));
        });
    test(
        "cannot edit quiz using another owned course",
        () -> {
          Fixture f = new Fixture();
          Course other = f.teacher.createCourse("Other");
          rejects(
              IllegalArgumentException.class, () -> f.teacher.addQuestion(other, f.q, question()));
        });
    test(
        "enrollment is idempotent and roster is protected",
        () -> {
          Fixture f = new Fixture();
          f.student.enroll(f.c);
          check(f.c.getStudents().size() == 1 && f.student.getEnrolledCourses().size() == 1);
          rejects(UnsupportedOperationException.class, () -> f.c.getStudents().clear());
        });
    test(
        "reset personal map uses latest authored map",
        () -> {
          Fixture f = new Fixture();
          ConceptMap personal = f.student.getPersonalMap(f.c);
          personal.removeLink(personal.getLinks().get(0));
          f.teacher.addConcept(f.c, new Concept(4, "New"));
          check(personal.getConcepts().size() == 3);
          f.student.resetPersonalMap(f.c);
          check(
              f.student.getPersonalMap(f.c).getConcepts().size() == 4
                  && f.student.getPersonalMap(f.c).getLinks().size() == 2);
        });
    test(
        "console input recovers from nonnumeric and out-of-range values",
        () -> {
          String output = console(TestAccounts.createUsers(), "abc", "99", "0");
          check(
              output.contains("Enter a whole number")
                  && output.contains("Choose a number from")
                  && output.contains("Goodbye"));
        });
    test(
        "end-to-end: instructor creates course, concept, quiz; student enrolls and scores;"
            + " instructor sees attempt",
        () -> {
          List<User> users = TestAccounts.createUsers();
          String output =
              console(
                  users,
                  "1",
                  "1",
                  "Java Basics",
                  "2",
                  "2",
                  "2",
                  "1",
                  "New Topic",
                  "Description",
                  "8",
                  "1",
                  "New Quiz",
                  "1",
                  "Is Java object-oriented?",
                  "2",
                  "Yes",
                  "No",
                  "1",
                  "0",
                  "0",
                  "2",
                  "1",
                  "2",
                  "2",
                  "2",
                  "4",
                  "1",
                  "1",
                  "1",
                  "0",
                  "0",
                  "1",
                  "2",
                  "2",
                  "10",
                  "0",
                  "0",
                  "0");
          check(
              output.contains("Course created: Java Basics")
                  && output.contains("Concept added.")
                  && output.contains("Quiz created.")
                  && output.contains("Enrolled: Java Basics")
                  && output.contains("Score: 1/1")
                  && output.contains("Course attempts: 1"));
          check(((Student) users.get(1)).getAttempts().size() == 1);
        });
    test(
        "console cancellation and EOF never save partial attempts",
        () -> {
          List<User> users = TestAccounts.createUsers();
          String output = console(users, "2", "2", "1", "4", "3", "2", "0", "4", "3", "2");
          check(
              output.contains("Quiz cancelled")
                  && output.contains("Input ended")
                  && ((Student) users.get(1)).getAttempts().isEmpty());
        });
    test(
        "console personal map changes do not affect authored links",
        () -> {
          List<User> users = TestAccounts.createUsers();
          String output = console(users, "2", "2", "1", "3", "4", "1", "0", "0", "0", "0");
          Course c = ((Instructor) users.get(0)).getAuthoredCourses().get(0);
          check(
              output.contains("Personal relationship removed")
                  && c.getLinks().size() == 5
                  && ((Student) users.get(1)).getPersonalMap(c).getLinks().size() == 4);
        });
    System.out.println("\n" + passed + " course workflow tests passed.");
  }
}
