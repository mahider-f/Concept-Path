package app.domain;

import java.util.Arrays;
import java.util.List;

public final class Question {
  private final String prompt;
  private final String[] options;
  private final int correctOption;

  public Question(String prompt, List<String> options, int correctOption) {
    this(prompt, Checks.required(options, "Options").toArray(new String[0]), correctOption);
  }

  public Question(String prompt, String[] options, int correctOption) {
    this.prompt = Checks.text(prompt, "Question prompt");
    this.options = Checks.required(options, "Options").clone();
    if (this.options.length < 2)
      throw new IllegalArgumentException("At least two options required");
    for (int i = 0; i < this.options.length; i++)
      this.options[i] = Checks.text(this.options[i], "Option");
    this.correctOption = validateOption(correctOption);
  }

  public String getPrompt() {
    return prompt;
  }

  public List<String> getOptions() {
    return List.copyOf(Arrays.asList(options));
  }

  public int getCorrectOption() {
    return correctOption;
  }

  public String getCorrectAnswer() {
    return options[correctOption];
  }

  private int validateOption(int index) {
    if (index < 0 || index >= options.length)
      throw new IllegalArgumentException("Invalid option index: " + index);
    return index;
  }

  public boolean checkAnswer(int selectedOption) {
    return validateOption(selectedOption) == correctOption;
  }
}
