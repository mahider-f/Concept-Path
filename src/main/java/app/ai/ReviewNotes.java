package app.ai;

import static java.util.Map.entry;

import app.ai.StudyAssistant.Mistake;
import java.util.Map;

public final class ReviewNotes {
  private ReviewNotes() {}

  private record Key(String prompt, String answer) {}

  private static final Map<Key, String> NOTES =
      Map.ofEntries(
          entry(
              new Key("Which keyword declares a class?", "class"),
              "In Java, class Student {} declares the type Student. The expression new Student()"
                  + " creates one object of that type. Use class for the definition and new for an"
                  + " instance."),
          entry(
              new Key("What is a class?", "A blueprint"),
              "A class defines the fields and methods its objects can have. Two Student objects can"
                  + " have different names while sharing the same class."),
          entry(
              new Key("Which keyword creates an object?", "new"),
              "In Student s = new Student(), new creates an instance and calls a constructor. The"
                  + " variable s holds the reference."),
          entry(
              new Key("An object is an instance of what?", "A class"),
              "A class defines a type. Each time new Student() runs, it creates another instance of"
                  + " the Student class."),
          entry(
              new Key("Which modifier hides a field from other classes?", "private"),
              "A private balance field prevents unrelated classes from writing to it directly. The"
                  + " account can expose a deposit method that checks each amount."),
          entry(
              new Key("What protects object state?", "Validated methods"),
              "A validated method checks proposed changes before updating a field. For example,"
                  + " withdraw can refuse a negative amount."),
          entry(
              new Key("What is encapsulation?", "Controlled access to state"),
              "Encapsulation keeps data and the code that manages it together. Private fields and"
                  + " public methods let an object control how its values change."),
          entry(
              new Key(
                  "How should a bank account enforce a positive deposit?",
                  "Validate inside deposit()"),
              "Checking the amount inside deposit protects the balance regardless of which caller"
                  + " requests the deposit."),
          entry(
              new Key(
                  "How can a class protect an internal list from outside edits?",
                  "Return an immutable copy"),
              "List.copyOf(items) gives callers a list they cannot add to or remove from. Mutable"
                  + " objects inside it may still need separate protection."),
          entry(
              new Key("Which keyword extends a class?", "extends"),
              "In class Student extends User {}, Student inherits accessible members of User. A"
                  + " class uses implements for an interface."),
          entry(
              new Key("Which keyword invokes a superclass constructor?", "super"),
              "A subclass constructor can call super(name) to initialize its parent part. Calling"
                  + " this(name) delegates to another constructor of the same class."),
          entry(
              new Key("Runtime method selection uses what?", "Actual object type"),
              "If a User reference points to a Student, calling an overridden instance method runs"
                  + " the Student implementation."),
          entry(
              new Key("Which is compile-time polymorphism?", "Overloading"),
              "The compiler selects an overload using the argument types. For example, find(int)"
                  + " and find(String) share a name but accept different inputs."),
          entry(
              new Key("Which cannot be instantiated directly?", "Abstract class"),
              "An abstract class can define shared behavior. Create a concrete subclass instance"
                  + " such as Student and refer to it through its abstract parent User."),
          entry(
              new Key("Which keyword implements an interface?", "implements"),
              "In class Quiz implements Gradable, the class promises to provide the operations"
                  + " required by Gradable unless it is abstract."));

  public static String lookup(Mistake item) {
    return NOTES.get(new Key(item.prompt(), item.expected()));
  }
}
