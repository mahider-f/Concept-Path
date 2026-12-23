package app;

import app.domain.*;
import java.util.*;

public final class CoreTests {
  private static int passed;

  private static void test(String name, Runnable run) {
    run.run();
    passed++;
    System.out.println("PASS: " + name);
  }

  private static void check(boolean condition) {
    if (!condition) throw new AssertionError("Expected condition to hold");
  }

  private static void rejects(Class<? extends Throwable> type, Runnable action) {
    try {
      action.run();
    } catch (Throwable ex) {
      if (type.isInstance(ex)) return;
      throw new AssertionError("Expected " + type.getSimpleName() + ", got " + ex, ex);
    }
    throw new AssertionError("Expected " + type.getSimpleName());
  }

  private static final class Fixture {
    final Instructor teacher = new Instructor(1, "Teacher", "t@example.test");
    final Student student = new Student(2, "Student", "s@example.test");
    final Course course = teacher.createCourse("OOP");
    final Concept a = new Concept(1, "Class", "A blueprint");
    final Concept b = new Concept(2, "Object", "An instance");
    final Concept c = new Concept(3, "Encapsulation", "Controlled state access");
    final Quiz quiz;

    Fixture() {
      for (Concept x : List.of(a, b, c)) teacher.addConcept(course, x);
      teacher.addLink(course, new ConceptLink(a, b, "precedes", true));
      teacher.addLink(course, new ConceptLink(b, c, "precedes", true));
      quiz =
          teacher.createQuiz(
              course,
              c,
              "Practice",
              List.of(
                  new Question("Access modifier?", List.of("public", "private"), 1),
                  new Question("Protect state?", List.of("yes", "no"), 0)));
      student.enroll(course);
    }
  }

  public static void main(String[] args) {
    test(
        "abstract User and runtime polymorphism",
        () -> {
          Fixture f = new Fixture();
          List<User> users = List.of(f.teacher, f.student);
          check(
              users.get(0).getRole() == Role.INSTRUCTOR && users.get(1).getRole() == Role.STUDENT);
          check(
              !users
                  .get(0)
                  .describeResponsibilities()
                  .equals(users.get(1).describeResponsibilities()));
        });
    test(
        "invalid user attributes rejected",
        () -> rejects(IllegalArgumentException.class, () -> new Student(0, "A", "a@example.test")));
    test(
        "blank concept rejected",
        () -> rejects(IllegalArgumentException.class, () -> new Concept(1, " ", "description")));
    test(
        "duplicate concept ID rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.addConcept(f.course, new Concept(1, "Other", "desc")));
          check(f.course.getConcepts().size() == 3);
        });
    test(
        "course ownership enforced",
        () -> {
          Fixture f = new Fixture();
          Instructor other = new Instructor(3, "Other", "o@example.test");
          rejects(
              SecurityException.class,
              () -> other.addConcept(f.course, new Concept(4, "Other", "desc")));
        });
    test(
        "duplicate prerequisite rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class,
              () ->
                  f.teacher.addLink(f.course, new ConceptLink(f.a, f.b, "different label", true)));
        });
    test(
        "transitive prerequisite cycle rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.addLink(f.course, new ConceptLink(f.c, f.a, "precedes", true)));
          check(f.course.getLinks().size() == 2);
        });
    test(
        "self prerequisite rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class, () -> new ConceptLink(f.a, f.a, "requires", true));
        });
    test(
        "descriptive cycles allowed",
        () -> {
          Fixture f = new Fixture();
          f.teacher.addLink(f.course, new ConceptLink(f.c, f.a, "relates to", false));
          check(f.course.getLinks().size() == 3);
        });
    test(
        "foreign concept link rejected",
        () -> {
          Fixture f = new Fixture();
          Concept outsider = new Concept(1, "Outside", "desc");
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.addLink(f.course, new ConceptLink(outsider, f.b, "precedes", true)));
        });
    test(
        "personal map changes are isolated",
        () -> {
          Fixture f = new Fixture();
          ConceptMap personal = f.student.getPersonalMap(f.course);
          personal.removeLink(personal.getLinks().get(0));
          Student other = new Student(4, "Other", "o@example.test");
          other.enroll(f.course);
          check(
              personal.getLinks().size() == 1
                  && f.course.getLinks().size() == 2
                  && other.getPersonalMap(f.course).getLinks().size() == 2);
        });
    test(
        "unenrolled student denied personal map",
        () -> {
          Fixture f = new Fixture();
          Student other = new Student(4, "Other", "o@example.test");
          rejects(SecurityException.class, () -> other.getPersonalMap(f.course));
        });
    test(
        "read-only collection views",
        () -> {
          Fixture f = new Fixture();
          rejects(UnsupportedOperationException.class, () -> f.course.getConcepts().clear());
          rejects(UnsupportedOperationException.class, () -> f.quiz.getQuestions().clear());
          rejects(UnsupportedOperationException.class, () -> f.student.getAttempts().clear());
        });
    test(
        "question options defensively copied",
        () -> {
          List<String> options = new ArrayList<>(List.of("yes", "no"));
          Question question = new Question("Question", options, 0);
          options.clear();
          check(question.getOptions().size() == 2 && question.checkAnswer(0));
        });
    test(
        "invalid correct option rejected",
        () ->
            rejects(
                IllegalArgumentException.class,
                () -> new Question("Question", List.of("yes", "no"), 2)));
    test(
        "empty quiz rejected",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class,
              () -> f.teacher.createQuiz(f.course, f.c, "Empty", List.of()));
        });
    test(
        "Gradable interface calculates score",
        () -> {
          Fixture f = new Fixture();
          Gradable g = f.quiz;
          Score score = g.grade(List.of(1, 1));
          check(score.correct() == 1 && score.total() == 2 && score.accuracy() == 0.5);
        });
    test(
        "score invariants enforced",
        () -> {
          rejects(IllegalArgumentException.class, () -> new Score(3, 2));
          rejects(IllegalArgumentException.class, () -> new Score(0, 0));
          rejects(IllegalArgumentException.class, () -> new Score(-1, 2));
        });
    test(
        "valid quiz creates immutable attempt",
        () -> {
          Fixture f = new Fixture();
          List<Integer> answers = new ArrayList<>(List.of(1, 0));
          QuizAttempt a = f.student.submitQuiz(f.quiz, answers);
          answers.clear();
          check(
              a.accuracy() == 1
                  && a.isCorrect(0)
                  && a.getAnswers().size() == 2
                  && f.student.getAttempts().size() == 1);
        });
    test(
        "incomplete submission leaves history unchanged",
        () -> {
          Fixture f = new Fixture();
          rejects(IllegalArgumentException.class, () -> f.student.submitQuiz(f.quiz, List.of(1)));
          check(f.student.getAttempts().isEmpty());
        });
    test(
        "invalid answer leaves history unchanged",
        () -> {
          Fixture f = new Fixture();
          rejects(
              IllegalArgumentException.class, () -> f.student.submitQuiz(f.quiz, List.of(1, 9)));
          check(f.student.getAttempts().isEmpty());
        });
    test(
        "unenrolled student cannot submit quiz",
        () -> {
          Fixture f = new Fixture();
          Student other = new Student(4, "Other", "o@example.test");
          rejects(SecurityException.class, () -> other.submitQuiz(f.quiz, List.of(1, 0)));
        });
    System.out.println("\n" + passed + " tests passed.");
  }
}
