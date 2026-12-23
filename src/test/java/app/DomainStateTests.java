package app;

import app.domain.*;
import app.persistence.PasswordHash;
import java.util.List;

public final class DomainStateTests {
  private static int passed;

  private static void check(boolean yes, String name) {
    if (!yes) throw new AssertionError(name);
    System.out.println("PASS: " + name);
    passed++;
  }

  public static void main(String[] args) {
    List<User> users = TestAccounts.createUsers();
    Instructor t = (Instructor) users.get(0);
    Student s = (Student) users.get(1);
    Course c = t.getAuthoredCourses().get(0);
    Concept concept = c.getConcepts().get(0);
    t.setConceptPosition(c, concept, 100, 120);
    ConceptMap m = s.getPersonalMap(c);
    m.setPosition(concept, 200, 210);
    check(
        c.getPosition(concept)[0] == 100 && m.getPosition(concept)[0] == 200,
        "personal layout isolated");
    double[] position = m.getPosition(concept);
    position[0] = 5;
    check(m.getPosition(concept)[0] == 200, "position is defensively copied");
    Quiz q = c.getQuizzes().get(0);
    QuizAttempt a = s.submitQuiz(q, List.of(0, 1));
    t.replaceQuestion(c, q, 0, new Question("Changed", new String[] {"No", "Yes"}, 1));
    t.archiveQuiz(c, q);
    check(c.getArchivedQuizzes().contains(q), "archived quiz retained");
    QuizAttempt restored =
        QuizAttempt.restore(
            s,
            q,
            a.getConceptTitle(),
            a.getAnswers(),
            a.getFeedback(),
            a.getScore(),
            a.getSubmittedAt());
    check(
        restored.getFeedback().get(0).getPrompt().equals("What is a class?")
            && restored.accuracy() == 1
            && restored.getSubmittedAt().equals(a.getSubmittedAt()),
        "historical snapshot restored without regrading");
    String hash = PasswordHash.create(TestAccounts.STUDENT_PASSWORD.toCharArray());
    check(
        PasswordHash.verify(TestAccounts.STUDENT_PASSWORD.toCharArray(), hash)
            && !PasswordHash.verify("wrong".toCharArray(), hash),
        "password hashing and verification");
    check(
        !hash.equals(PasswordHash.create(TestAccounts.STUDENT_PASSWORD.toCharArray())), "password salts differ");
    System.out.println(passed + " domain tests passed.");
  }
}
