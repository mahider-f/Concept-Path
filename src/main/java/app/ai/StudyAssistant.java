package app.ai;

import app.domain.Question;
import java.util.List;

public interface StudyAssistant {
  record Topic(String title, String description, List<String> excerpts) {
    public Topic(String title, String description) {
      this(title, description, List.of());
    }

    public Topic {
      excerpts = List.copyOf(excerpts);
    }
  }

  record Turn(String question, String reply) {}

  record Mistake(String prompt, String selected, String expected) {}

  record Exercise(Question question, String explanation) {}

  String model();

  String ask(Topic topic, List<Turn> history, String question) throws InterruptedException;

  String explain(Topic topic, Mistake mistake) throws InterruptedException;

  List<Exercise> generate(Topic topic) throws InterruptedException;

  String summarizeProgress(String courseTitle, String progressData) throws InterruptedException;

  String explainMapDifferences(String courseTitle, String differences) throws InterruptedException;

  final class Failure extends RuntimeException {
    public Failure(String safeMessage) {
      super(safeMessage);
    }
  }
}
