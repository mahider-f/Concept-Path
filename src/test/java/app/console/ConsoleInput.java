package app.console;

import java.io.PrintStream;
import java.util.Scanner;

final class ConsoleInput {
  private final Scanner scanner;
  private final PrintStream out;

  ConsoleInput(Scanner scanner, PrintStream out) {
    this.scanner = scanner;
    this.out = out;
  }

  String text(String prompt) {
    out.print(prompt);
    out.flush();
    if (!scanner.hasNextLine()) throw new EndOfInput();
    return scanner.nextLine().trim();
  }

  static int parseChoice(String text, int min, int max) throws InvalidInputException {
    int value;
    try {
      value = Integer.parseInt(text);
    } catch (NumberFormatException e) {
      throw new InvalidInputException("Enter a whole number.");
    }
    if (value < min || value > max)
      throw new InvalidInputException("Choose a number from " + min + " to " + max + ".");
    return value;
  }

  int number(String prompt, int min, int max) {
    while (true) {
      try {
        return parseChoice(text(prompt), min, max);
      } catch (InvalidInputException e) {
        out.println("Invalid input: " + e.getMessage());
      }
    }
  }

  boolean confirm(String prompt) {
    return number(prompt + " (1=yes, 0=no): ", 0, 1) == 1;
  }

  static final class EndOfInput extends RuntimeException {}
}
