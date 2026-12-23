package app.ui;

import app.TestAccounts;
import app.ai.OllamaTests;
import app.domain.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javax.imageio.ImageIO;

public final class DesktopSmoke {
  static Stage stage;
  static DesktopApp app;
  static Path output;

  static void fx(Runnable action) throws Exception {
    FutureTask<Void> task = new FutureTask<>(action, null);
    Platform.runLater(task);
    task.get(12, TimeUnit.SECONDS);
  }

  static <T> List<T> find(String selector, Class<T> type) {
    return stage.getScene().getRoot().lookupAll(selector).stream()
        .filter(type::isInstance)
        .map(type::cast)
        .toList();
  }

  static Optional<Button> button(String name) {
    return find(".button", Button.class).stream().filter(b -> b.getText().equals(name)).findFirst();
  }

  static void click(String name) {
    button(name).orElseThrow(() -> new AssertionError("Missing " + name)).fire();
    stage.getScene().getRoot().applyCss();
    stage.getScene().getRoot().layout();
  }

  static void expect(String text) {
    String screen =
        find(".label", Label.class).stream().map(Label::getText).collect(Collectors.joining("\n"));
    if (!screen.contains(text)) throw new AssertionError(text + " missing from " + screen);
    System.out.println("UI PASS: " + text);
  }

  static void ready() throws Exception {
    for (int i = 0; i < 150; i++) {
      boolean[] busy = {false};
      fx(() -> busy[0] = button("Cancel request").map(Button::isVisible).orElse(false));
      if (!busy[0]) return;
      Thread.sleep(60);
    }
    throw new AssertionError("Timed out");
  }

  static void reportReady() throws Exception {
    for (int i = 0; i < 150; i++) {
      boolean[] ready = {false};
      fx(
          () -> {
            Label status = (Label) stage.getScene().lookup("#progress-report-status");
            ready[0] = status != null && status.getText().equals("AI progress report ready.");
          });
      if (ready[0]) return;
      Thread.sleep(60);
    }
    throw new AssertionError("Progress report timed out");
  }

  static void mapExplanationReady() throws Exception {
    for (int i = 0; i < 150; i++) {
      boolean[] ready = {false};
      fx(
          () -> {
            Label status = (Label) stage.getScene().lookup("#map-analysis-status");
            ready[0] = status != null && status.getText().equals("Explanation ready.");
          });
      if (ready[0]) return;
      Thread.sleep(60);
    }
    throw new AssertionError("Map explanation timed out");
  }

  static void inspectConcept(long id) throws Exception {
    boolean[] detailsPresent = {false};
    fx(
        () -> {
          Platform.runLater(
              () -> {
                for (var window : List.copyOf(javafx.stage.Window.getWindows()))
                  if (window != stage
                      && window.getScene() != null
                      && window.getScene().getRoot() instanceof DialogPane pane) {
                    String labels =
                        pane.lookupAll(".label").stream()
                            .filter(Label.class::isInstance)
                            .map(Label.class::cast)
                            .map(Label::getText)
                            .collect(Collectors.joining("\n"));
                    detailsPresent[0] =
                        labels.contains("Current mastery")
                            && labels.contains("Related study materials")
                            && labels.contains("Previous mistakes")
                            && labels.contains("Recommended next action");
                    ((Button) pane.lookupButton(ButtonType.CLOSE)).fire();
                    return;
                  }
              });
          ((Button) stage.getScene().lookup("#concept-details-" + id)).fire();
        });
    if (!detailsPresent[0]) throw new AssertionError("Concept detail panel missing its study tools");
  }

  static void ask(String question) {
    ((TextArea) stage.getScene().lookup("#tutor-input")).setText(question);
    click("Ask locally");
  }

  static void signIn(boolean teacher) throws Exception {
    fx(
        () -> {
          for (TextField field : find(".text-field", TextField.class)) {
            if (field instanceof PasswordField)
              field.setText(
                  teacher ? TestAccounts.TEACHER_PASSWORD : TestAccounts.STUDENT_PASSWORD);
            else field.setText(teacher ? "teacher@example.test" : "student@example.test");
          }
          click("Sign in");
        });
    for (int i = 0; i < 120; i++) {
      boolean[] ready = {false};
      fx(() -> ready[0] = button("Open course").isPresent());
      if (ready[0]) return;
      Thread.sleep(100);
    }
    throw new AssertionError("Login timed out");
  }

  static void shot(String name) {
    if (output == null) return;
    var img = stage.getScene().snapshot(null);
    var b =
        new BufferedImage((int) img.getWidth(), (int) img.getHeight(), BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < b.getHeight(); y++)
      for (int x = 0; x < b.getWidth(); x++) b.setRGB(x, y, img.getPixelReader().getArgb(x, y));
    try {
      ImageIO.write(b, "png", output.resolve(name + ".png").toFile());
    } catch (Exception ex) {
      throw new RuntimeException(ex);
    }
  }

  static void submit(int... choices) {
    Map<ToggleGroup, List<RadioButton>> byGroup = new LinkedHashMap<>();
    for (RadioButton b : find(".radio-button", RadioButton.class))
      byGroup.computeIfAbsent(b.getToggleGroup(), k -> new ArrayList<>()).add(b);
    if (byGroup.size() != choices.length)
      throw new AssertionError("unexpected number of questions " + byGroup.size());
    int i = 0;
    for (var group : byGroup.values()) group.get(choices[i++]).fire();
    click("Submit quiz");
  }

  public static void main(String[] args) throws Exception {
    if (args.length > 0) output = Path.of(args[0]);
    Path dir = Files.createTempDirectory("conceptpath-fx");
    System.setProperty("conceptpath.db", dir.resolve("fixture.db").toString());
    try (var db = TestAccounts.open(dir.resolve("fixture.db"))) {
      var users = db.load();
      Instructor teacher = (Instructor) users.get(0);
      Student student = (Student) users.get(1);
      Course oop = teacher.getAuthoredCourses().get(0);
      Concept inheritance = oop.findConcept("Inheritance");
      Concept polymorphism = oop.findConcept("Polymorphism");
      ConceptMap personal = student.getPersonalMap(oop);
      ConceptLink prerequisite =
          personal.getLinks().stream()
              .filter(
                  link ->
                      link.prerequisite()
                          && link.source() == inheritance
                          && link.target() == polymorphism)
              .findFirst()
              .orElseThrow();
      personal.removeLink(prerequisite);
      personal.addLink(new ConceptLink(polymorphism, inheritance, "reversed in smoke test", true));
      Course second = teacher.createCourse("Second course");
      Concept topic = new Concept(1, "Second topic");
      teacher.addConcept(second, topic);
      student.enroll(second);
      var quiz =
          teacher.createQuiz(
              second,
              topic,
              "Other course quiz",
              List.of(new Question("One?", new String[] {"Yes", "No"}, 0)));
      student.submitQuiz(quiz, List.of(0));
      db.save(users);
    }
    var note =
        Files.writeString(
            dir.resolve("Week 1.txt"),
            "The class keyword declares a type. In new Student(), new creates an object."
                + " Encapsulation protects private fields.");
    var stub = new OllamaTests.Stub();
    Platform.startup(() -> Platform.setImplicitExit(false));
    try {
      fx(
          () -> {
            stage = new Stage();
            app = new DesktopApp(stub::create);
            System.setProperty("conceptpath.db", dir.resolve("new.db").toString());
            app.start(stage);
            expect("Welcome to ConceptPath");
            shot("welcome");
            for (var field : find(".text-field", TextField.class)) {
              if (field instanceof PasswordField) field.setText("Password321");
              else if (field.getPromptText().contains("Email")) field.setText("new@example.test");
              else field.setText("Instructor");
            }
            click("Create instructor account");
            expect("Welcome back");
            try {
              app.stop();
            } catch (Exception e) {
              throw new AssertionError(e);
            }
            System.setProperty("conceptpath.db", dir.resolve("fixture.db").toString());
            app = new DesktopApp(stub::create);
            app.start(stage);
            shot("signin");
          });
      signIn(true);
      fx(
          () -> {
            click("Open course");
            click("Materials");
            expect("No materials have been added");
            var view = (MaterialsView) stage.getScene().lookup("#materials");
            view.importFile(note);
          });
      for (int i = 0; i < 125; i++) {
        boolean[] done = {false};
        fx(() -> done[0] = button("Read material").isPresent());
        if (done[0]) break;
        Thread.sleep(80);
      }
      fx(
          () -> {
            expect("Week 1.txt");
            shot("materials");
            click("Sign out");
          });
      signIn(false);
      fx(
          () -> {
            click("My results");
            expect("Other course quiz");
            click("Courses");
            click("Open course");
            if (button("Quizzes").isPresent()) throw new AssertionError("student can edit quizzes");
            expect("Not assessed");
            expect("Study Class before Object");
            click("Learning path");
            ((ComboBox<?>) stage.getScene().lookup("#learning-path-goal")).getSelectionModel().select(4);
            click("Build my path");
            expect("Your path to Polymorphism · 3 ordered steps");
            expect("1. Class");
            expect("2. Inheritance");
            expect("3. Polymorphism");
            click("Personal map");
            click("Check my understanding");
            expect("Reversed relationship");
            click("Explain differences with AI");
          });
      mapExplanationReady();
      fx(
          () -> {
            if (!((TextArea) stage.getScene().lookup("#map-analysis-explanation"))
                .getText()
                .contains("Review overriding"))
              throw new AssertionError("AI map explanation missing");
            click("Concept map");
            expect("Prerequisites pending");
            expect("Unassessed");
            shot("start");
          });
      inspectConcept(5);
      fx(
          () -> {
            click("Materials");
            expect("Week 1.txt");
            if (button("Upload material").isPresent() || button("Remove").isPresent())
              throw new AssertionError("Student may edit files");
            click("AI tutor");
            ((TextArea) stage.getScene().lookup("#tutor-input"))
                .setText("Which keyword declares a class?");
            click("Find in materials");
            expect("From your instructor");
            expect("new creates an object");
            shot("search");
            click("Ask locally");
          });
      ready();
      fx(
          () -> {
            expect("AI explanation with course excerpts");
            if (find(".titled-pane", TitledPane.class).stream()
                .noneMatch(n -> n.getText().contains("Week 1.txt")))
              throw new AssertionError("Missing source");
            shot("answer");
            ((TextArea) stage.getScene().lookup("#tutor-input")).setText("Why photosynthesis?");
            click("Ask locally");
          });
      ready();
      fx(
          () -> {
            expect("General AI explanation");
            click("Concept map");
            shot("map");
            click("Practice");
            find(".button", Button.class).stream()
                .filter(b -> b.getText().equals("Start quiz"))
                .toList()
                .get(2)
                .fire();
            submit(1, 0, 0, 1, 0);
            if (find(".label", Label.class).stream()
                .anyMatch(l -> l.getText().contains("Other course quiz")))
              throw new AssertionError("History crossed course boundary");
            System.out.println("UI PASS: Results limited to selected course");
            expect("2/5 correct");
            expect("Study Class before Encapsulation");
            shot("weak");
            click("Start suggested quiz");
            submit(0, 1);
            expect("You reached the 70% target for Class");
            click("My progress");
            expect("100.0%");
            expect("40.0%");
            shot("progress");
            click("My results");
            click("Review with AI");
            expect("Current model  ·  Qwen2.5 1.5B");
            expect("Quick review");
            shot("local");
            click("Ask AI for another explanation");
          });
      ready();
      fx(
          () -> {
            expect("Local example reply");
            click("Generate practice quiz");
          });
      ready();
      fx(
          () -> {
            expect("Practice only");
            click("Check practice answers");
            expect("Answer all three questions first");
            var radios = find(".radio-button", RadioButton.class);
            if (radios.size() != 12) throw new AssertionError("Practice options count");
            radios.get(0).fire();
            radios.get(4).fire();
            radios.get(9).fire();
            click("Check practice answers");
            expect("3/3   •   Mastery unchanged");
            shot("practice");
            ask("TEST_LIMIT");
          });
      ready();
      fx(
          () -> {
            expect("Ollama could not complete this request");
            ask("TEST_SLOW");
            click("Cancel request");
            if (button("Ask locally").orElseThrow().isDisabled())
              throw new AssertionError("cancel left tutor disabled");
            ask("TEST_SLOW");
            click("My progress");
            expect("40.0%");
            click("AI tutor");
            click("Sign out");
          });
      signIn(true);
      fx(
          () -> {
            click("Open course");
            click("Learner results");
            expect("1/2 assessed");
            expect("40.0% average");
            shot("teacher");
            click("Generate AI progress report");
          });
      reportReady();
      fx(
          () -> {
            expect("AI Progress Report");
            expect("AI progress report ready.");
            if (find(".label", Label.class).stream().anyMatch(l -> l.getText().equals("Answer history")))
              throw new AssertionError("Report view should not show student answer history");
            if (!((TextArea) stage.getScene().lookup("#progress-report-text"))
                .getText()
                .contains("Instructor progress report prepared for Sam and Alex."))
              throw new AssertionError("AI report text missing");
            if (!stub.lastRequest().contains("Learner: Sam")
                || !stub.lastRequest().contains("Learner: Alex"))
              throw new AssertionError("Report request omitted an enrolled learner");
            shot("progress-report");
            click("AI tutor");
            expect("Current model  ·  Qwen2.5 1.5B");
            @SuppressWarnings("unchecked")
            ComboBox<Concept> topics = (ComboBox<Concept>) stage.getScene().lookup(".combo-box");
            topics.getSelectionModel().select(2);
            click("Draft quiz");
          });
      ready();
      fx(
          () -> {
            expect("Edit and review quiz questions");
            ((TextField) stage.getScene().lookup("#draft-prompt-1"))
                .setText("Which option did the instructor select?");
            ((TextField) stage.getScene().lookup("#draft-option-1-3"))
                .setText("Instructor-approved answer");
            ((ComboBox<?>) stage.getScene().lookup("#draft-correct-1")).getSelectionModel().select(2);
            ((TextArea) stage.getScene().lookup("#draft-explanation-1"))
                .setText("This explanation was reviewed by the instructor.");
            var publish = button("Publish to course").orElseThrow();
            if (!publish.isDisabled()) throw new AssertionError("must review before publishing");
            find(".check-box", CheckBox.class).get(0).fire();
            if (publish.isDisabled()) throw new AssertionError("cannot publish after review");
            ((TextField) stage.getScene().lookup("#draft-prompt-1"))
                .setText("Instructor-approved: Which option is correct?");
            if (!publish.isDisabled())
              throw new AssertionError("editing should require another review");
            find(".check-box", CheckBox.class).get(0).fire();
            Platform.runLater(
                () -> {
                  for (var w : List.copyOf(javafx.stage.Window.getWindows()))
                    if (w != stage
                        && w.getScene() != null
                        && w.getScene().getRoot() instanceof DialogPane pane)
                      ((Button) pane.lookupButton(ButtonType.OK)).fire();
                });
            click("Publish to course");
            expect("Encapsulation review");
            click("Sign out");
          });
    } finally {
      fx(
          () -> {
            stage.close();
            try {
              app.stop();
            } catch (Exception e) {
              throw new RuntimeException(e);
            }
          });
      stub.close();
      Platform.exit();
      try (var db = TestAccounts.open(dir.resolve("fixture.db"))) {
        var users = db.load();
        Student student = (Student) users.get(1);
        var course = student.getEnrolledCourses().get(0);
        var edited = course.getQuizzes().get(6).getQuestions().get(0);
        if (course.getQuizzes().size() != 7
            || course.getQuizzes().get(6).getQuestions().size() != 3
            || !edited.getPrompt().equals("Instructor-approved: Which option is correct?")
            || !edited.getCorrectAnswer().equals("Instructor-approved answer")
            || student.getAttempts().size() != 3)
          throw new AssertionError("Unexpected edited quiz or attempts");
        System.out.println("UI PASS: Edited quiz survives restart, ungraded practice excluded");
      }
      try (var files = Files.walk(dir)) {
        for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
      }
    }
  }
}
