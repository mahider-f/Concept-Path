package app.domain;

import java.util.ArrayList;
import java.util.List;

public abstract class Quiz extends Assessment {
  private final Course course;
  private final Concept concept;
  private final List<Question> questions;

  Quiz(Course course, Concept concept, String title, List<Question> questions) {
    super(title);
    this.course = Checks.required(course, "Course");
    this.concept = Checks.required(concept, "Concept");
    this.questions = new ArrayList<>(List.copyOf(questions));
    if (this.questions.isEmpty()) throw new IllegalArgumentException("Quiz must contain questions");
  }

  public Course getCourse() {
    return course;
  }

  public Concept getConcept() {
    return concept;
  }

  public List<Question> getQuestions() {
    return List.copyOf(questions);
  }

  void addQuestion(Question question) {
    questions.add(Checks.required(question, "Question"));
  }

  void replaceQuestion(int index, Question question) {
    questions.set(index, Checks.required(question, "Question"));
  }

  void removeQuestion(int index) {
    if (questions.size() == 1)
      throw new IllegalArgumentException("Quiz must retain at least one question");
    questions.remove(index);
  }

  @Override
  public String toString() {
    return getTitle();
  }
}
