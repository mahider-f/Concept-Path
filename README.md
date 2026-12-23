# ConceptPath

ConceptPath is a Java desktop application for course-based learning. Instructors create courses, connect concepts with prerequisite links, publish quizzes, and share reading materials. Students enroll, review course materials, complete quizzes, track mastery, and receive recommendations for what to study next. Course and account data are stored locally in SQLite.

## Features

- Instructor-managed courses, concept maps, prerequisite links, and quizzes
- Student enrollment, quiz history, mastery summaries, and rule-based study recommendations
- Course materials from UTF-8 text, Markdown, and selectable-text PDFs
- Qwen2.5 local tutoring grounded in uploaded course materials, with quiz drafting and missed-question explanations
- JavaFX desktop interface and local SQLite persistence with migrations and backups

## Requirements

- 64-bit JDK 17 or newer (JDK 21 recommended)
- Windows x64: bundled JavaFX and application libraries; Maven is not required
- Linux desktop or graphical WSL: Maven and internet access for the first dependency download

## Run

### Windows x64

From the project folder, run:

```bat
run.bat
```

The launcher compiles the application and starts the desktop interface. Check `java -version` and `javac -version`; set `JAVA_HOME` to the desired JDK if needed.

### Linux or graphical WSL

```sh
sh run.sh
```

The first run uses Maven to download dependencies. A graphical display is required for the desktop interface.

## First use

On first launch, create an instructor account. Keep **Include the OOP Fundamentals course** selected to create the starter course, which includes six concepts and quizzes. Instructors can add courses and materials; students can create accounts and enroll in courses from the same installation. The local database is created under `data/`. Keep that folder private and close the application before making a backup.

Instructors can upload PDF, TXT, and Markdown materials up to 10 MB. PDFs must be unprotected and contain selectable text; image-only scans require text recognition first. Students can read the extracted text and page references in the course’s **Materials** section.

## Student learning tools

- **Personal map:** select **Check my understanding** to compare your prerequisite arrows with the instructor’s map. ConceptPath identifies missing and reversed prerequisites and lists extra connections for review without automatically treating alternative connections as wrong. **Explain differences with AI** asks the local Qwen2.5 tutor for a study explanation.
- **Concept map:** student nodes reflect mastery: green is at least 70%, yellow is developing, red is below 50%, blue is unassessed, and gray means a prerequisite is not mastered. Click a concept to see its mastery, related materials, recent mistakes, a practice option, AI tutor, and recommended next action.
- **Learning path:** select a goal concept to get an ordered route through its instructor-defined prerequisites. Completed, in-progress, and pending steps update from the student’s mastery results. Descriptive links are excluded from prerequisite paths.

## Tutoring

### Local Ollama tutor

Install Ollama in the environment where it will run and make the `qwen2.5:1.5b-instruct` model available:

```sh
ollama pull qwen2.5:1.5b-instruct
```

Leave Ollama running at `127.0.0.1:11434`. ConceptPath uses the Qwen2.5 1.5B Instruct model. It can use matching passages from course materials when answering questions, reviewing mistakes, or drafting quizzes. Local AI answers should be checked against their cited material.

Tutor-generated student practice does not change mastery. Instructors can edit generated question prompts, answer options, correct answers, and explanations before verifying and publishing a tutor draft as a normal course quiz. Explanations remain in the draft review; published quizzes store their questions and answer keys.

Instructors can select **Generate AI progress report** from **Learner results**. The local Qwen2.5 tutor summarizes each enrolled learner’s lifetime quiz totals and topic mastery, including topics not yet assessed. The report is generated on the local Ollama service; it is not sent to a cloud AI service.

## Tests

Run the automated test suites:

```bat
test.bat
```

The Windows JavaFX workflow can be exercised with simulated Ollama responses using `run.bat smoke`. The automated tutor checks use a local simulated Ollama service; they do not require a running model installation.

## Project structure

- `src/main/java/app/domain` — course, concept, quiz, attempt, and user models
- `src/main/java/app/service` and `recommendation` — material reading, mastery, and study recommendations
- `src/main/java/app/persistence` — SQLite storage, materials, migrations, authentication helpers, and backups
- `src/main/java/app/ui` — JavaFX desktop interface
- `src/main/java/app/ai` — Qwen2.5/Ollama tutor integration and review helpers
- `src/test/java` — automated application, persistence, and workflow tests
- `src/main/resources` — database schema and interface styles
- `lib/` — bundled Windows/runtime dependencies and third-party license notices

The Maven configuration is in `pom.xml`.
