package app.ai;

import app.ai.StudyAssistant.*;
import app.domain.Question;
import com.google.gson.*;
import java.util.*;

final class QuizFormat {
  private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
  static final String SCHEMA =
      """
      {"type":"object","required":["questions"],"properties":{"questions":{
        "type":"array","minItems":3,"maxItems":3,"items":{
          "type":"object","required":["prompt","options","correct","explanation"],
          "properties":{
            "prompt":{"type":"string"},
            "options":{"type":"array","minItems":4,"maxItems":4,"items":{"type":"string"}},
            "correct":{"type":"integer","minimum":0,"maximum":3},
            "explanation":{"type":"string"}
          }
        }
      }}}
      """;

  private static Failure invalid() {
    return new Failure("The question format was invalid. Try again.");
  }

  private static String text(JsonElement e, int limit) {
    if (!e.isJsonPrimitive()
        || !e.getAsJsonPrimitive().isString()
        || e.getAsString().isBlank()
        || e.getAsString().length() > limit) throw invalid();
    return e.getAsString();
  }

  static List<Exercise> parseQuiz(String output) {
    try {
      var rows = JSON.fromJson(output, JsonObject.class).getAsJsonArray("questions");
      if (rows.size() != 3) throw invalid();
      Set<String> titles = new HashSet<>();
      List<Exercise> result = new ArrayList<>();
      for (var row : rows) {
        var item = row.getAsJsonObject();
        String prompt = text(item.get("prompt"), 600).strip();
        if (!titles.add(prompt.toLowerCase(Locale.ROOT))) throw invalid();
        var options = new ArrayList<String>();
        Set<String> seen = new HashSet<>();
        for (var o : item.getAsJsonArray("options")) {
          String value = text(o, 300).strip();
          if (!seen.add(value.toLowerCase(Locale.ROOT))) throw invalid();
          options.add(value);
        }
        var correct = item.getAsJsonPrimitive("correct");
        if (options.size() != 4 || !correct.isNumber() || !correct.getAsString().matches("[0-3]"))
          throw invalid();
        result.add(
            new Exercise(
                new Question(prompt, options, correct.getAsInt()),
                text(item.get("explanation"), 900).strip()));
      }
      return List.copyOf(result);
    } catch (RuntimeException e) {
      throw new Failure(
          "The generated quiz failed validation. No questions were saved. Please try again.");
    }
  }
}
