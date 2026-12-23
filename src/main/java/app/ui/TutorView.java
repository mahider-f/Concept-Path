package app.ui;

import static app.ui.DesktopApp.*;

import app.ai.ReviewNotes;
import app.ai.StudyAssistant;
import app.ai.StudyAssistant.*;
import app.domain.*;
import app.persistence.MaterialStore;
import app.service.MaterialReader.Passage;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.*;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class TutorView extends VBox {
  private final MaterialStore materials;
  private final User viewer;
  private final Course course;
  private final VBox sources = column();
  private final List<List<Passage>> citations = new ArrayList<>();
  private final ComboBox<Concept> topics = new ComboBox<>();
  private final Label description = label("", "muted");
  private final VBox session = column(), actions = column(), output = column(), review = column();
  private final Label notice = label("", "incorrect");
  private final Button cancel = button("Cancel request", this::stop);
  private final List<Turn> turns = new ArrayList<>();
  private final TextArea question = new TextArea();
  private final Consumer<Concept> offline;
  private final BiConsumer<Concept, List<Question>> publish;
  private final StudyAssistant assistant;
  private Task<?> active;
  private Mistake missed;

  TutorView(
      Course course,
      MaterialStore materials,
      User viewer,
      Concept initial,
      Mistake missed,
      StudyAssistant assistant,
      Consumer<Concept> offline,
      BiConsumer<Concept, List<Question>> publish) {
    super(12);
    this.course = course;
    this.viewer = viewer;
    this.materials = materials;
    this.assistant = Objects.requireNonNull(assistant);
    this.offline = offline;
    this.publish = publish;
    this.missed = missed;
    if (course.getConcepts().isEmpty()) {
      getChildren().add(label("This course needs a topic before you can use the tutor.", "muted"));
      return;
    }
    topics.getItems().addAll(course.getConcepts());
    topics.setValue(initial == null ? course.getConcepts().get(0) : initial);
    topics.setPrefWidth(280);
    topics.setOnAction(
        e -> {
          this.missed = null;
          reset();
        });
    Button local =
        button(
            publish == null ? "Course practice" : "Course quizzes",
            () -> offline.accept(topics.getValue()));
    VBox header = column(row(label("TOPIC", "eyebrow"), topics, local), description);
    header.getStyleClass().add("next");
    question.setPromptText("Ask about this topic or follow up on the last reply…");
    question.setWrapText(true);
    question.setPrefRowCount(2);
    question.setId("tutor-input");
    cancel.setVisible(false);
    cancel.managedProperty().bind(cancel.visibleProperty());
    notice.managedProperty().bind(notice.visibleProperty());
    sources.managedProperty().bind(javafx.beans.binding.Bindings.isNotEmpty(sources.getChildren()));
    getChildren().addAll(header, session, actions, row(notice, cancel), sources, output);
    reset();
  }

  void stop() {
    if (active != null) {
      active.cancel(true);
      active = null;
    }
    pending(false);
    message("");
  }

  private void pending(boolean busy) {
    topics.setDisable(busy);
    session.setDisable(busy);
    actions.setDisable(busy);
    output.setDisable(busy);
    cancel.setVisible(busy);
  }

  private void message(String text) {
    notice.setVisible(!text.isEmpty());
    notice.setText(text);
    notice.getStyleClass().setAll("label", active == null ? "incorrect" : "muted");
  }

  private void reset() {
    stop();
    turns.clear();
    citations.clear();
    sources.getChildren().clear();
    question.clear();
    output.getChildren().clear();
    description.setText(topics.getValue().getDescription());
    session.getStyleClass().setAll("panel");
    session
        .getChildren()
        .setAll(
            row(label("Local tutor", "topic-title")),
            label("Current model  ·  Qwen2.5 1.5B", "muted"));
    actions.getChildren().clear();
    actions.setDisable(false);
    review.getChildren().clear();
    if (missed != null) {
      actions.getChildren().add(review);
      review
          .getChildren()
          .addAll(
              label("Review a missed question", "subheading"),
              label(
                  missed.prompt()
                      + "\nYour answer: "
                      + missed.selected()
                      + "   •   Expected: "
                      + missed.expected(),
                  "summary"),
              label("Quick review", "eyebrow"),
              label(
                  Optional.ofNullable(ReviewNotes.lookup(missed))
                      .orElse(topics.getValue().getDescription()),
                  "answer"),
              button("Ask AI for another explanation", this::explain));
    }
    Button ask =
        button("Ask locally", this::ask);
    ask.getStyleClass().add("primary");
    Button generate =
        button(publish == null ? "Generate practice quiz" : "Draft quiz", this::generate);
    actions
        .getChildren()
        .addAll(
            question,
            row(
                ask,
                generate,
                button("Find in materials", this::search),
                button(
                    "Clear chat",
                    () -> {
                      missed = null;
                      reset();
                    })),
            label(
                publish == null
                    ? "Check AI answers against your course. Generated practice does not change"
                        + " mastery."
                    : "Verify AI drafts before publishing. Only published questions count toward"
                        + " mastery.",
                "muted"));
  }

  private List<Passage> find(String query) {
    try {
      return materials.find(viewer, course, topics.getValue().getTitle(), query);
    } catch (java.sql.SQLException e) {
      throw new Failure("Could not search your course materials. Please reopen the course.");
    }
  }

  private void search() {
    String prompt = question.getText().strip();
    try {
      var found = find(prompt);
      message("");
      sources
          .getChildren()
          .setAll(
              label(
                  found.isEmpty()
                      ? "No matching text found. Try another keyword or check Materials."
                      : "From your instructor",
                  "summary"));
      found.forEach(p -> sources.getChildren().add(excerpt(p, true)));
      reveal(sources);
    } catch (Failure e) {
      message(e.getMessage());
    }
  }

  private TitledPane excerpt(Passage p, boolean open) {
    var content = label(p.text(), "answer");
    content.setMaxWidth(Double.MAX_VALUE);
    var pane = new TitledPane(p.source(), content);
    pane.setAnimated(false);
    pane.setExpanded(open);
    return pane;
  }

  private List<Passage> pendingSources = List.of();

  private static final class DraftEditor {
    final VBox card = column();
    final TextField prompt = new TextField();
    final List<TextField> options = new ArrayList<>();
    final ComboBox<Integer> correct = new ComboBox<>();
    final TextArea explanation = new TextArea();

    DraftEditor(Exercise exercise, int number, Runnable remove) {
      Question question = exercise.question();
      prompt.setId("draft-prompt-" + number);
      prompt.setText(question.getPrompt());
      prompt.setPromptText("Question");
      prompt.setMaxWidth(Double.MAX_VALUE);
      card.getChildren().addAll(label("Question " + number, "eyebrow"), prompt);

      for (int i = 0; i < 4; i++) {
        TextField option = new TextField(question.getOptions().get(i));
        option.setId("draft-option-" + number + "-" + (i + 1));
        option.setPromptText("Option " + (i + 1));
        option.setMaxWidth(Double.MAX_VALUE);
        options.add(option);
        card.getChildren().add(row(label("Option " + (i + 1), "muted"), option));
      }

      correct.getItems().addAll(1, 2, 3, 4);
      correct.setValue(question.getCorrectOption() + 1);
      correct.setId("draft-correct-" + number);
      card.getChildren().add(row(label("Correct option number", "muted"), correct));

      explanation.setText(exercise.explanation());
      explanation.setPromptText("Explanation shown when reviewing this answer");
      explanation.setWrapText(true);
      explanation.setPrefRowCount(2);
      explanation.setId("draft-explanation-" + number);
      card.getChildren()
          .addAll(label("Explanation", "muted"), explanation, button("Remove question", remove));
      card.getStyleClass().add("panel");
    }

    Exercise value() {
      if (correct.getValue() == null) throw new IllegalArgumentException("Choose a correct option.");
      List<String> choices = options.stream().map(TextField::getText).toList();
      if (choices.stream()
              .map(String::strip)
              .map(value -> value.toLowerCase(Locale.ROOT))
              .distinct()
              .count()
          != choices.size())
        throw new IllegalArgumentException("Each answer option must be different.");
      Question question = new Question(prompt.getText(), choices, correct.getValue() - 1);
      String note = explanation.getText().strip();
      if (note.isEmpty())
        throw new IllegalArgumentException("Add an explanation for each question.");
      return new Exercise(question, note);
    }
  }

  private Topic snapshot(String query) {
    pendingSources = List.of();
    sources.getChildren().clear();
    try {
      pendingSources = find(query);
    } catch (Failure e) {
      message(e.getMessage());
      return null;
    }
    if (!pendingSources.isEmpty()) {
      sources.getChildren().add(label("From your instructor", "summary"));
      pendingSources.forEach(p -> sources.getChildren().add(excerpt(p, true)));
    }

    Concept c = topics.getValue();
    return new Topic(
        c.getTitle(), c.getDescription(), pendingSources.stream().map(Passage::text).toList());
  }

  private void ask() {
    var ai = assistant;
    String prompt = question.getText().strip();
    if (prompt.isBlank() || prompt.length() > 1200) {
      message("Enter a question of 1 to 1,200 characters.");
      return;
    }
    var topic = snapshot(prompt);
    if (topic == null) return;
    var history = List.copyOf(turns);
    run(
        () -> ai.ask(topic, history, prompt),
        answer -> {
          question.clear();
          showAnswer(prompt, answer);
        });
  }

  private void explain() {
    var ai = assistant;
    var item = missed;
    var topic = snapshot(item.prompt() + " " + item.expected());
    if (topic == null) return;
    run(
        () -> ai.explain(topic, item),
        answer ->
            showAnswer(
                "Why was my answer incorrect? "
                    + item.prompt()
                    + "\nMy answer: "
                    + item.selected()
                    + " • Expected: "
                    + item.expected(),
                answer));
  }

  private void showAnswer(String prompt, String reply) {
    sources.getChildren().clear();
    turns.add(new Turn(prompt, reply));
    citations.add(pendingSources);
    if (turns.size() > 3) {
      turns.remove(0);
      citations.remove(0);
    }
    output.getChildren().clear();
    for (int i = turns.size() - 1; i >= 0; i--) {
      var turn = turns.get(i);
      VBox card =
          column(
              label(turn.question(), "topic-title"),
              label(
                  citations.get(i).isEmpty()
                      ? "General AI explanation"
                      : "AI explanation with course excerpts",
                  "eyebrow"),
              label(turn.reply(), "answer"));
      citations.get(i).forEach(p -> card.getChildren().add(excerpt(p, false)));
      card.getStyleClass().add("panel");
      output.getChildren().add(card);
    }
    if (missed != null) {
      missed = null;

      actions.getChildren().remove(review);
    }
    reveal();
  }

  private void reveal() {
    reveal(output);
  }

  private void reveal(VBox target) {
    javafx.application.Platform.runLater(
        () -> {
          if (getScene() == null) return;
          for (var n = getParent(); n != null; n = n.getParent())
            if (n instanceof ScrollPane scroll) {
              scroll.applyCss();
              scroll.layout();
              double range =
                  scroll.getContent().getLayoutBounds().getHeight()
                      - scroll.getViewportBounds().getHeight();
              if (range > 0)
                scroll.setVvalue(
                    Math.min(1, Math.max(0, (getLayoutY() + target.getLayoutY() - 175) / range)));
              break;
            }
        });
  }

  private void generate() {
    var ai = assistant;
    var topic = snapshot("");
    if (topic == null) return;
    run(
        () -> ai.generate(topic),
        items -> {
          output.getChildren().clear();
          turns.clear();
          citations.clear();
          sources.getChildren().clear();
          output
              .getChildren()
              .add(
                  label(
                      pendingSources.isEmpty() ? "General AI quiz" : "AI quiz with course excerpts",
                      "eyebrow"));
          pendingSources.forEach(p -> output.getChildren().add(excerpt(p, false)));
          if (publish == null) practice(items);
          else preview(items);
          reveal();
        });
  }

  private void practice(List<Exercise> items) {
    output.getChildren().add(label("Practice only  •  3 questions", "subheading"));
    List<ToggleGroup> groups = new ArrayList<>();
    for (var item : items) {
      Question q = item.question();
      VBox card = column(label((groups.size() + 1) + ". " + q.getPrompt(), "topic-title"));
      card.getStyleClass().add("panel");
      ToggleGroup group = new ToggleGroup();
      groups.add(group);
      for (String option : q.getOptions()) {
        var radio = new RadioButton(option);
        radio.setWrapText(true);
        radio.setUserData(group.getToggles().size());
        radio.setToggleGroup(group);
        card.getChildren().add(radio);
      }
      output.getChildren().add(card);
    }
    Label issue = label("", "incorrect");
    output
        .getChildren()
        .addAll(
            button(
                "Check practice answers",
                () -> {
                  if (groups.stream().anyMatch(g -> g.getSelectedToggle() == null)) {
                    issue.setText("Answer all three questions first.");
                    return;
                  }
                  output.getChildren().clear();
                  int score = 0;
                  for (int i = 0; i < items.size(); i++) {
                    var item = items.get(i);
                    var q = item.question();
                    int choice = (int) groups.get(i).getSelectedToggle().getUserData();
                    boolean correct = q.checkAnswer(choice);
                    if (correct) score++;
                    VBox card =
                        column(
                            label((i + 1) + ". " + q.getPrompt(), "topic-title"),
                            label(
                                (correct ? "Correct" : "Incorrect")
                                    + "   •   You chose "
                                    + q.getOptions().get(choice),
                                correct ? "correct" : "incorrect"),
                            label("Suggested answer: " + q.getCorrectAnswer(), "summary"),
                            label(item.explanation(), "answer"));
                    card.getStyleClass().add("panel");
                    output.getChildren().add(card);
                  }
                  output
                      .getChildren()
                      .add(
                          0,
                          label(
                              "Practice score   " + score + "/3   •   Mastery unchanged",
                              "subheading"));
                  reveal();
                }),
            issue);
  }

  private void preview(List<Exercise> items) {
    var topic = topics.getValue();
    var editors = new ArrayList<DraftEditor>();
    var cards = column();
    var reviewed = new CheckBox("I verified the questions and answer key.");
    var issue = label("", "incorrect");
    issue.managedProperty().bind(issue.textProperty().isNotEmpty());
    Runnable invalidateReview =
        () -> {
          reviewed.setSelected(false);
          issue.setText("");
        };
    Consumer<Exercise> add =
        item -> {
          DraftEditor[] holder = new DraftEditor[1];
          int number = editors.size() + 1;
          DraftEditor editor =
              new DraftEditor(
                  item,
                  number,
                  () -> {
                    editors.remove(holder[0]);
                    cards.getChildren().remove(holder[0].card);
                    invalidateReview.run();
                  });
          holder[0] = editor;
          editor.prompt.textProperty().addListener((o, a, b) -> invalidateReview.run());
          editor.options.forEach(
              f -> f.textProperty().addListener((o, a, b) -> invalidateReview.run()));
          editor.correct.valueProperty().addListener((o, a, b) -> invalidateReview.run());
          editor.explanation.textProperty().addListener((o, a, b) -> invalidateReview.run());
          editors.add(editor);
          cards.getChildren().add(editor.card);
        };
    items.forEach(add);
    output.getChildren().clear();
    output
        .getChildren()
        .addAll(
            label("Edit and review quiz questions", "subheading"),
            label(
                "Change prompts, options, correct answers, and explanations. Explanations are for"
                    + " review only and are not saved in the graded quiz.",
                "muted"),
            cards,
            button(
                "Add question",
                () -> {
                  add.accept(
                      new Exercise(
                          new Question(
                              "New question",
                              List.of("Option 1", "Option 2", "Option 3", "Option 4"),
                              0),
                          "Add an explanation."));
                  invalidateReview.run();
                }),
            issue);
    CheckBox verified = reviewed;
    issue.setWrapText(true);
    Button save =
        button(
            "Publish to course",
            () -> {
              try {
                if (editors.isEmpty())
                  throw new IllegalArgumentException("Add at least one question.");
                var questions =
                    editors.stream().map(DraftEditor::value).map(Exercise::question).toList();
                publish.accept(topic, questions);
              } catch (IllegalArgumentException e) {
                issue.setText(e.getMessage());
              }
            });
    save.disableProperty().bind(verified.selectedProperty().not());
    output
        .getChildren()
        .addAll(
            label(
                "Publishing saves the questions and answer key. Explanations remain in this review."
                    + " Verify the edited draft before publishing.",
                "muted"),
            verified,
            row(save, button("Discard draft", () -> output.getChildren().clear())));
  }

  private <T> void run(Callable<T> work, Consumer<T> accept) {
    if (active != null) return;
    Task<T> task =
        new Task<>() {
          @Override
          protected T call() throws Exception {
            return work.call();
          }
        };
    active = task;
    pending(true);
    message("Preparing your answer…");
    task.setOnSucceeded(
        e -> {
          if (active != task) return;
          active = null;
          pending(false);
          message("");
          accept.accept(task.getValue());
        });
    task.setOnFailed(
        e -> {
          if (active != task) return;
          active = null;
          pending(false);
          message(
              task.getException() instanceof Failure f
                  ? f.getMessage()
                  : "No reply received. Try again or continue offline.");
        });
    Thread thread = new Thread(task, "study-request");
    thread.setDaemon(true);
    thread.start();
  }
}
