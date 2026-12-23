package app.domain;

public class InvalidQuizSubmissionException extends IllegalArgumentException {
  public InvalidQuizSubmissionException(String message) {
    super(message);
  }
}
