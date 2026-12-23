package app.console;

import app.domain.*;
import app.service.LearningService;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public final class ConsoleApp {
  private final LearningService learning = new LearningService();
  private final ConsoleInput in;
  private final PrintStream out;
  private final List<User> users;

  public ConsoleApp(Scanner scanner, PrintStream out, List<User> users) {
    this.in = new ConsoleInput(scanner, out);
    this.out = out;
    this.users = List.copyOf(users);
  }

  public void run() {
    out.println("=== ConceptPath | Offline practice ===");

    try {
      while (true) {
        User user = choose("Select an account", users, true);
        if (user == null) break;
        out.println("Welcome, " + user.getName() + " | " + user.describeResponsibilities());
        try {
          if (user.getRole() == Role.INSTRUCTOR) teacherMenu((Instructor) user);
          else studentMenu((Student) user);
        } finally {
          out.println("Session ended: " + user.getName());
        }
      }
    } catch (ConsoleInput.EndOfInput e) {
      out.println("Input ended.");
    }
    out.println("Goodbye. In-memory changes are not saved after exit.");
  }

  private void teacherMenu(Instructor teacher) {
    while (true) {
      out.println(
          "\n"
              + "--- INSTRUCTOR MENU ---\n"
              + "1. Create course\n"
              + "2. Manage course\n"
              + "3. List authored courses\n"
              + "0. Switch account");
      int choice = in.number("Choice: ", 0, 3);
      try {
        switch (choice) {
          case 0:
            return;
          case 1:
            out.println("Course created: " + teacher.createCourse(in.text("Course title: ")));
            break;
          case 2:
            Course c = choose("Choose authored course", teacher.getAuthoredCourses(), true);
            if (c != null) teacherCourse(teacher, c);
            break;
          case 3:
            showList(teacher.getAuthoredCourses());
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void teacherCourse(Instructor teacher, Course c) {
    while (true) {
      out.println(
          "\n--- MANAGE: "
              + c.getTitle()
              + " ---\n"
              + "1. View course map\n"
              + "2. Add concept\n"
              + "3. Edit concept\n"
              + "4. Remove concept\n"
              + "5. Add relationship\n"
              + "6. Edit relationship\n"
              + "7. Remove relationship\n"
              + "8. Create quiz\n"
              + "9. Manage quiz questions / archive\n"
              + "10. View learners and quiz history\n"
              + "0. Back");
      int choice = in.number("Choice: ", 0, 10);
      try {
        Concept concept;
        ConceptLink link;
        switch (choice) {
          case 0:
            return;
          case 1:
            showMap(c.getConcepts(), c.getLinks());
            break;
          case 2:
            long id = in.number("Positive concept ID: ", 1, Integer.MAX_VALUE);
            teacher.addConcept(c, new Concept(id, in.text("Title: "), in.text("Description: ")));
            out.println("Concept added.");
            break;
          case 3:
            concept = choose("Edit concept", c.getConcepts(), true);
            if (concept != null) {
              teacher.updateConcept(
                  c, concept, in.text("New title: "), in.text("New description: "));
              out.println("Concept updated.");
            }
            break;
          case 4:
            concept = choose("Remove concept", c.getConcepts(), true);
            if (concept != null && in.confirm("Remove this concept?")) {
              teacher.removeConcept(c, concept);
              out.println("Concept removed.");
            }
            break;
          case 5:
            link = readLink(c.getConcepts());
            if (link != null) {
              teacher.addLink(c, link);
              out.println("Relationship added.");
            }
            break;
          case 6:
            ConceptLink old = choose("Edit relationship", c.getLinks(), true);
            if (old != null) {
              link = readLink(c.getConcepts());
              if (link != null) {
                teacher.replaceLink(c, old, link);
                out.println("Relationship updated.");
              }
            }
            break;
          case 7:
            link = choose("Remove relationship", c.getLinks(), true);
            if (link != null && in.confirm("Remove this relationship?")) {
              teacher.removeLink(c, link);
              out.println("Relationship removed.");
            }
            break;
          case 8:
            createQuiz(teacher, c);
            break;
          case 9:
            Quiz q = choose("Select quiz", c.getQuizzes(), true);
            if (q != null) manageQuiz(teacher, c, q);
            break;
          case 10:
            learnerReport(teacher, c);
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void createQuiz(Instructor teacher, Course course) {
    Concept concept = choose("Choose quiz concept", course.getConcepts(), true);
    if (concept == null) return;
    String title = in.text("Quiz title: ");
    int count = in.number("Number of questions (0 cancels): ", 0, 30);
    if (count == 0) return;
    List<Question> questions = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      out.println("Question " + (i + 1));
      questions.add(readQuestion());
    }
    teacher.createQuiz(course, concept, title, questions);
    out.println("Quiz created.");
  }

  private Question readQuestion() {
    String prompt = in.text("Question prompt: ");
    int count = in.number("Number of options: ", 2, 6);
    String[] options = new String[count];
    for (int i = 0; i < count; i++) options[i] = in.text("Option " + (i + 1) + ": ");
    int correct = in.number("Correct option number: ", 1, count) - 1;
    return new Question(prompt, options, correct);
  }

  private void manageQuiz(Instructor teacher, Course c, Quiz q) {
    while (true) {
      out.println(
          "\n--- QUIZ: "
              + q.getTitle()
              + " ---\n"
              + "1. View questions and answer keys\n"
              + "2. Add question\n"
              + "3. Edit question\n"
              + "4. Remove question\n"
              + "5. Archive quiz\n"
              + "0. Back");
      int choice = in.number("Choice: ", 0, 5);
      try {
        switch (choice) {
          case 0:
            return;
          case 1:
            showQuestions(q, true);
            break;
          case 2:
            teacher.addQuestion(c, q, readQuestion());
            out.println("Question added.");
            break;
          case 3:
            showQuestions(q, true);
            int edit = in.number("Question number (0 cancels): ", 0, q.getQuestions().size());
            if (edit > 0) {
              teacher.replaceQuestion(c, q, edit - 1, readQuestion());
              out.println("Question updated.");
            }
            break;
          case 4:
            showQuestions(q, true);
            int remove = in.number("Question number (0 cancels): ", 0, q.getQuestions().size());
            if (remove > 0 && in.confirm("Remove this question?")) {
              teacher.removeQuestion(c, q, remove - 1);
              out.println("Question removed.");
            }
            break;
          case 5:
            if (in.confirm("Archive quiz? Previous attempts will be retained")) {
              teacher.archiveQuiz(c, q);
              out.println("Quiz archived.");
              return;
            }
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void learnerReport(Instructor teacher, Course c) {
    out.println("Enrolled learners: " + c.getStudents().size());
    int count = 0, correct = 0, total = 0;
    for (Student s : c.getStudents()) {
      out.println("Learner: " + s.getName());
      int own = 0;
      for (QuizAttempt a : s.getAttempts())
        if (a.getQuiz().getCourse() == c) {
          printSummary(a);
          own++;
          count++;
          correct += a.getScore().correct();
          total += a.getScore().total();
        }
      if (own == 0) out.println("  No completed attempts.");
    }
    out.println("Course attempts: " + count);
    for (var summary : learning.summary(teacher, c)) {
      out.println(
          summary.concept()
              + " | "
              + summary.assessed()
              + "/"
              + summary.enrolled()
              + " assessed | "
              + summary.mastered()
              + " mastered");
    }
    if (total > 0) out.printf("Overall quiz accuracy: %.2f%%%n", 100.0 * correct / total);
  }

  private List<Course> allCourses() {
    List<Course> courses = new ArrayList<>();
    for (User user : users)
      if (user instanceof Instructor) courses.addAll(((Instructor) user).getAuthoredCourses());
    return courses;
  }

  private void studentMenu(Student student) {
    while (true) {
      out.println(
          "\n"
              + "--- STUDENT MENU ---\n"
              + "1. Browse and enroll in courses\n"
              + "2. Open enrolled course\n"
              + "3. View all quiz history\n"
              + "0. Switch account");
      int choice = in.number("Choice: ", 0, 3);
      try {
        switch (choice) {
          case 0:
            return;
          case 1:
            Course c = choose("Available courses", allCourses(), true);
            if (c != null) {
              student.enroll(c);
              out.println("Enrolled: " + c.getTitle());
            }
            break;
          case 2:
            Course enrolled = choose("Enrolled courses", student.getEnrolledCourses(), true);
            if (enrolled != null) studentCourse(student, enrolled);
            break;
          case 3:
            history(student, null);
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void studentCourse(Student student, Course c) {
    while (true) {
      out.println(
          "\n--- STUDY: "
              + c.getTitle()
              + " ---\n"
              + "1. View authored concept map\n"
              + "2. Find concept by ID or title\n"
              + "3. Manage personal map\n"
              + "4. Take quiz\n"
              + "5. View course quiz history\n"
              + "6. My progress and next quiz\n"
              + "0. Back");
      int choice = in.number("Choice: ", 0, 6);
      try {
        switch (choice) {
          case 0:
            return;
          case 1:
            showMap(c.getConcepts(), c.getLinks());
            break;
          case 2:
            int mode = in.number("Search by 1=ID, 2=title: ", 1, 2);
            Concept concept =
                mode == 1
                    ? c.findConcept(in.number("ID: ", 1, Integer.MAX_VALUE))
                    : c.findConcept(in.text("Title: "));
            out.println(concept.getTitle() + ": " + concept.getDescription());
            break;
          case 3:
            personalMenu(student, c);
            break;
          case 4:
            Quiz q = choose("Select quiz", c.getQuizzes(), true);
            if (q != null) takeQuiz(student, q);
            break;
          case 5:
            history(student, c);
            break;
          case 6:
            for (var r : learning.progress(student, c).values())
              out.println(
                  r.concept()
                      + " | "
                      + r.status()
                      + (r.attempts() == 0 ? "" : " | " + r.evidence()));
            var next = learning.recommend(student, c);
            out.println(next.title() + " - " + next.reason());
            if (next.quiz().isPresent() && in.confirm("Start suggested quiz?"))
              takeQuiz(student, next.quiz().get());
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void personalMenu(Student s, Course c) {
    while (true) {
      ConceptMap map = s.getPersonalMap(c);
      out.println(
          "\n"
              + "--- PERSONAL MAP ---\n"
              + "1. View my map\n"
              + "2. Add relationship\n"
              + "3. Edit relationship\n"
              + "4. Remove relationship\n"
              + "5. Reset from authored map\n"
              + "0. Back");
      int choice = in.number("Choice: ", 0, 5);
      try {
        switch (choice) {
          case 0:
            return;
          case 1:
            showMap(map.getConcepts(), map.getLinks());
            break;
          case 2:
            ConceptLink link = readLink(map.getConcepts());
            if (link != null) {
              map.addLink(link);
              out.println("Personal relationship added.");
            }
            break;
          case 3:
            ConceptLink old = choose("Edit personal relationship", map.getLinks(), true);
            if (old != null) {
              ConceptLink replacement = readLink(map.getConcepts());
              if (replacement != null) {
                map.replaceLink(old, replacement);
                out.println("Personal relationship updated.");
              }
            }
            break;
          case 4:
            ConceptLink remove = choose("Remove personal relationship", map.getLinks(), true);
            if (remove != null) {
              map.removeLink(remove);
              out.println("Personal relationship removed.");
            }
            break;
          case 5:
            if (in.confirm("Discard personal relationships and copy latest course map?")) {
              s.resetPersonalMap(c);
              out.println("Personal map reset.");
            }
            break;
          default:
            break;
        }
      } catch (IllegalArgumentException | SecurityException e) {
        error(e);
      }
    }
  }

  private void takeQuiz(Student student, Quiz q) {
    List<Integer> answers = new ArrayList<>();
    List<Question> questions = q.getQuestions();
    out.println("Quiz: " + q.getTitle() + " (enter 0 to cancel without saving)");
    for (int i = 0; i < questions.size(); i++) {
      Question question = questions.get(i);
      printQuestion(question, i + 1, false);
      int answer = in.number("Your answer: ", 0, question.getOptions().size());
      if (answer == 0) {
        out.println("Quiz cancelled; no attempt saved.");
        return;
      }
      answers.add(answer - 1);
    }
    if (!in.confirm("Submit quiz?")) {
      out.println("Quiz cancelled; no attempt saved.");
      return;
    }
    QuizAttempt attempt = student.submitQuiz(q, answers);
    printSummary(attempt);
    printFeedback(attempt);
    out.println("Attempt saved in memory.");
    var record = learning.progress(student, q.getCourse()).get(q.getConcept());
    out.println(record.concept() + " | " + record.status() + " | " + record.evidence());
    var next = learning.recommend(student, q.getCourse());
    out.println(next.title() + " - " + next.reason());
  }

  private void history(Student s, Course course) {
    List<QuizAttempt> attempts = new ArrayList<>();
    for (QuizAttempt a : s.getAttempts())
      if (course == null || a.getQuiz().getCourse() == course) attempts.add(a);
    if (attempts.isEmpty()) {
      out.println("No completed attempts.");
      return;
    }
    for (int i = 0; i < attempts.size(); i++) {
      out.print((i + 1) + ". ");
      printSummary(attempts.get(i));
    }
    int index = in.number("View detailed feedback (0 back): ", 0, attempts.size());
    if (index > 0) printFeedback(attempts.get(index - 1));
  }

  private void printSummary(QuizAttempt a) {
    out.printf(
        "%s [%s] | Score: %d/%d (%.2f%%) | %s%n",
        a.getQuiz().getTitle(),
        a.getConceptTitle(),
        a.getScore().correct(),
        a.getScore().total(),
        a.accuracy() * 100,
        a.getSubmittedAt());
  }

  private void printFeedback(QuizAttempt attempt) {
    int i = 1;
    for (QuizAttempt.AnswerFeedback f : attempt.getFeedback()) {
      out.println((i++) + ". " + f.getPrompt() + " | " + (f.isCorrect() ? "Correct" : "Incorrect"));
      out.println(
          "   Your answer: "
              + f.getSelectedAnswer()
              + " | Correct answer: "
              + f.getCorrectAnswer());
    }
  }

  private ConceptLink readLink(List<Concept> concepts) {
    Concept source = choose("Choose source concept", concepts, true);
    if (source == null) return null;
    Concept target = choose("Choose target concept", concepts, true);
    if (target == null) return null;
    String phrase = in.text("Linking phrase: ");
    boolean prerequisite = in.confirm("Is source a prerequisite of target?");
    return new ConceptLink(source, target, phrase, prerequisite);
  }

  private void showMap(List<Concept> concepts, List<ConceptLink> links) {
    out.println("Concepts:");
    if (concepts.isEmpty()) out.println("  No concepts yet.");
    for (Concept c : concepts)
      out.println("  [" + c.getId() + "] " + c.getTitle() + ": " + c.getDescription());
    out.println("Relationships:");
    if (links.isEmpty()) out.println("  No relationships yet.");
    for (ConceptLink l : links) out.println("  " + l);
  }

  private void showQuestions(Quiz q, boolean key) {
    List<Question> list = q.getQuestions();
    for (int i = 0; i < list.size(); i++) printQuestion(list.get(i), i + 1, key);
  }

  private void printQuestion(Question q, int number, boolean key) {
    out.println(number + ". " + q.getPrompt());
    List<String> options = q.getOptions();
    for (int i = 0; i < options.size(); i++) out.println("   " + (i + 1) + ") " + options.get(i));
    if (key) out.println("   Answer key: " + q.getCorrectAnswer());
  }

  private <T> T choose(String title, List<T> items, boolean cancel) {
    out.println("\n" + title);
    if (items.isEmpty()) {
      out.println("Nothing available.");
      return null;
    }
    for (int i = 0; i < items.size(); i++) {
      T item = items.get(i);
      String label =
          item instanceof User
              ? ((User) item).getName() + " [" + ((User) item).getRole() + "]"
              : item.toString();
      out.println((i + 1) + ". " + label);
    }
    if (cancel) out.println("0. Back / cancel");
    int index = in.number("Choice: ", cancel ? 0 : 1, items.size());
    return index == 0 ? null : items.get(index - 1);
  }

  private void showList(List<?> items) {
    if (items.isEmpty()) out.println("Nothing available.");
    for (Object item : items) out.println("- " + item);
  }

  private void error(RuntimeException e) {
    out.println("Operation rejected: " + e.getMessage());
  }
}
