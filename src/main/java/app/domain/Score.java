package app.domain;

public final class Score {
  private final int correct;
  private final int total;

  public Score(int correct, int total) {
    if (total <= 0 || correct < 0 || correct > total)
      throw new IllegalArgumentException("Require 0 <= correct <= total and total > 0");
    this.correct = correct;
    this.total = total;
  }

  public int correct() {
    return correct;
  }

  public int total() {
    return total;
  }

  public double accuracy() {
    return (double) correct / total;
  }
}
