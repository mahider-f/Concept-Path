package app.domain;

import java.util.List;

public final class MultipleChoiceQuiz extends Quiz {
  MultipleChoiceQuiz(Course course, Concept concept, String title, List<Question> questions) {
    super(course, concept, title, questions);
  }

  @Override
  public Score grade(List<Integer> answers) {
    List<Question> questions = getQuestions();
    if (answers == null || answers.size() != questions.size())
      throw new InvalidQuizSubmissionException("Answer every question before submitting");
    int correct = 0;
    for (int i = 0; i < questions.size(); i++) {
      Integer answer = answers.get(i);
      if (answer == null) throw new InvalidQuizSubmissionException("Missing answer");
      if (questions.get(i).checkAnswer(answer)) correct++;
    }
    return new Score(correct, questions.size());
  }
}
