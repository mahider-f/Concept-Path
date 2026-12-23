package app.ui;

import static app.ui.DesktopApp.*;

import app.domain.*;
import app.persistence.MaterialStore;
import app.service.MaterialReader;
import app.service.MaterialReader.Passage;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

final class MaterialsView extends VBox {
  private final MaterialStore store;
  private final Course course;
  private final User viewer;
  private final Label feedback = label("", "muted");
  private final VBox files = column();
  private final Button upload = button("Upload material", this::choose);

  MaterialsView(MaterialStore store, Course course, User viewer) {
    super(12);
    setId("materials");
    this.store = store;
    this.course = course;
    this.viewer = viewer;
    if (viewer instanceof Instructor) {
      upload.getStyleClass().add("primary");
      getChildren()
          .addAll(
              row(upload, label("PDF, TXT or Markdown  ·  Up to 10 MB", "muted")),
              label(
                  "Students enrolled in this course can read the extracted text and use it with the"
                      + " local tutor.",
                  "muted"));
    } else
      getChildren()
          .add(
              label(
                  "Read your instructor’s materials here or ask the local tutor about a topic.",
                  "muted"));
    feedback.managedProperty().bind(feedback.textProperty().isNotEmpty());
    getChildren().addAll(feedback, files);
    refresh();
  }

  private void choose() {
    FileChooser dialog = new FileChooser();
    dialog.setTitle("Choose a study material");
    dialog
        .getExtensionFilters()
        .add(
            new FileChooser.ExtensionFilter(
                "Study materials", "*.pdf", "*.txt", "*.md", "*.PDF", "*.TXT", "*.MD"));
    var file = dialog.showOpenDialog(getScene().getWindow());
    if (file != null) importFile(file.toPath());
  }

  void importFile(Path file) {
    if (!(viewer instanceof Instructor) || upload.isDisabled()) return;
    upload.setDisable(true);
    feedback.setText("Reading the document… Stay on this page until it’s ready.");
    Task<List<Passage>> task =
        new Task<>() {
          protected List<Passage> call() throws Exception {
            return MaterialReader.read(file);
          }
        };
    task.setOnSucceeded(
        e -> {
          upload.setDisable(false);
          if (getScene() == null
              || getScene().getWindow() == null
              || !getScene().getWindow().isShowing()) return;
          try {
            store.add(viewer, course, task.getValue());
            feedback.setText("Material added to this course.");
            refresh();
          } catch (IllegalArgumentException ex) {
            feedback.setText(ex.getMessage());
          } catch (SQLException ex) {
            feedback.setText("Could not save this document. Please try again.");
          }
        });
    task.setOnFailed(
        e -> {
          upload.setDisable(false);
          feedback.setText(
              task.getException() instanceof MaterialReader.InvalidDocument ex
                  ? ex.getMessage()
                  : "Could not read this file. Choose an unprotected PDF with selectable text or a"
                      + " UTF-8 text file.");
        });
    var worker = new Thread(task, "read-material");
    worker.setDaemon(true);
    worker.start();
  }

  private void refresh() {
    files.getChildren().clear();
    try {
      var names = store.names(viewer, course);
      if (names.isEmpty())
        files.getChildren().add(label("No materials have been added yet.", "muted"));
      for (String name : names) {
        var actions = row(button("Read material", () -> open(name)));
        if (viewer instanceof Instructor)
          actions.getChildren().add(button("Remove", () -> remove(name)));
        var card = column(label(name, "topic-title"), actions);
        card.getStyleClass().add("panel");
        files.getChildren().add(card);
      }
    } catch (SQLException e) {
      feedback.setText("Unable to load course materials.");
    }
  }

  private void open(String name) {
    try {
      var parts = store.read(viewer, course, name);
      Dialog<Void> dialog = new Dialog<>();
      dialog.setTitle("Course material");
      dialog.setHeaderText(name);
      dialog.initOwner(getScene().getWindow());
      TextArea text =
          new TextArea(
              parts.stream()
                  .map(p -> p.source() + "\n" + p.text())
                  .collect(Collectors.joining("\n\n")));
      text.setEditable(false);
      text.setWrapText(true);
      text.setPrefSize(640, 405);
      text.positionCaret(0);
      dialog.getDialogPane().setContent(text);
      dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
      dialog.setResizable(true);
      dialog.showAndWait();
    } catch (SQLException e) {
      feedback.setText("Unable to read this material.");
    }
  }

  private void remove(String name) {
    if (!confirm("Remove “" + name + "” from this course? Students will lose access to it."))
      return;
    try {
      store.remove(viewer, course, name);
      feedback.setText("Material removed.");
      refresh();
    } catch (SQLException e) {
      feedback.setText("Unable to remove the material.");
    }
  }
}
