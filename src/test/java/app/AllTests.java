package app;

public final class AllTests {
  public static void main(String[] args) throws Exception {
    CoreTests.main(args);
    CourseWorkflowTests.main(args);
    DomainStateTests.main(args);
    LearningTests.main(args);
    SqliteIntegrationTests.main(args);
    DatabaseHardeningTests.main(args);
    LearningDatabaseTests.main(args);
    PersonalizedLearningTests.main(args);
    MaterialTests.main(args);
    app.ai.OllamaTests.main(args);
  }
}
