CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    email TEXT NOT NULL COLLATE NOCASE UNIQUE,
    role TEXT NOT NULL CHECK(role IN ('STUDENT', 'INSTRUCTOR')),
    password_hash TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS courses (
    id INTEGER PRIMARY KEY,
    instructor_id INTEGER NOT NULL REFERENCES users(id),
    title TEXT NOT NULL,
    UNIQUE(instructor_id, title)
);

CREATE TABLE IF NOT EXISTS concepts (
    course_id INTEGER NOT NULL REFERENCES courses(id),
    id INTEGER NOT NULL,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    x REAL,
    y REAL,
    PRIMARY KEY(course_id, id)
);

CREATE TABLE IF NOT EXISTS concept_links (
    id INTEGER PRIMARY KEY,
    course_id INTEGER NOT NULL,
    source_id INTEGER NOT NULL,
    target_id INTEGER NOT NULL,
    phrase TEXT NOT NULL,
    prerequisite INTEGER NOT NULL CHECK(prerequisite IN (0, 1)),
    FOREIGN KEY(course_id, source_id) REFERENCES concepts(course_id, id),
    FOREIGN KEY(course_id, target_id) REFERENCES concepts(course_id, id)
);

CREATE TABLE IF NOT EXISTS enrollments (
    student_id INTEGER REFERENCES users(id),
    course_id INTEGER REFERENCES courses(id),
    PRIMARY KEY(student_id, course_id)
);

CREATE TABLE IF NOT EXISTS maps (
    id INTEGER PRIMARY KEY,
    student_id INTEGER NOT NULL,
    course_id INTEGER NOT NULL,
    UNIQUE(student_id, course_id),
    UNIQUE(id, course_id),
    FOREIGN KEY(student_id, course_id) REFERENCES enrollments(student_id, course_id)
);

CREATE TABLE IF NOT EXISTS map_nodes (
    map_id INTEGER NOT NULL,
    course_id INTEGER NOT NULL,
    concept_id INTEGER NOT NULL,
    x REAL,
    y REAL,
    PRIMARY KEY(map_id, concept_id),
    FOREIGN KEY(map_id, course_id) REFERENCES maps(id, course_id),
    FOREIGN KEY(course_id, concept_id) REFERENCES concepts(course_id, id)
);

CREATE TABLE IF NOT EXISTS map_links (
    id INTEGER PRIMARY KEY,
    map_id INTEGER NOT NULL,
    source_id INTEGER NOT NULL,
    target_id INTEGER NOT NULL,
    phrase TEXT NOT NULL,
    prerequisite INTEGER NOT NULL CHECK(prerequisite IN (0, 1)),
    FOREIGN KEY(map_id, source_id) REFERENCES map_nodes(map_id, concept_id),
    FOREIGN KEY(map_id, target_id) REFERENCES map_nodes(map_id, concept_id)
);

CREATE TABLE IF NOT EXISTS quizzes (
    id INTEGER PRIMARY KEY,
    course_id INTEGER NOT NULL,
    concept_id INTEGER NOT NULL,
    title TEXT NOT NULL,
    archived INTEGER NOT NULL CHECK(archived IN (0, 1)),
    FOREIGN KEY(course_id, concept_id) REFERENCES concepts(course_id, id)
);

CREATE TABLE IF NOT EXISTS questions (
    id INTEGER PRIMARY KEY,
    quiz_id INTEGER NOT NULL REFERENCES quizzes(id),
    position INTEGER NOT NULL,
    prompt TEXT NOT NULL,
    correct_option INTEGER NOT NULL,
    UNIQUE(quiz_id, position)
);

CREATE TABLE IF NOT EXISTS question_options (
    question_id INTEGER REFERENCES questions(id),
    position INTEGER NOT NULL,
    text TEXT NOT NULL,
    PRIMARY KEY(question_id, position)
);

CREATE TABLE IF NOT EXISTS attempts (
    id INTEGER PRIMARY KEY,
    student_id INTEGER NOT NULL REFERENCES users(id),
    quiz_id INTEGER NOT NULL REFERENCES quizzes(id),
    concept_title TEXT NOT NULL,
    correct INTEGER NOT NULL,
    total INTEGER NOT NULL CHECK(total>0 AND correct>=0 AND correct<=total),
    submitted_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS attempt_answers (
    attempt_id INTEGER REFERENCES attempts(id),
    position INTEGER NOT NULL,
    selected_index INTEGER NOT NULL,
    prompt TEXT NOT NULL,
    selected_answer TEXT NOT NULL,
    correct_answer TEXT NOT NULL,
    is_correct INTEGER NOT NULL CHECK(is_correct IN (0, 1)),
    PRIMARY KEY(attempt_id, position)
);
