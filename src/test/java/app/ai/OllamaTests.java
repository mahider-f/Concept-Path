package app.ai;

import app.ai.StudyAssistant.*;
import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class OllamaTests {
  private static int count;
  static final String QUIZ =
      """
      {"questions":[
      {"prompt":"Which keyword limits access to a field in Java?","options":["private","public","final","static"],"correct":0,"explanation":"Private limits access to the enclosing class and its nest."},
      {"prompt":"How can an account prevent negative deposits?","options":["Validate the amount inside deposit()","Make the field static","Expose balance publicly","Use a comment"],"correct":0,"explanation":"A validation check can reject invalid amounts before changing the balance."},
      {"prompt":"How can a class safely expose its list of immutable values?","options":["Return the original mutable list","Return an immutable copy","Expose a setter accepting any list","Share a public field"],"correct":1,"explanation":"Returning an immutable copy prevents callers from changing the internal list."}
      ]}
      """;

  interface Op {
    void run() throws Exception;
  }

  private static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
    count++;
    System.out.println("PASS: " + label);
  }

  private static void rejected(String label, String fragment, Op action) throws Exception {
    try {
      action.run();
      throw new AssertionError(label);
    } catch (Failure error) {
      check(
          error.getMessage().contains(fragment) && !error.getMessage().contains("dummy-secret"),
          label);
    }
  }

  public static final class Stub implements AutoCloseable {
    final HttpServer server;
    volatile JsonObject last;
    volatile boolean clean;
    volatile int code = 200;
    volatile String body;

    public Stub() throws Exception {
      server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext(
          "/api/chat",
          x -> {
            try (x) {
              clean =
                  x.getRequestMethod().equals("POST")
                      && x.getRequestURI().toString().equals("/api/chat")
                      && x.getRequestHeaders().getFirst("x-api-key") == null
                      && x.getRequestHeaders().getFirst("Authorization") == null;
              last =
                  JsonParser.parseString(
                          new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                      .getAsJsonObject();
              String sent = last.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString();
              String reply =
                  last.has("format")
                      ? QUIZ
                      : sent.contains("instructor_report")
                          ? "Instructor progress report prepared for Sam and Alex."
                          : sent.contains("map_comparison")
                              ? "The instructor places Inheritance before Polymorphism. Review overriding."
                          : "Local example reply";
              if (sent.contains("TEST_SLOW"))
                try {
                  Thread.sleep(3000);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  return;
                }
              if (sent.contains("TEST_LIMIT")) {
                x.sendResponseHeaders(429, -1);
                return;
              }
              String json =
                  body != null
                      ? body
                      : new Gson()
                          .toJson(
                              Map.of(
                                  "done",
                                  true,
                                  "done_reason",
                                  "stop",
                                  "message",
                                  Map.of(
                                      "role",
                                      "assistant",
                                      "thinking",
                                      "private",
                                      "content",
                                      reply)));
              byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
              x.getResponseHeaders().add("Content-Type", "application/json");
              x.sendResponseHeaders(code, bytes.length);
              x.getResponseBody().write(bytes);
            }
          });
      server.start();
    }

    public StudyAssistant create() {
      return new OllamaAssistant(server.getAddress().getPort());
    }

    public String lastRequest() {
      return String.valueOf(last);
    }

    public void close() {
      server.stop(0);
    }
  }

  public static void main(String[] args) throws Exception {
    var topic = new Topic("Class", "A blueprint");
    StudyAssistant local;
    try (Stub server = new Stub()) {
      local = server.create();
      check(
          local.model().equals(OllamaAssistant.MODEL)
              && local.ask(topic, List.of(), "Example?").equals("Local example reply"),
          "Ollama text reply excludes thinking");
      check(
          server.clean && server.last.get("model").getAsString().equals(OllamaAssistant.MODEL),
          "loopback POST uses no cloud credentials");
      check(
          !server.last.has("think")
              && !server.last.get("stream").getAsBoolean()
              && server.last.getAsJsonObject("options").get("num_ctx").getAsInt() == 2048,
          "bounded context and non-streaming local response");
      var fast = server.create();
      var grounded = new Topic("Class", "Declaring a class", List.of("Course excerpt 734"));
      fast.ask(grounded, List.of(), "What is a class?");
      check(
          server.last.get("model").getAsString().equals(OllamaAssistant.MODEL)
              && !server.last.has("think")
              && !server.last.toString().contains("/no_think")
              && server.last.toString().contains("Course excerpt 734"),
          "Qwen2.5 receives retrieved course text");
      fast.explain(grounded, new Mistake("Keyword?", "new", "class"));
      check(
          server.last.toString().contains("Course excerpt 734")
              && server.last.getAsJsonObject("options").get("num_predict").getAsInt() == 112,
          "Qwen2.5 reviews use the course excerpt");
      fast.generate(grounded);
      check(
          server.last.toString().contains("Course excerpt 734") && server.last.has("format"),
          "Course excerpts included in structured quiz requests");
      fast.ask(
          topic,
          List.of(
              new Turn("expired", "old"),
              new Turn("a", "1"),
              new Turn("b", "2"),
              new Turn("c", "recent-answer")),
          "Continue");
      check(
          server.last.get("model").getAsString().equals(OllamaAssistant.MODEL)
              && server.last.toString().contains("recent-answer")
              && !server.last.toString().contains("expired"),
          "Qwen2.5 uses limited follow-up history");
      local.explain(topic, new Mistake("Which?", "A loop", "A blueprint"));
      check(
          server.last.toString().contains("A loop")
              && !server.last.toString().contains("recent-answer"),
          "mistake explanation uses the selected answer without previous chat");
      var items = local.generate(topic);
      check(
          items.size() == 3 && items.get(2).question().checkAnswer(1) && server.last.has("format"),
          "Ollama schema and quiz scoring");
      String report =
          local.summarizeProgress(
              "OOP Fundamentals",
              "Learner: Sam\nLifetime quiz results: 2 attempts, 5/7 correct.\n"
                  + "Learner: Alex\nLifetime quiz results: 0 attempts, no completed questions.");
      check(
          report.contains("Sam and Alex")
              && server.last.toString().contains("OOP Fundamentals")
              && server.last.toString().contains("Learner: Sam")
              && server.last.toString().contains("Learner: Alex"),
          "local instructor report includes every learner and their supplied results");
      check(
          server.last.get("model").getAsString().equals(OllamaAssistant.MODEL)
              && server.last.getAsJsonObject("options").get("num_predict").getAsInt() == 1100,
          "progress reports use Qwen2.5 with a report-sized response budget");
      rejected(
          "oversized course report rejected safely",
          "too much progress data",
          () -> local.summarizeProgress("Course", "x".repeat(6000)));
      String mapExplanation =
          local.explainMapDifferences(
              "OOP Fundamentals",
              "Instructor: Inheritance before Polymorphism. Personal: Polymorphism before Inheritance.");
      check(
          mapExplanation.contains("overriding")
              && server.last.toString().contains("map_comparison")
              && server.last.toString().contains("Polymorphism before Inheritance"),
          "Qwen2.5 explains a structural personal-map difference");
      rejected(
          "long local input rejected",
          "too long",
          () -> local.generate(new Topic("A", "x".repeat(8000))));
      server.code = 404;
      server.body = "dummy-secret";
      rejected(
          "absent model gives recovery guidance", "not installed", () -> local.generate(topic));
      server.code = 500;
      rejected("server failure hides raw payload", "Ollama", () -> local.generate(topic));
      server.code = 200;
      rejected("malformed reply rejected", "unreadable", () -> local.generate(topic));
      server.body =
          "{\"done\":true,\"done_reason\":\"length\",\"message\":{\"role\":\"assistant\",\"content\":\"partial\"}}";
      check(
          local.ask(topic, List.of(), "Q").startsWith("Partial reply"),
          "label truncated tutor text");
      rejected("block partial quizzes", "output limit", () -> local.generate(topic));
      server.body = server.body.replace("partial", "<think>hidden</think>Visible");
      String reply =
          local.explain(topic, new Mistake("Which keyword declares a class?", "new", "class"));
      check(reply.endsWith("Visible") && !reply.contains("hidden"), "keep final text only");
      check(
          server.last.getAsJsonObject("options").get("num_predict").getAsInt() == 112,
          "short review budget");
      server.body = server.body.replace("Visible", "");
      rejected(
          "no final answer at token cap", "before giving", () -> local.ask(topic, List.of(), "Q"));
      server.body = server.body.replace("<think>hidden</think>", "partial");
      check(
          ReviewNotes.lookup(new Mistake("Which keyword declares a class?", "new", "class"))
              .contains("new Student()"),
          "instant Java declaration note");
      check(
          ReviewNotes.lookup(new Mistake("Which keyword declares a class?", "new", "changed"))
              == null,
          "skip edited answer keys");
      var instructor = (app.domain.Instructor) app.TestAccounts.createUsers().get(0);
      int notes = 0;
      for (var q : instructor.getAuthoredCourses().get(0).getQuizzes())
        for (var question : q.getQuestions())
          if (ReviewNotes.lookup(new Mistake(question.getPrompt(), "", question.getCorrectAnswer()))
              != null) notes++;
      check(notes == 15, "all built-in questions have offline notes");
      server.body = server.body.replace("length", "stop");
      rejected("malformed generated questions rejected", "validation", () -> local.generate(topic));
    }
    rejected(
        "stopped service suggests starting Ollama", "Start Ollama", () -> local.generate(topic));
    System.out.println(count + " local adapter checks passed.");
  }
}
