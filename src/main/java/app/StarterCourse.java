package app;

import app.domain.*;
import java.util.List;

public final class StarterCourse {
  private StarterCourse() {}

  public static Course create(Instructor teacher) {
    Course course = teacher.createCourse("OOP Fundamentals");
    Concept a = new Concept(1, "Class", "A blueprint for creating objects.");
    Concept b = new Concept(2, "Object", "An instance of a class.");
    Concept c = new Concept(3, "Encapsulation", "Protecting state through controlled access.");
    Concept d =
        new Concept(4, "Inheritance", "A subclass inherits accessible members of a superclass.");
    Concept e =
        new Concept(
            5, "Polymorphism", "A common reference can dispatch to different implementations.");
    Concept f =
        new Concept(6, "Abstraction", "Expose essential behavior and hide implementation details.");
    for (Concept concept : new Concept[] {a, b, c, d, e, f}) teacher.addConcept(course, concept);
    teacher.addLink(course, new ConceptLink(a, b, "is a blueprint for", true));
    teacher.addLink(course, new ConceptLink(a, c, "supports", true));
    teacher.addLink(course, new ConceptLink(a, d, "is a foundation for", true));
    teacher.addLink(course, new ConceptLink(d, e, "enables overriding", true));
    teacher.addLink(course, new ConceptLink(f, e, "supports", false));
    teacher.createQuiz(
        course,
        a,
        "Class practice",
        List.of(
            q("What is a class?", 0, "A blueprint", "An instance", "A loop"),
            q("Which keyword declares a class?", 1, "new", "class", "extends")));
    teacher.createQuiz(
        course,
        b,
        "Object practice",
        List.of(
            q("Which keyword creates an object?", 1, "void", "new", "private"),
            q("An object is an instance of what?", 0, "A class", "A package", "A comment")));
    teacher.createQuiz(
        course,
        c,
        "Encapsulation practice",
        List.of(
            q(
                "Which modifier hides a field from other classes?",
                1,
                "public",
                "private",
                "protected"),
            q(
                "What protects object state?",
                0,
                "Validated methods",
                "Public fields",
                "Unrestricted setters"),
            q("What is encapsulation?", 2, "Inheritance", "Looping", "Controlled access to state"),
            q(
                "How should a bank account enforce a positive deposit?",
                0,
                "Validate inside deposit()",
                "Make the balance public",
                "Let callers update the field directly"),
            q(
                "How can a class protect an internal list from outside edits?",
                1,
                "Return the original list",
                "Return an immutable copy",
                "Make the list public")));
    teacher.createQuiz(
        course,
        d,
        "Inheritance practice",
        List.of(
            q("Which keyword extends a class?", 2, "implements", "import", "extends"),
            q("Which keyword invokes a superclass constructor?", 0, "super", "this", "new")));
    teacher.createQuiz(
        course,
        e,
        "Polymorphism practice",
        List.of(
            q(
                "Runtime method selection uses what?",
                1,
                "Variable name",
                "Actual object type",
                "File name"),
            q(
                "Which is compile-time polymorphism?",
                0,
                "Overloading",
                "Overriding",
                "Instantiation")));
    teacher.createQuiz(
        course,
        f,
        "Abstraction practice",
        List.of(
            q(
                "Which cannot be instantiated directly?",
                1,
                "Concrete class",
                "Abstract class",
                "ArrayList"),
            q("Which keyword implements an interface?", 2, "extends", "class", "implements")));
    return course;
  }

  private static Question q(String prompt, int answer, String... options) {
    return new Question(prompt, options, answer);
  }
}
