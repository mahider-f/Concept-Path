package app;

import app.domain.*;
import app.service.*;
import java.util.*;

public final class PersonalizedLearningTests {
  private static int passed;

  private static void check(boolean condition, String name) {
    if (!condition) throw new AssertionError(name);
    passed++;
    System.out.println("PASS: " + name);
  }

  public static void main(String[] args) {
    var users = TestAccounts.createUsers();
    Instructor teacher = (Instructor) users.get(0);
    Student student = (Student) users.get(1);
    Course course = teacher.getAuthoredCourses().get(0);
    ConceptMap personal = student.getPersonalMap(course);
    var analysis = new PersonalMapAnalysis();

    check(analysis.compare(course.getLinks(), personal.getLinks()).aligned(), "matching map is aligned");
    Concept inheritance = course.findConcept("Inheritance");
    Concept polymorphism = course.findConcept("Polymorphism");
    ConceptLink expected =
        course.getLinks().stream()
            .filter(l -> l.prerequisite() && l.source() == inheritance && l.target() == polymorphism)
            .findFirst()
            .orElseThrow();
    ConceptLink personalExpected =
        personal.getLinks().stream()
            .filter(l -> l.prerequisite() && l.source() == inheritance && l.target() == polymorphism)
            .findFirst()
            .orElseThrow();
    personal.removeLink(personalExpected);
    personal.addLink(new ConceptLink(polymorphism, inheritance, "reversed", true));
    var reverse = analysis.compare(course.getLinks(), personal.getLinks());
    check(
        reverse.findings().stream()
            .anyMatch(f -> f.kind() == PersonalMapAnalysis.Kind.REVERSED_PREREQUISITE),
        "map comparison identifies a reversed prerequisite");

    personal.removeLink(personal.getLinks().stream().filter(ConceptLink::prerequisite).filter(l -> l.source() == polymorphism && l.target() == inheritance).findFirst().orElseThrow());
    var missing = analysis.compare(course.getLinks(), personal.getLinks());
    check(
        missing.findings().stream()
            .anyMatch(
                f ->
                    f.kind() == PersonalMapAnalysis.Kind.MISSING_PREREQUISITE
                        && f.source() == expected.source()
                        && f.target() == expected.target()),
        "map comparison identifies a missing instructor prerequisite");

    Concept object = course.findConcept("Object");
    personal.addLink(new ConceptLink(object, inheritance, "might support", true));
    var additional = analysis.compare(course.getLinks(), personal.getLinks());
    check(
        additional.findings().stream()
            .anyMatch(f -> f.kind() == PersonalMapAnalysis.Kind.ADDITIONAL_PREREQUISITE),
        "additional student relationships are flagged for review, not called wrong");

    var paths = new LearningPathService();
    List<LearningPathService.Step> initial = paths.plan(student, course, polymorphism);
    check(
        initial.stream().map(s -> s.concept().getTitle()).toList()
            .equals(List.of("Class", "Inheritance", "Polymorphism")),
        "goal path includes transitive prerequisites in prerequisite order");
    check(
        initial.stream().noneMatch(s -> s.concept().getTitle().equals("Abstraction")),
        "descriptive links do not add learning-path prerequisites");
    student.submitQuiz(course.getQuizzes().get(0), List.of(0, 1));
    List<LearningPathService.Step> afterClass = paths.plan(student, course, polymorphism);
    check(
        afterClass.get(0).state() == LearningPathService.State.COMPLETED
            && afterClass.get(1).state() == LearningPathService.State.PENDING,
        "path updates completion from mastery and keeps later topics pending");
    student.submitQuiz(course.getQuizzes().get(3), List.of(0, 1));
    check(
        paths.plan(student, course, polymorphism).get(1).state()
            == LearningPathService.State.IN_PROGRESS,
        "attempted but unmastered prerequisites are marked in progress");
    try {
      paths.plan(student, course, new Concept(999, "Outside course"));
      throw new AssertionError("goal outside course should be rejected");
    } catch (IllegalArgumentException expectedError) {
      check(true, "learning path rejects goals outside the selected course");
    }
    System.out.println(passed + " personalized learning checks passed.");
  }
}
