package app.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class QuizAttempt {
  private final Student student;
  private final Quiz quiz;
  private final String conceptTitle;
  private final List<Integer> answers;
  private final List<AnswerFeedback> feedback;
  private final Score score;
  private final Instant submittedAt;

  QuizAttempt(Student student, Quiz quiz, List<Integer> answers) {
    this.student = Checks.required(student, "Student");
    this.quiz = Checks.required(quiz, "Quiz");
    this.conceptTitle = quiz.getConcept().getTitle();
    Gradable assessment = quiz;
    this.score = assessment.grade(answers);
    this.answers = List.copyOf(answers);
    List<AnswerFeedback> items = new ArrayList<>();
    List<Question> questions = quiz.getQuestions();
    for (int i = 0; i < questions.size(); i++) {
      Question q = questions.get(i);
      int answer = this.answers.get(i);
      items.add(
          new AnswerFeedback(
              q.getPrompt(),
              q.getOptions().get(answer),
              q.getCorrectAnswer(),
              q.checkAnswer(answer)));
    }
    this.feedback = List.copyOf(items);
    this.submittedAt = Instant.now();
  }

  public static QuizAttempt restore(
      Student student,
      Quiz quiz,
      String conceptTitle,
      List<Integer> answers,
      List<AnswerFeedback> feedback,
      Score score,
      Instant submittedAt) {
    return new QuizAttempt(student, quiz, conceptTitle, answers, feedback, score, submittedAt);
  }

  private QuizAttempt(
      Student student,
      Quiz quiz,
      String conceptTitle,
      List<Integer> answers,
      List<AnswerFeedback> feedback,
      Score score,
      Instant submittedAt) {
    this.student = Checks.required(student, "Student");
    this.quiz = Checks.required(quiz, "Quiz");
    this.conceptTitle = Checks.text(conceptTitle, "Concept title");
    this.answers = List.copyOf(answers);
    this.feedback = List.copyOf(feedback);
    this.score = Checks.required(score, "Score");
    this.submittedAt = Checks.required(submittedAt, "Date");
    int correct = 0;
    for (AnswerFeedback item : feedback) if (item.isCorrect()) correct++;
    if (answers.size() != score.total()
        || feedback.size() != score.total()
        || correct != score.correct())
      throw new IllegalArgumentException("Inconsistent historical result");
  }

  public Student getStudent() {
    return student;
  }

  public Quiz getQuiz() {
    return quiz;
  }

  public String getConceptTitle() {
    return conceptTitle;
  }

  public List<Integer> getAnswers() {
    return answers;
  }

  public List<AnswerFeedback> getFeedback() {
    return feedback;
  }

  public Score getScore() {
    return score;
  }

  public Instant getSubmittedAt() {
    return submittedAt;
  }

  public double accuracy() {
    return score.accuracy();
  }

  public boolean isCorrect(int questionIndex) {
    return feedback.get(questionIndex).isCorrect();
  }

  public static final class AnswerFeedback {
    private final String prompt, selectedAnswer, correctAnswer;
    private final boolean correct;

    public AnswerFeedback(
        String prompt, String selectedAnswer, String correctAnswer, boolean correct) {
      this.prompt = prompt;
      this.selectedAnswer = selectedAnswer;
      this.correctAnswer = correctAnswer;
      this.correct = correct;
    }

    public String getPrompt() {
      return prompt;
    }

    public String getSelectedAnswer() {
      return selectedAnswer;
    }

    public String getCorrectAnswer() {
      return correctAnswer;
    }

    public boolean isCorrect() {
      return correct;
    }
  }
}
