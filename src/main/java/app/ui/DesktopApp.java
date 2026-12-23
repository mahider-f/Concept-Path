package app.ui;

import app.ai.*;
import app.domain.*;
import app.persistence.PasswordPolicy;
import app.persistence.SqliteStore;
import app.recommendation.Recommendation;
import app.service.*;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Supplier;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.text.Text;
import javafx.stage.Stage;

public final class DesktopApp extends Application {
  private final LearningService learning = new LearningService();
  private final LearningPathService learningPaths = new LearningPathService();
  private final Supplier<StudyAssistant> assistantFactory;
  private StudyAssistant assistant;
  private TutorView tutor;
  private Concept tutorTopic;
  private StudyAssistant.Mistake missed;
  private Concept pathGoal;
  private Course pathCourse;

  public DesktopApp() {
    this(OllamaAssistant::new);
  }

  DesktopApp(Supplier<StudyAssistant> factory) {
    assistantFactory = factory;
  }

  private void closeTutor() {
    if (tutor != null) tutor.stop();
    tutor = null;
  }

  private Stage stage;
  private SqliteStore store;
  private List<User> users;
  private User user;
  private BorderPane root;
  private Course course;
  private String section = "Courses";
  private VBox body;
  private Label status;

  public static void main(String[] args) {
    launch(args);
  }

  @Override
  public void start(Stage stage) {
    this.stage = stage;
    stage.setTitle("ConceptPath");
    stage.setMinWidth(850);
    stage.setMinHeight(600);
    try {
      store = new SqliteStore(Path.of(System.getProperty("conceptpath.db", "data/conceptpath.db")));
      users = store.load();
      login();
    } catch (Exception e) {
      error("Cannot open ConceptPath", e);
      stage.close();
    }
  }

  @Override
  public void stop() throws Exception {
    closeTutor();
    assistant = null;
    if (store != null) store.close();
  }

  private void show(Node node) {
    Scene scene = new Scene(new StackPane(node), 1060, 720);
    scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
    stage.setScene(scene);
    stage.show();
  }

  static Label label(String text, String css) {
    Label l = new Label(text);
    l.getStyleClass().add(css);
    l.setWrapText(true);
    return l;
  }

  static Button button(String title, Runnable action) {
    Button b = new Button(title);
    b.setOnAction(e -> action.run());
    return b;
  }

  static VBox column(Node... items) {
    VBox box = new VBox(12, items);
    return box;
  }

  static HBox row(Node... items) {
    HBox box = new HBox(8, items);
    box.setAlignment(Pos.CENTER_LEFT);
    return box;
  }

  private static void error(String title, Throwable e) {
    Alert a = new Alert(Alert.AlertType.ERROR);
    a.setTitle(title);
    a.setHeaderText(title);
    String reason =
        "Please try again. If the problem continues, close any other open copy of ConceptPath and"
            + " check that this folder is writable.";
    if (e instanceof NumberFormatException) reason = "Enter a whole number for the correct answer.";
    else if (e instanceof IllegalArgumentException
        || e instanceof app.persistence.LoginThrottle.LockedOutException
        || e instanceof SecurityException) reason = e.getMessage();
    a.setContentText(reason);
    a.showAndWait();
  }

  private static void info(String title, String message) {
    Alert a = new Alert(Alert.AlertType.INFORMATION);
    a.setTitle(title);
    a.setHeaderText(title);
    a.setContentText(message);
    a.showAndWait();
  }

  static boolean confirm(String message) {
    Alert a = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL);
    return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
  }

  private void setup() {
    TextField name = new TextField(), mail = new TextField();
    name.setPromptText("Full name");
    mail.setPromptText("Email address");
    PasswordField password = new PasswordField(), again = new PasswordField();
    password.setPromptText("Password (10 or more characters)");
    again.setPromptText("Repeat password");
    CheckBox include = new CheckBox("Include the OOP Fundamentals course");
    include.setSelected(true);
    Label issue = label("", "incorrect");
    issue.managedProperty().bind(issue.textProperty().isNotEmpty());
    Button create =
        button(
            "Create instructor account",
            () -> {
              if (!password.getText().equals(again.getText())) {
                issue.setText("The passwords do not match.");
                return;
              }
              char[] secret = password.getText().toCharArray();
              try {
                store.initialize(
                    users, name.getText(), mail.getText(), secret, include.isSelected());
                password.clear();
                again.clear();
                login();
              } catch (IllegalArgumentException e) {
                issue.setText(e.getMessage());
              } catch (Exception e) {
                error("Could not create your account", e);
              } finally {
                Arrays.fill(secret, '\0');
              }
            });
    create.setDefaultButton(true);
    create.setMaxWidth(Double.MAX_VALUE);
    create.getStyleClass().add("primary");
    showForm(
        column(
            label("CONCEPTPATH", "eyebrow"),
            label("Welcome to ConceptPath", "heading"),
            label(
                "Set up the instructor account for this computer. Students can create their own"
                    + " accounts after setup.",
                "muted"),
            name,
            mail,
            password,
            again,
            include,
            issue,
            create));
  }

  private void login() {
    closeTutor();
    assistant = null;
    pathGoal = null;
    pathCourse = null;
    tutorTopic = null;
    missed = null;
    body = null;
    root = null;
    status = null;
    user = null;
    course = null;
    section = "Courses";
    if (users.isEmpty()) {
      setup();
      return;
    }
    TextField email = new TextField();
    email.setPromptText("Email address");
    PasswordField password = new PasswordField();
    password.setPromptText("Password");
    Button enter = new Button("Sign in");
    Button register = button("Create student account", this::signUp);
    register.disableProperty().bind(enter.disableProperty());
    enter.setOnAction(
        click -> {
          String mail = email.getText();
          char[] pw = password.getText().toCharArray();
          password.clear();
          enter.setDisable(true);
          Task<User> task =
              new Task<>() {
                @Override
                protected User call() throws Exception {
                  try {
                    return store.authenticate(users, mail, pw);
                  } finally {
                    Arrays.fill(pw, '\0');
                  }
                }
              };
          task.setOnSucceeded(
              done -> {
                enter.setDisable(false);
                User found = task.getValue();
                if (found == null) {
                  info("Sign in failed", "Incorrect email or password.");
                  return;
                }
                user = found;
                dashboard();
              });
          task.setOnFailed(
              done -> {
                enter.setDisable(false);
                error("Sign in failed", task.getException());
              });
          Thread worker = new Thread(task, "sign-in");
          worker.setDaemon(true);
          worker.start();
        });
    enter.setDefaultButton(true);
    enter.getStyleClass().add("primary");
    enter.setMaxWidth(Double.MAX_VALUE);
    register.setMaxWidth(Double.MAX_VALUE);
    showForm(
        column(
            label("CONCEPTPATH", "eyebrow"),
            label("Welcome back", "heading"),
            label("Sign in to continue to your courses.", "muted"),
            email,
            password,
            enter,
            register));
  }

  private void showForm(VBox form) {
    form.getStyleClass().add("panel");
    form.setPadding(new Insets(32));
    form.setMaxWidth(470);
    form.setMaxHeight(Region.USE_PREF_SIZE);
    StackPane pane = new StackPane(form);
    pane.getStyleClass().add("login");
    show(pane);
  }

  private void signUp() {
    Dialog<ButtonType> d = new Dialog<>();
    d.setTitle("Create student account");
    d.setHeaderText("Create your student account");
    TextField name = field("");
    name.setPromptText("Full name");
    TextField mail = field("");
    mail.setPromptText("Email address");
    PasswordField pw = new PasswordField();
    pw.setPromptText("Password (" + PasswordPolicy.MIN_LENGTH + "+ characters)");
    PasswordField again = new PasswordField();
    again.setPromptText("Repeat password");
    d.getDialogPane().setContent(column(name, mail, pw, again));
    d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

    d.getDialogPane()
        .lookupButton(ButtonType.OK)
        .addEventFilter(
            ActionEvent.ACTION,
            ev -> {
              try {
                if (!pw.getText().equals(again.getText()))
                  throw new IllegalArgumentException("The two passwords do not match");
                store.register(
                    users,
                    name.getText(),
                    mail.getText(),
                    Role.STUDENT,
                    pw.getText().toCharArray());
              } catch (IllegalArgumentException ex) {
                ev.consume();
                info("Cannot create account", ex.getMessage());
              } catch (Exception ex) {
                ev.consume();
                error("Cannot create account", ex);
              }
            });
    if (d.showAndWait().filter(b -> b == ButtonType.OK).isPresent())
      info("Account created", "You can now sign in with " + mail.getText().trim() + ".");
  }

  private void changePassword() {
    Dialog<ButtonType> d = new Dialog<>();
    d.setTitle("Change password");
    d.setHeaderText("Change password for " + user.getEmail());
    PasswordField current = new PasswordField();
    current.setPromptText("Current password");
    PasswordField next = new PasswordField();
    next.setPromptText("New password (" + PasswordPolicy.MIN_LENGTH + "+ characters)");
    PasswordField again = new PasswordField();
    again.setPromptText("Repeat new password");
    d.getDialogPane().setContent(column(current, next, again));
    d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    d.getDialogPane()
        .lookupButton(ButtonType.OK)
        .addEventFilter(
            ActionEvent.ACTION,
            ev -> {
              try {
                if (!next.getText().equals(again.getText()))
                  throw new IllegalArgumentException("The two new passwords do not match");
                if (!store.changePassword(
                    user, current.getText().toCharArray(), next.getText().toCharArray())) {
                  ev.consume();
                  info("Password not changed", "The current password is incorrect.");
                }
              } catch (IllegalArgumentException ex) {
                ev.consume();
                info("Password not changed", ex.getMessage());
              } catch (Exception ex) {
                ev.consume();
                error("Password not changed", ex);
              }
            });
    if (d.showAndWait().filter(b -> b == ButtonType.OK).isPresent())
      status.setText("Password changed");
  }

  private void dashboard() {
    root = new BorderPane();
    root.getStyleClass().add("workspace");
    Label brand = label("ConceptPath", "brand");
    Label identity =
        label(
            user.getName() + "  ·  " + (user instanceof Instructor ? "Instructor" : "Student"),
            "identity");
    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox header =
        row(
            brand,
            spacer,
            identity,
            button("Change password", this::changePassword),
            button("Sign out", this::login));
    header.getStyleClass().add("topbar");
    header.setPadding(new Insets(16));
    root.setTop(header);
    VBox nav = column(label("WORKSPACE", "eyebrow"));
    nav.getStyleClass().add("sidebar");
    nav.setPadding(new Insets(18));
    nav.setPrefWidth(200);
    String[] sections =
        user instanceof Instructor
            ? new String[] {
              "Courses", "Materials", "Concept map", "Quizzes", "AI tutor", "Learner results"
            }
            : new String[] {
              "Courses",
              "My progress",
              "Learning path",
              "Materials",
              "Concept map",
              "Personal map",
              "Practice",
              "AI tutor",
              "My results"
            };
    for (String s : sections) {
      Button b =
          button(
              s,
              () -> {
                section = s;
                refresh();
              });
      b.setMaxWidth(Double.MAX_VALUE);
      nav.getChildren().add(b);
    }
    root.setLeft(nav);
    status = label("", "muted");
    status.managedProperty().bind(status.textProperty().isNotEmpty());
    status.setPadding(new Insets(8, 16, 8, 16));
    root.setBottom(status);
    show(root);
    refresh();
  }

  private void refresh() {
    closeTutor();
    status.setText(
        section.equals("AI tutor")
            ? "Leaving this page clears your chat and unpublished drafts."
            : "");
    for (Node n : ((VBox) root.getLeft()).getChildren())
      if (n instanceof Button b) {
        b.getStyleClass().remove("active");
        if (section.equals(b.getText())) b.getStyleClass().add("active");
      }
    body = column();
    body.setPadding(new Insets(24));
    body.getChildren().add(label(section, "heading"));
    if (course != null) body.getChildren().add(label(course.getTitle(), "muted"));
    if (section.equals("Courses")) courses();
    else if (course == null && !section.equals("My results"))
      body.getChildren().add(label("Open a course from Courses first.", "muted"));
    else
      switch (section) {
        case "Materials" ->
            body.getChildren().add(new MaterialsView(store.materials(), course, user));
        case "My progress" -> progress();
        case "Learning path" -> learningPath();
        case "Concept map" -> map(false);
        case "Personal map" -> map(true);
        case "Quizzes" -> quizManagement();
        case "Practice" -> practice();
        case "AI tutor" -> tutor();
        case "Learner results" -> results(true);
        case "My results" -> results(false);
        default -> {}
      }
    ScrollPane scroll = new ScrollPane(body);
    scroll.setFitToWidth(true);
    root.setCenter(scroll);
  }

  private List<Course> allCourses() {
    List<Course> list = new ArrayList<>();
    for (User u : users) if (u instanceof Instructor i) list.addAll(i.getAuthoredCourses());
    return list;
  }

  private void courses() {
    if (user instanceof Instructor teacher) {
      body.getChildren()
          .add(
              button(
                  "+ Create course",
                  () ->
                      text("New course", "Course title", "")
                          .ifPresent(
                              t ->
                                  change(
                                      () -> {
                                        course = teacher.createCourse(t);
                                        section = "Concept map";
                                      }))));
      for (Course c : teacher.getAuthoredCourses()) courseCard(c, true);
    } else {
      Student s = (Student) user;
      if (allCourses().isEmpty())
        body.getChildren().add(label("Your instructor hasn’t added any courses yet.", "muted"));
      for (Course c : allCourses()) courseCard(c, s.getEnrolledCourses().contains(c));
    }
  }

  private void courseCard(Course c, boolean enrolled) {
    Button b =
        button(
            enrolled ? "Open course" : "Enroll",
            () -> {
              if (!enrolled) {
                change(
                    () -> {
                      ((Student) user).enroll(c);
                      course = c;
                      section = user instanceof Student ? "My progress" : "Concept map";
                    });
              } else {
                course = c;
                section = user instanceof Student ? "My progress" : "Concept map";
                refresh();
              }
            });
    VBox card =
        column(
            label(c.getTitle(), "subheading"),
            label(
                c.getInstructor().getName()
                    + "  •  "
                    + c.getConcepts().size()
                    + " concepts  •  "
                    + c.getQuizzes().size()
                    + " quizzes",
                "muted"),
            b);
    card.getStyleClass().add("panel");
    body.getChildren().add(card);
  }

  private void change(Runnable action) {
    try {
      action.run();
    } catch (RuntimeException e) {
      error("Could not complete this action", e);
      return;
    }
    try {
      store.save(users);
    } catch (Exception e) {
      error("Could not save changes", e);
      try {
        users = store.load();
        login();
      } catch (Exception fatal) {
        error("Cannot restore saved state", fatal);
        stage.close();
      }
      return;
    }
    refresh();
    status.setText("Changes saved");
  }

  private static Optional<String> text(String title, String prompt, String initial) {
    TextInputDialog d = new TextInputDialog(initial);
    d.setTitle(title);
    d.setHeaderText(prompt);
    return d.showAndWait();
  }

  private static <T> Optional<T> choose(String title, List<T> values) {
    if (values.isEmpty()) {
      info(title, "No items available.");
      return Optional.empty();
    }
    ChoiceDialog<T> d = new ChoiceDialog<>(values.get(0), values);
    d.setTitle(title);
    d.setHeaderText(title);
    return d.showAndWait();
  }

  private static TextField field(String value) {
    return new TextField(value);
  }

  private static GridPane form() {
    GridPane g = new GridPane();
    g.setHgap(12);
    g.setVgap(10);
    g.setPadding(new Insets(16));
    return g;
  }

  private static void fieldRow(GridPane g, int index, String title, Node field) {
    g.add(new Label(title), 0, index);
    g.add(field, 1, index);
  }

  private static boolean dialog(String title, GridPane content) {
    Dialog<ButtonType> d = new Dialog<>();
    d.setTitle(title);
    d.setHeaderText(title);
    d.getDialogPane().setContent(content);
    d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    return d.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
  }

  private void map(boolean personal) {
    if (personal && !((Student) user).hasPersonalMap(course)) {
      body.getChildren()
          .add(
              button(
                  "Create personal map",
                  () -> change(() -> ((Student) user).getPersonalMap(course))));
      return;
    }
    ConceptMap own = personal ? ((Student) user).getPersonalMap(course) : null;
    List<Concept> nodes = personal ? own.getConcepts() : course.getConcepts();
    List<ConceptLink> links = personal ? own.getLinks() : course.getLinks();
    if (user instanceof Instructor teacher) {
      body.getChildren()
          .add(
              row(
                  button("+ Concept", () -> editConcept(teacher, null)),
                  button(
                      "Edit concept",
                      () ->
                          choose("Select concept", nodes).ifPresent(c -> editConcept(teacher, c))),
                  button(
                      "Remove concept",
                      () ->
                          choose("Remove concept", nodes)
                              .ifPresent(
                                  c -> {
                                    if (confirm("Remove " + c + "?"))
                                      change(() -> teacher.removeConcept(course, c));
                                  }))));
    }
    if (personal || user instanceof Instructor) {
      body.getChildren()
          .add(
              row(
                  button("+ Relationship", () -> editLink(own, nodes, null)),
                  button(
                      "Edit relationship",
                      () ->
                          choose("Select relationship", links)
                              .ifPresent(l -> editLink(own, nodes, l))),
                  button(
                      "Remove relationship",
                      () ->
                          choose("Remove relationship", links)
                              .ifPresent(
                                  l ->
                                      change(
                                          () -> {
                                            if (personal) own.removeLink(l);
                                            else ((Instructor) user).removeLink(course, l);
                                          })))));
    }
    VBox analysis = personal ? column() : null;
    if (personal)
      body.getChildren()
          .add(
              row(
                  button(
                      "Reset from instructor map",
                      () -> {
                        if (confirm("Replace your personal relationships?"))
                          change(() -> ((Student) user).resetPersonalMap(course));
                      }),
                  button(
                      "Check my understanding",
                      () -> showPersonalMapAnalysis(own, analysis))));
    if (personal) body.getChildren().add(analysis);
    body.getChildren()
        .add(
            label(
                "Solid blue lines show prerequisites. Dashed gray lines show other"
                    + " relationships.",
                "muted"));
    if (personal || user instanceof Instructor)
      body.getChildren()
          .add(
              label(
                  "Drag a concept to rearrange your map. Click a node for mastery and study actions.",
                  "muted"));
    if (user instanceof Student) body.getChildren().add(masteryLegend());
    body.getChildren().add(graph(nodes, links, own));
    if (nodes.isEmpty()) body.getChildren().add(label("No concepts yet.", "muted"));
    for (Concept c : nodes) {
      VBox card = column(label(c.getTitle(), "subheading"), label(c.getDescription(), "muted"));
      if (user instanceof Student) {
        Button details = button("Concept details", () -> showConceptDetails(c));
        details.setId("concept-details-" + c.getId());
        card.getChildren().addAll(details, practiceAction(c));
      }
      card.getStyleClass().add("panel");
      body.getChildren().add(card);
    }
    for (ConceptLink l : links) body.getChildren().add(label(l.toString(), "muted"));
  }

  private HBox masteryLegend() {
    return row(
        label("Green · mastered ≥70%", "map-legend mastery-mastered"),
        label("Yellow · developing", "map-legend mastery-developing"),
        label("Red · below 50%", "map-legend mastery-needs-improvement"),
        label("Blue · unassessed", "map-legend mastery-unassessed"),
        label("Gray · prerequisites pending", "map-legend mastery-pending"));
  }

  private void showPersonalMapAnalysis(ConceptMap personalMap, VBox panel) {
    PersonalMapAnalysis.Result result =
        new PersonalMapAnalysis().compare(course.getLinks(), personalMap.getLinks());
    panel.getChildren().clear();
    panel.getStyleClass().setAll("panel");
    if (result.aligned()) {
      panel.getChildren()
          .add(
              label(
                  "Your prerequisite relationships match the instructor’s map. Other descriptive"
                      + " connections are not part of this comparison.",
                  "correct"));
      return;
    }

    StringBuilder comparison = new StringBuilder();
    panel.getChildren().add(label("Map differences to review", "subheading"));
    for (PersonalMapAnalysis.Finding finding : result.findings()) {
      String details =
          switch (finding.kind()) {
            case MISSING_PREREQUISITE ->
                "Missing prerequisite: "
                    + finding.source()
                    + " should come before "
                    + finding.target()
                    + ".";
            case REVERSED_PREREQUISITE ->
                "Reversed relationship: your map puts "
                    + finding.target()
                    + " before "
                    + finding.source()
                    + ", while the instructor’s map puts "
                    + finding.source()
                    + " before "
                    + finding.target()
                    + ".";
            case ADDITIONAL_PREREQUISITE ->
                "Additional relationship to review: "
                    + finding.source()
                    + " before "
                    + finding.target()
                    + ". This connection is not in the instructor’s prerequisite map; it may be a"
                    + " valid alternative interpretation.";
          };
      panel.getChildren().add(label(details, "summary"));
      comparison
          .append(details)
          .append("\nConcept context: ")
          .append(finding.source().getTitle())
          .append(" — ")
          .append(finding.source().getDescription())
          .append("; ")
          .append(finding.target().getTitle())
          .append(" — ")
          .append(finding.target().getDescription())
          .append('\n');
    }

    Label status = label("", "muted");
    status.setId("map-analysis-status");
    TextArea explanation = new TextArea();
    explanation.setId("map-analysis-explanation");
    explanation.setEditable(false);
    explanation.setWrapText(true);
    explanation.setPrefRowCount(5);
    explanation.setVisible(false);
    explanation.managedProperty().bind(explanation.visibleProperty());
    Button explain = button("Explain differences with AI", () -> {});
    explain.setOnAction(
        action -> {
              explain.setDisable(true);
              status.setText("Preparing an explanation locally…");
              String details = comparison.toString();
              Task<String> task =
                  new Task<>() {
                    @Override
                    protected String call() throws Exception {
                      return assistantFactory.get().explainMapDifferences(course.getTitle(), details);
                    }
                  };
              task.setOnSucceeded(
                  event -> {
                    explanation.setText(task.getValue());
                    explanation.setVisible(true);
                    status.setText("Explanation ready.");
                    explain.setDisable(false);
                  });
              task.setOnFailed(
                  event -> {
                    Throwable error = task.getException();
                    status.setText(
                        error instanceof StudyAssistant.Failure
                            ? error.getMessage()
                            : "Could not prepare the explanation. Check that Ollama is running.");
                    explain.setDisable(false);
                  });
              Thread worker = new Thread(task, "map-difference-explanation");
              worker.setDaemon(true);
              worker.start();
            });
    panel.getChildren().addAll(explain, status, explanation);
  }

  private void showConceptDetails(Concept concept) {
    if (!(user instanceof Student learner)) return;
    MasteryRecord record = learning.progress(learner, course).get(concept);
    String masteryText =
        record.attempts() == 0 ? record.status() : record.status() + " · " + record.evidence();
    VBox details =
        column(
            label(concept.getDescription(), "answer"),
            label("Current mastery", "eyebrow"),
            label(masteryText, "summary"));
    details.setPrefWidth(590);

    details.getChildren().add(label("Related study materials", "subheading"));
    try {
      List<String> sources =
          store.materials().find(learner, course, concept.getTitle(), concept.getTitle()).stream()
              .map(p -> p.source())
              .distinct()
              .toList();
      if (sources.isEmpty()) details.getChildren().add(label("No matching passages found.", "muted"));
      else sources.forEach(source -> details.getChildren().add(label(source, "muted")));
    } catch (java.sql.SQLException e) {
      details.getChildren().add(label("Course materials could not be loaded.", "muted"));
    }

    details.getChildren().add(label("Previous mistakes", "subheading"));
    List<String> mistakes = new ArrayList<>();
    learner.getAttempts().stream()
        .filter(a -> a.getQuiz().getCourse() == course && a.getQuiz().getConcept() == concept)
        .sorted(Comparator.comparing(QuizAttempt::getSubmittedAt).reversed())
        .forEach(
            attempt -> {
              for (QuizAttempt.AnswerFeedback feedback : attempt.getFeedback())
                if (!feedback.isCorrect() && mistakes.size() < 3)
                  mistakes.add(
                      feedback.getPrompt()
                          + "\nYour answer: "
                          + feedback.getSelectedAnswer()
                          + " · Expected: "
                          + feedback.getCorrectAnswer());
            });
    if (mistakes.isEmpty()) details.getChildren().add(label("No recorded mistakes on this topic.", "muted"));
    else mistakes.forEach(mistake -> details.getChildren().add(label(mistake, "incorrect")));

    Recommendation next = learning.recommend(learner, course);
    details.getChildren()
        .addAll(
            label("Recommended next action", "subheading"),
            label(next.title() + " · " + next.reason(), "muted"));
    Dialog<Void> dialog = new Dialog<>();
    dialog.setTitle("Concept details");
    dialog.setHeaderText(concept.getTitle());
    dialog.initOwner(stage);
    dialog.setResizable(true);
    dialog.getDialogPane().setContent(details);
    dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
    List<Quiz> quizzes =
        course.getQuizzes().stream().filter(q -> q.getConcept() == concept).toList();
    Button practice =
        button(
            "Practice this concept",
            () -> {
              dialog.close();
              if (quizzes.size() == 1) takeQuiz(quizzes.get(0));
              else choose("Select a quiz", quizzes).ifPresent(this::takeQuiz);
            });
    practice.setDisable(quizzes.isEmpty());
    details
        .getChildren()
        .addAll(
            row(
                practice,
                button(
                    "Ask AI about this concept",
                    () -> {
                      dialog.close();
                      openTutor(concept, null);
                    })));
    dialog.showAndWait();
  }

  private Map<Concept, double[]> defaultPositions(List<Concept> nodes, List<ConceptLink> links) {
    Map<Concept, Integer> depth = new LinkedHashMap<>();
    for (Concept c : nodes) depth.put(c, 0);
    for (int i = 0; i < nodes.size(); i++) {
      boolean changed = false;
      for (ConceptLink link : links)
        if (link.prerequisite() && depth.get(link.target()) <= depth.get(link.source())) {
          depth.put(link.target(), 1 + depth.get(link.source()));
          changed = true;
        }
      if (!changed) break;
    }

    Set<Concept> connected = new HashSet<>();
    for (var edge : links)
      if (edge.prerequisite()) {
        connected.add(edge.source());
        connected.add(edge.target());
      }
    for (var edge : links)
      if (!edge.prerequisite() && !connected.contains(edge.source()))
        depth.put(edge.source(), depth.get(edge.target()));
    Map<Integer, List<Concept>> levels = new TreeMap<>();
    for (Concept c : nodes) levels.computeIfAbsent(depth.get(c), k -> new ArrayList<>()).add(c);
    Map<Concept, double[]> positions = new HashMap<>();
    int row = 0;
    for (var level : levels.values()) {
      level.sort(Comparator.comparing(connected::contains));
      for (int i = 0; i < level.size(); i++) {
        int width = Math.min(3, level.size() - (i / 3) * 3);
        positions.put(
            level.get(i),
            new double[] {335 + (i % 3 - (width - 1) * 0.5) * 220, 55 + (row + i / 3) * 125});
      }
      row += (level.size() + 2) / 3;
    }
    return positions;
  }

  private Node graph(List<Concept> nodes, List<ConceptLink> links, ConceptMap own) {
    Pane pane = new Pane();
    pane.getStyleClass().add("graph");
    boolean learnerMap = user instanceof Student;
    double nodeHalfWidth = learnerMap ? 88 : 76, nodeHalfHeight = learnerMap ? 30 : 23;
    Map<Concept, MasteryRecord> learnerProgress =
        user instanceof Student student ? learning.progress(student, course) : Map.of();
    int cols = 3;
    double w = 220, h = 125;
    pane.setMinSize(cols * w + 24, Math.max(180, ((nodes.size() + cols - 1) / cols) * h + 40));
    var defaults = defaultPositions(nodes, links);
    Map<Concept, double[]> centers = new IdentityHashMap<>();
    double maxX = cols * w + 24, maxY = Math.max(180, ((nodes.size() + cols - 1) / cols) * h + 40);
    for (int i = 0; i < nodes.size(); i++) {
      Concept c = nodes.get(i);
      double[] saved = own == null ? course.getPosition(c) : own.getPosition(c);
      double[] p = saved == null ? defaults.get(c) : saved;
      centers.put(c, p);
      maxX = Math.max(maxX, p[0] + 100);
      maxY = Math.max(maxY, p[1] + 55);
    }
    pane.setMinSize(maxX, maxY);
    for (ConceptLink l : links) {
      double[] a = centers.get(l.source()), b = centers.get(l.target());
      if (a == null || b == null) continue;
      Color color = l.prerequisite() ? Color.web("#3558b6") : Color.web("#738096");
      if (l.source() == l.target()) {
        javafx.scene.shape.Arc loop = new javafx.scene.shape.Arc(a[0], a[1] - 26, 36, 26, 0, 300);
        loop.setFill(Color.TRANSPARENT);
        loop.setStroke(color);
        loop.getStrokeDashArray().addAll(5.0, 4.0);
        pane.getChildren().add(loop);
        Text t = new Text(a[0] + 38, a[1] - 32, l.phrase());
        t.setFill(color);
        pane.getChildren().add(t);
        continue;
      }
      double dx = b[0] - a[0], dy = b[1] - a[1], distance = Math.hypot(dx, dy);
      if (distance < 1) continue;
      double ux = dx / distance, uy = dy / distance;
      double margin =
          Math.min(
              Math.abs(ux) < .0001 ? 1e9 : nodeHalfWidth / Math.abs(ux),
              Math.abs(uy) < .0001 ? 1e9 : nodeHalfHeight / Math.abs(uy));
      double x1 = a[0] + ux * margin,
          y1 = a[1] + uy * margin,
          x2 = b[0] - ux * margin,
          y2 = b[1] - uy * margin;
      Line line = new Line(x1, y1, x2, y2);
      line.setStroke(color);
      line.setStrokeWidth(1.8);
      if (!l.prerequisite()) line.getStrokeDashArray().addAll(6.0, 5.0);
      Polygon arrow =
          new Polygon(
              x2,
              y2,
              x2 - 10 * ux + 4 * uy,
              y2 - 10 * uy - 4 * ux,
              x2 - 10 * ux - 4 * uy,
              y2 - 10 * uy + 4 * ux);
      arrow.setFill(color);
      Label caption = new Label(l.phrase());
      caption.setStyle("-fx-font-size: 10px; -fx-background-color: white; -fx-padding: 1 3;");
      caption.setTextFill(color);
      caption.setMaxWidth(110);
      caption.setTooltip(new Tooltip(l.phrase()));
      caption.layoutXProperty().bind(caption.widthProperty().multiply(-.5).add((x1 + x2) / 2));
      caption.setLayoutY((y1 + y2) / 2 - (Math.abs(dy) < 10 ? 21 : 9));
      pane.getChildren().addAll(line, arrow, caption);
    }
    for (Concept c : nodes) {
      double[] p = centers.get(c);
      Label node = label(c.getTitle(), "concept-node");
      node.setAlignment(Pos.CENTER);
      node.setPrefSize(learnerMap ? 176 : 152, learnerMap ? 60 : 46);
      node.setLayoutX(p[0] - nodeHalfWidth);
      node.setLayoutY(p[1] - nodeHalfHeight);
      if (learnerMap) {
        MasteryRecord record = learnerProgress.get(c);
        String state;
        String style;
        if (record.mastered()) {
          state = String.format(Locale.ROOT, "Mastered · %.1f%%", record.mastery().orElseThrow() * 100);
          style = "mastery-mastered";
        } else if (record.attempts() == 0
            && course.getLinks().stream()
                .anyMatch(
                    link ->
                        link.prerequisite()
                            && link.target() == c
                            && !learnerProgress.get(link.source()).mastered())) {
          state = "Prerequisites pending";
          style = "mastery-pending";
        } else if (record.attempts() == 0) {
          state = "Unassessed";
          style = "mastery-unassessed";
        } else {
          double percent = record.mastery().orElseThrow() * 100;
          state = String.format(Locale.ROOT, "%s · %.1f%%", percent < 50 ? "Needs practice" : "Developing", percent);
          style = percent < 50 ? "mastery-needs-improvement" : "mastery-developing";
        }
        node.setText(c.getTitle() + "\n" + state);
        node.getStyleClass().add(style);
        node.setTooltip(new Tooltip(c.getTitle() + "\n" + state + "\nClick for study options."));
      }
      pane.getChildren().add(node);
      boolean editable = own != null || user instanceof Instructor;
      double[] start = new double[2];
      boolean[] moved = {false};
      node.setOnMousePressed(
          e -> {
            start[0] = e.getSceneX();
            start[1] = e.getSceneY();
            moved[0] = false;
          });
      node.setOnMouseDragged(
          e -> {
            if (!editable) return;
            double dx = e.getSceneX() - start[0], dy = e.getSceneY() - start[1];
            if (Math.hypot(dx, dy) > 3) moved[0] = true;
            if (moved[0]) {
              node.setLayoutX(Math.max(0, p[0] - nodeHalfWidth + dx));
              node.setLayoutY(Math.max(0, p[1] - nodeHalfHeight + dy));
            }
          });
      node.setOnMouseReleased(
          e -> {
            if (editable && moved[0]) {
              double x = Math.min(10000, node.getLayoutX() + nodeHalfWidth),
                  y = Math.min(10000, node.getLayoutY() + nodeHalfHeight);
              change(
                  () -> {
                    if (own != null) own.setPosition(c, x, y);
                    else ((Instructor) user).setConceptPosition(course, c, x, y);
                  });
            } else if (user instanceof Student) showConceptDetails(c);
            else info(c.getTitle(), c.getDescription());
          });
    }
    ScrollPane scroll = new ScrollPane(pane);
    scroll.setFitToWidth(true);
    scroll.setPrefViewportHeight(Math.min(420, maxY + 4));
    return scroll;
  }

  private void editConcept(Instructor teacher, Concept existing) {

    TextField title = field(existing == null ? "" : existing.getTitle());
    TextArea description = new TextArea(existing == null ? "" : existing.getDescription());
    description.setPrefRowCount(3);
    GridPane g = form();

    fieldRow(g, 1, "Title", title);
    fieldRow(g, 2, "Description", description);
    if (dialog(existing == null ? "Add concept" : "Edit concept", g))
      change(
          () -> {
            if (existing == null)
              teacher.addConcept(
                  course,
                  new Concept(
                      course.getConcepts().stream().mapToLong(Concept::getId).max().orElse(0L) + 1,
                      title.getText(),
                      description.getText()));
            else teacher.updateConcept(course, existing, title.getText(), description.getText());
          });
  }

  private void editLink(ConceptMap own, List<Concept> nodes, ConceptLink existing) {
    if (nodes.isEmpty()) {
      info("Relationship", "Create concepts first.");
      return;
    }
    ComboBox<Concept> source = new ComboBox<>(), target = new ComboBox<>();
    source.getItems().addAll(nodes);
    target.getItems().addAll(nodes);
    source.setValue(existing == null ? nodes.get(0) : existing.source());
    target.setValue(existing == null ? nodes.get(nodes.size() - 1) : existing.target());
    TextField phrase = field(existing == null ? "" : existing.phrase());
    CheckBox prerequisite = new CheckBox("Prerequisite");
    prerequisite.setSelected(existing != null && existing.prerequisite());
    GridPane g = form();
    fieldRow(g, 0, "Source", source);
    fieldRow(g, 1, "Target", target);
    fieldRow(g, 2, "Link phrase", phrase);
    fieldRow(g, 3, "Type", prerequisite);
    if (dialog("Relationship", g))
      change(
          () -> {
            ConceptLink l =
                new ConceptLink(
                    source.getValue(),
                    target.getValue(),
                    phrase.getText(),
                    prerequisite.isSelected());
            if (own != null) {
              if (existing == null) own.addLink(l);
              else own.replaceLink(existing, l);
            } else {
              Instructor t = (Instructor) user;
              if (existing == null) t.addLink(course, l);
              else t.replaceLink(course, existing, l);
            }
          });
  }

  private Optional<Question> question(Question current) {
    TextArea prompt = new TextArea(current == null ? "" : current.getPrompt());
    prompt.setPrefRowCount(2);
    TextArea options = new TextArea(current == null ? "" : String.join("\n", current.getOptions()));
    options.setPromptText("One option per line");
    options.setPrefRowCount(5);
    TextField correct =
        field(current == null ? "1" : Integer.toString(current.getCorrectOption() + 1));
    GridPane g = form();
    fieldRow(g, 0, "Question", prompt);
    fieldRow(g, 1, "Options (one per line)", options);
    fieldRow(g, 2, "Correct answer number", correct);
    if (!dialog("Question editor", g)) return Optional.empty();
    try {
      return Optional.of(
          new Question(
              prompt.getText(),
              options.getText().split("\\R", -1),
              Integer.parseInt(correct.getText().trim()) - 1));
    } catch (RuntimeException e) {
      error("Invalid question", e);
      return Optional.empty();
    }
  }

  private void quizManagement() {
    Instructor t = (Instructor) user;
    body.getChildren()
        .add(
            button(
                "+ Create quiz",
                () ->
                    choose("Choose concept", course.getConcepts())
                        .ifPresent(
                            c ->
                                text("New quiz", "Quiz title", c.getTitle() + " practice")
                                    .ifPresent(
                                        title ->
                                            question(null)
                                                .ifPresent(
                                                    q ->
                                                        change(
                                                            () ->
                                                                t.createQuiz(
                                                                    course,
                                                                    c,
                                                                    title,
                                                                    List.of(q))))))));
    for (Quiz q : course.getQuizzes()) {
      VBox card =
          column(
              label(q.getTitle(), "subheading"),
              label(
                  q.getConcept().getTitle() + " • " + q.getQuestions().size() + " questions",
                  "muted"));
      card.getStyleClass().add("panel");
      card.getChildren()
          .add(
              row(
                  button(
                      "Add question",
                      () ->
                          question(null)
                              .ifPresent(newQ -> change(() -> t.addQuestion(course, q, newQ)))),
                  button(
                      "Archive quiz",
                      () -> {
                        if (confirm("Archive this quiz? Existing results will remain."))
                          change(() -> t.archiveQuiz(course, q));
                      })));
      for (int i = 0; i < q.getQuestions().size(); i++) {
        int index = i;
        Question item = q.getQuestions().get(i);
        Label prompt =
            label(
                (i + 1) + ". " + item.getPrompt() + "\nAnswer: " + item.getCorrectAnswer(),
                "muted");
        HBox r =
            row(
                prompt,
                button(
                    "Edit",
                    () ->
                        question(item)
                            .ifPresent(
                                newQ -> change(() -> t.replaceQuestion(course, q, index, newQ)))),
                button("Remove", () -> change(() -> t.removeQuestion(course, q, index))));
        HBox.setHgrow(prompt, Priority.ALWAYS);
        card.getChildren().add(r);
      }
      body.getChildren().add(card);
    }
    if (!course.getArchivedQuizzes().isEmpty())
      body.getChildren()
          .add(label("Archived quizzes: " + course.getArchivedQuizzes().size(), "muted"));
  }

  private void practice() {
    suggestion();
    for (Quiz q : course.getQuizzes()) {
      VBox card =
          column(
              label(q.getTitle(), "subheading"),
              label(
                  q.getConcept().getTitle() + " • " + q.getQuestions().size() + " questions",
                  "muted"),
              button("Start quiz", () -> takeQuiz(q)));
      card.getStyleClass().add("panel");
      body.getChildren().add(card);
    }
    if (course.getQuizzes().isEmpty()) body.getChildren().add(label("No quiz available.", "muted"));
  }

  private void takeQuiz(Quiz q) {
    String returnSection = section.equals("Learning path") ? "Learning path" : "My results";
    ((ScrollPane) root.getCenter()).setVvalue(0);
    body.getChildren().clear();
    body.getChildren()
        .addAll(
            label(q.getTitle(), "heading"),
            label("Choose one answer for every question.", "muted"));
    List<ToggleGroup> groups = new ArrayList<>();
    int i = 0;
    for (Question question : q.getQuestions()) {
      VBox card = column(label((++i) + ". " + question.getPrompt(), "subheading"));
      card.getStyleClass().add("panel");
      ToggleGroup group = new ToggleGroup();
      groups.add(group);
      int j = 0;
      for (String option : question.getOptions()) {
        RadioButton radio = new RadioButton(option);
        radio.setWrapText(true);
        radio.setToggleGroup(group);
        radio.setUserData(j++);
        card.getChildren().add(radio);
      }
      body.getChildren().add(card);
    }
    body.getChildren()
        .add(
            row(
                button(
                    "Submit quiz",
                    () -> {
                      List<Integer> answers = new ArrayList<>();
                      for (ToggleGroup group : groups) {
                        if (group.getSelectedToggle() == null) {
                          info("Incomplete quiz", "Answer every question before submitting.");
                          return;
                        }
                        answers.add((Integer) group.getSelectedToggle().getUserData());
                      }
                      change(
                          () -> {
                             ((Student) user).submitQuiz(q, answers);
                             section = returnSection;
                          });
                    }),
                button("Cancel", this::refresh)));
  }

  private void openTutor(Concept topic, StudyAssistant.Mistake item) {
    tutorTopic = topic;
    missed = item;
    section = "AI tutor";
    refresh();
  }

  private void tutor() {
    if (tutorTopic == null && user instanceof Student student)
      tutorTopic = learning.recommend(student, course).quiz().map(Quiz::getConcept).orElse(null);
    if (assistant == null) assistant = assistantFactory.get();
    tutor =
        new TutorView(
            course,
            store.materials(),
            user,
            tutorTopic,
            missed,
            assistant,
            topic -> {
              if (user instanceof Instructor) {
                section = "Quizzes";
                refresh();
                return;
              }
              var quizzes =
                  course.getQuizzes().stream().filter(q -> q.getConcept() == topic).toList();
              if (quizzes.isEmpty()) {
                section = "Practice";
                refresh();
                return;
              }
              if (quizzes.size() == 1) {
                closeTutor();
                takeQuiz(quizzes.get(0));
              } else
                choose("Select a quiz", quizzes)
                    .ifPresent(
                        q -> {
                          closeTutor();
                          takeQuiz(q);
                        });
            },
            user instanceof Instructor teacher
                ? (topic, questions) ->
                    text("Publish quiz", "Quiz title", topic + " review")
                        .ifPresent(
                            title ->
                                change(
                                    () -> {
                                      teacher.createQuiz(course, topic, title, questions);
                                      section = "Quizzes";
                                    }))
                : null);
    tutorTopic = null;
    missed = null;
    body.getChildren().add(tutor);
  }

  private void suggestion() {
    var next = learning.recommend((Student) user, course);
    VBox panel =
        column(
            label(
                next.quiz().isPresent()
                    ? "SUGGESTED NEXT STEP   /   " + next.kind().label.toUpperCase(Locale.ROOT)
                    : "PRACTICE",
                "eyebrow"),
            label(next.title(), "subheading"),
            label(next.reason(), "summary"));
    panel.getStyleClass().add("next");
    next.quiz()
        .ifPresent(
            q -> {
              Button start = button("Start suggested quiz", () -> takeQuiz(q));
              start.getStyleClass().add("primary");
              panel
                  .getChildren()
                  .add(
                      row(
                          start,
                          button("Ask about this topic", () -> openTutor(q.getConcept(), null)),
                          label(
                              q.getTitle()
                                  + "  •  "
                                  + q.getQuestions().size()
                                  + (q.getQuestions().size() == 1 ? " question" : " questions"),
                              "muted")));
            });
    body.getChildren().add(panel);
  }

  private Node practiceAction(Concept concept) {
    var quizzes = course.getQuizzes().stream().filter(q -> q.getConcept() == concept).toList();
    if (quizzes.isEmpty()) return label("No quiz available", "muted");
    Button action =
        button(
            quizzes.size() == 1 ? "Practice topic" : "Choose quiz",
            () -> {
              if (quizzes.size() == 1) takeQuiz(quizzes.get(0));
              else choose("Select a quiz", quizzes).ifPresent(this::takeQuiz);
            });
    action.setMinWidth(Region.USE_PREF_SIZE);
    return action;
  }

  private VBox metric(String text, long count) {
    VBox tile = column(label(Long.toString(count), "subheading"), label(text, "muted"));
    tile.getStyleClass().add("metric");
    HBox.setHgrow(tile, Priority.ALWAYS);
    tile.setPrefWidth(160);
    return tile;
  }

  private String progressReportData(Instructor teacher, Course selectedCourse) {
    if (selectedCourse.getInstructor() != teacher)
      throw new SecurityException("Only the course instructor can prepare this report.");
    StringBuilder data =
        new StringBuilder(
            "Course: "
                + selectedCourse.getTitle()
                + "\nMastery target: 70% across the most recent five attempts per topic.\n");
    List<Student> learners = selectedCourse.getStudents();
    data.append("Enrolled learners: ").append(learners.size()).append('\n');
    if (learners.isEmpty()) data.append("No learners are enrolled.\n");
    for (Student learner : learners) {
      var records = learning.progress(learner, selectedCourse);
      int attempts = 0, correct = 0, total = 0, assessed = 0, mastered = 0;
      for (QuizAttempt attempt : learner.getAttempts())
        if (attempt.getQuiz().getCourse() == selectedCourse) {
          attempts++;
          correct += attempt.getScore().correct();
          total += attempt.getScore().total();
        }
      for (MasteryRecord record : records.values()) {
        if (record.attempts() > 0) assessed++;
        if (record.mastered()) mastered++;
      }
      data.append("\nLearner: ").append(learner.getName()).append('\n');
      data.append("Lifetime quiz results: ").append(attempts).append(" attempts, ");
      if (total == 0) data.append("no completed questions; not assessed.\n");
      else
        data.append(correct)
            .append('/')
            .append(total)
            .append(" correct (")
            .append(String.format(Locale.ROOT, "%.1f", correct * 100.0 / total))
            .append("% overall accuracy).\n");
      data.append("Topic totals: ")
          .append(mastered)
          .append(" mastered, ")
          .append(assessed)
          .append(" assessed, ")
          .append(records.size() - assessed)
          .append(" not assessed of ")
          .append(records.size())
          .append(" topics.\n");
      for (MasteryRecord record : records.values()) {
        data.append("  ")
            .append(record.concept().getTitle())
            .append(": ")
            .append(record.status());
        if (record.attempts() > 0) data.append(" — ").append(record.evidence());
        data.append('\n');
      }
    }
    return data.toString();
  }

  private void addInstructorProgressReport() {
    Button generate = button("Generate AI progress report", () -> {});
    generate.setId("generate-ai-progress-report");
    Label status = label("Generated locally with Qwen2.5; includes every enrolled learner.", "muted");
    status.setId("progress-report-status");
    TextArea report = new TextArea();
    report.setId("progress-report-text");
    report.setEditable(false);
    report.setWrapText(true);
    report.setPrefRowCount(14);
    report.setMaxWidth(Double.MAX_VALUE);
    report.setVisible(false);
    report.managedProperty().bind(report.visibleProperty());
    generate.setOnAction(
        event -> {
          final String data;
          final String courseTitle = course.getTitle();
          final StudyAssistant reporter = assistantFactory.get();
          try {
            data = progressReportData((Instructor) user, course);
          } catch (RuntimeException e) {
            status.setText(e.getMessage());
            return;
          }
          generate.setDisable(true);
          status.setText("Preparing the course report locally…");
          VBox reportBody = body;
          Task<String> task =
              new Task<>() {
                @Override
                protected String call() throws Exception {
                  return reporter.summarizeProgress(courseTitle, data);
                }
              };
          task.setOnSucceeded(
              done -> {
                if (body != reportBody) return;
                report.setText(task.getValue());
                report.setVisible(true);
                status.setText("AI progress report ready.");
                generate.setDisable(false);
                body.getChildren()
                    .setAll(
                        label("AI Progress Report", "heading"),
                        label(courseTitle, "muted"),
                        status,
                        report,
                        button("Back to learner results", this::refresh));
              });
          task.setOnFailed(
              failed -> {
                Throwable error = task.getException();
                status.setText(
                    error instanceof StudyAssistant.Failure
                        ? error.getMessage()
                        : "Could not prepare the report. Check that Ollama and Qwen2.5 are running.");
                generate.setDisable(false);
              });
          Thread worker = new Thread(task, "instructor-progress-report");
          worker.setDaemon(true);
          worker.start();
        });
    body.getChildren().addAll(row(generate), status, report);
  }

  private void progress() {
    var records = learning.progress((Student) user, course).values();
    long mastered = records.stream().filter(MasteryRecord::mastered).count();
    long unknown = records.stream().filter(r -> r.attempts() == 0).count();
    suggestion();
    if (records.isEmpty()) return;
    body.getChildren()
        .addAll(
            row(
                metric("Mastered", mastered),
                metric("Needs practice", records.size() - mastered - unknown),
                metric("Not assessed", unknown)),
            label("Topic mastery", "subheading"),
            label(
                "The target is 70% correct across your last five completed quizzes on each topic."
                    + " You can practice any topic.",
                "muted"));
    for (MasteryRecord r : records) {
      ProgressBar bar = new ProgressBar(r.mastery().orElse(0));
      bar.setMaxWidth(Double.MAX_VALUE);
      bar.setPrefHeight(9);
      if (!r.mastered()) bar.getStyleClass().add("weak");
      String detail = r.attempts() == 0 ? r.status() : r.status() + "   •   " + r.evidence();
      VBox evidence =
          column(label(r.concept().getTitle(), "topic-title"), label(detail, "muted"), bar);
      evidence.setSpacing(5);
      HBox.setHgrow(evidence, Priority.ALWAYS);
      HBox card = row(evidence, practiceAction(r.concept()));
      card.setSpacing(24);
      card.getStyleClass().add("panel");
      body.getChildren().add(card);
    }
  }

  private void learningPath() {
    if (!(user instanceof Student learner)) return;
    List<Concept> concepts = course.getConcepts();
    if (concepts.isEmpty()) {
      body.getChildren().add(label("This course has no concepts yet.", "muted"));
      return;
    }
    if (pathCourse != course || pathGoal == null || !concepts.contains(pathGoal)) {
      pathCourse = course;
      pathGoal =
          learning.recommend(learner, course).quiz().map(Quiz::getConcept).orElse(concepts.get(0));
    }
    ComboBox<Concept> goal = new ComboBox<>();
    goal.getItems().addAll(concepts);
    goal.setValue(pathGoal);
    goal.setId("learning-path-goal");
    VBox steps = column();
    Button update =
        button(
            "Build my path",
            () -> {
              pathGoal = goal.getValue();
              renderLearningPath(steps, learner, pathGoal);
            });
    body.getChildren()
        .addAll(
            label(
                "Choose a learning goal. The path includes its instructor-defined prerequisites"
                    + " and refreshes from your current quiz mastery.",
                "muted"),
            row(label("My goal", "summary"), goal, update),
            steps);
    renderLearningPath(steps, learner, pathGoal);
  }

  private void renderLearningPath(VBox panel, Student learner, Concept goal) {
    panel.getChildren().clear();
    List<LearningPathService.Step> steps = learningPaths.plan(learner, course, goal);
    panel.getChildren()
        .add(
            label(
                "Your path to " + goal.getTitle() + " · " + steps.size() + " ordered steps",
                "subheading"));
    for (LearningPathService.Step step : steps) {
      String state =
          switch (step.state()) {
            case COMPLETED -> "Completed · " + step.mastery().evidence();
            case IN_PROGRESS -> "In progress · " + step.mastery().evidence();
            case PENDING -> "Pending · not assessed yet";
          };
      VBox card = column(label(step.number() + ". " + step.concept().getTitle(), "topic-title"));
      card.getChildren().add(label(state, "summary"));
      List<Node> actions = new ArrayList<>();
      step.quiz()
          .ifPresent(
              quiz ->
                  actions.add(
                      button(
                          step.state() == LearningPathService.State.COMPLETED
                              ? "Review quiz"
                              : "Practice this step",
                          () -> takeQuiz(quiz))));
      actions.add(button("Concept details", () -> showConceptDetails(step.concept())));
      actions.add(button("Ask AI", () -> openTutor(step.concept(), null)));
      card.getChildren().add(new HBox(8, actions.toArray(Node[]::new)));
      card.getStyleClass().add("panel");
      panel.getChildren().add(card);
    }
  }

  private void results(boolean teacher) {
    List<QuizAttempt> attempts = new ArrayList<>();
    if (teacher) {
      for (Student s : course.getStudents())
        for (QuizAttempt a : s.getAttempts())
          if (a.getQuiz().getCourse() == course) attempts.add(a);
      body.getChildren()
          .addAll(
              label(
                  course.getStudents().size()
                      + " enrolled learners • "
                      + attempts.size()
                      + " completed attempts",
                  "muted"));
      addInstructorProgressReport();
      body.getChildren()
          .addAll(
              label("Mastery by topic", "subheading"),
              label(
                  "Averages include assessed students only. Each student contributes their last"
                      + " five attempts per topic. The target is 70%.",
                  "muted"));
      VBox overview = column();
      overview.getStyleClass().add("panel");
      for (var r : learning.summary((Instructor) user, course)) {
        String avg =
            r.average().isPresent()
                ? String.format(Locale.ROOT, "%.1f%% average", r.average().getAsDouble() * 100)
                : "Not assessed";
        overview
            .getChildren()
            .add(
                label(
                    r.concept().getTitle()
                        + "   •   "
                        + r.assessed()
                        + "/"
                        + r.enrolled()
                        + " assessed   •   "
                        + r.mastered()
                        + " mastered   •   "
                        + avg,
                    "summary"));
      }
      if (!overview.getChildren().isEmpty()) body.getChildren().add(overview);
      for (Student s : course.getStudents())
        body.getChildren().add(label(s.getName() + " — " + s.getEmail(), "muted"));
    } else
      for (var a : ((Student) user).getAttempts())
        if (course == null || a.getQuiz().getCourse() == course) attempts.add(a);
    Collections.reverse(attempts);
    attempts.sort(Comparator.comparing(QuizAttempt::getSubmittedAt).reversed());
    if (attempts.isEmpty()) body.getChildren().add(label("No completed attempts yet.", "muted"));
    var format =
        DateTimeFormatter.ofPattern("dd MMM uuuu, HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    if (!teacher && course != null && !attempts.isEmpty()) {
      var latest = attempts.get(0);
      var r = learning.progress((Student) user, course).get(latest.getQuiz().getConcept());
      body.getChildren()
          .addAll(
              label(
                  "Latest score   •   "
                      + latest.getQuiz().getTitle()
                      + "   "
                      + latest.getScore().correct()
                      + "/"
                      + latest.getScore().total(),
                  "subheading"),
              label(r.concept() + "   •   " + r.status() + "   •   " + r.evidence(), "summary"));
      suggestion();
    }
    if (!attempts.isEmpty()) body.getChildren().add(label("Answer history", "subheading"));
    for (QuizAttempt a : attempts) {
      VBox card =
          column(
              label(
                  a.getQuiz().getTitle()
                      + " • "
                      + a.getScore().correct()
                      + "/"
                      + a.getScore().total()
                      + " ("
                      + String.format(Locale.ROOT, "%.1f%%", a.accuracy() * 100)
                      + ")",
                  "subheading"),
              label(
                  (course == null ? a.getQuiz().getCourse().getTitle() : a.getStudent().getName())
                      + " | "
                      + a.getConceptTitle()
                      + " | "
                      + format.format(a.getSubmittedAt()),
                  "muted"));
      card.getStyleClass().add("panel");
      for (QuizAttempt.AnswerFeedback f : a.getFeedback()) {
        Label feedback =
            label(
                (f.isCorrect() ? "Correct: " : "Incorrect: ")
                    + f.getPrompt()
                    + "\nSelected: "
                    + f.getSelectedAnswer()
                    + " | Correct: "
                    + f.getCorrectAnswer(),
                f.isCorrect() ? "correct" : "incorrect");
        card.getChildren().add(feedback);
        if (!teacher && !f.isCorrect())
          card.getChildren()
              .add(
                  button(
                      "Review with AI",
                      () -> {
                        course = a.getQuiz().getCourse();
                        openTutor(
                            a.getQuiz().getConcept(),
                            new StudyAssistant.Mistake(
                                f.getPrompt(), f.getSelectedAnswer(), f.getCorrectAnswer()));
                      }));
      }
      body.getChildren().add(card);
    }
  }
}
