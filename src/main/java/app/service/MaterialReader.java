package app.service;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

public final class MaterialReader {
  private MaterialReader() {}

  public static final class InvalidDocument extends IllegalArgumentException {
    private InvalidDocument(String message) {
      super(message);
    }
  }

  public record Passage(String filename, int page, int part, String text) {
    public String source() {
      return filename
          + (filename.toLowerCase(Locale.ROOT).endsWith(".pdf")
              ? " · page " + page
              : " · section " + part);
    }
  }

  private static final int MAX_TEXT = 600000;
  private static final String LIMIT = "Choose a shorter file with up to 600,000 characters.";

  public static List<Passage> read(Path file) throws IOException {
    String name = file.getFileName().toString(), lower = name.toLowerCase(Locale.ROOT);
    if (!Files.isRegularFile(file) || Files.size(file) > 10 * 1024 * 1024)
      throw new InvalidDocument("Choose a file up to 10 MB.");
    if (name.matches("(?s).*\\p{Cntrl}.*")) throw new InvalidDocument("Please rename this file.");
    List<Passage> result = new ArrayList<>();
    if (lower.endsWith(".pdf")) {
      try (var doc = Loader.loadPDF(file.toFile())) {
        if (doc.isEncrypted() || !doc.getCurrentAccessPermission().canExtractContent())
          throw new InvalidDocument("Choose an unprotected PDF.");
        if (doc.getNumberOfPages() > 200)
          throw new InvalidDocument("Choose a PDF with up to 200 pages.");
        PDFTextStripper strip =
            new PDFTextStripper() {
              int count = 0;

              @Override
              protected void writePage() throws IOException {
                var original = output;
                var page = new java.io.StringWriter();
                output = page;
                try {
                  super.writePage();
                } finally {
                  output = original;
                }
                count += page.getBuffer().length();
                if (count > MAX_TEXT) throw new InvalidDocument(LIMIT);
                split(result, name, getCurrentPageNo(), page.toString());
              }
            };
        strip.writeText(doc, Writer.nullWriter());
      }
    } else if (lower.endsWith(".md") || lower.endsWith(".txt")) {
      String text = Files.readString(file);
      if (text.length() > MAX_TEXT) throw new InvalidDocument(LIMIT);
      if (text.contains("\0")) throw new InvalidDocument("Choose a UTF-8 text file.");
      split(result, name, 1, text);
    } else throw new InvalidDocument("Choose a PDF, TXT or Markdown file.");
    if (result.isEmpty())
      throw new InvalidDocument("No readable text found. Use a document with selectable text.");
    return List.copyOf(result);
  }

  private static void split(List<Passage> out, String name, int page, String text) {
    text = text.replace("\ufeff", "").replaceAll("[\\p{Z}\\s]+", " ").strip();
    int part = 1;
    for (int i = 0; i < text.length(); ) {
      int end = Math.min(text.length(), i + 630);
      if (end < text.length()) {
        int boundary = text.lastIndexOf(". ", end - 1);
        if (boundary < i + 310) boundary = text.lastIndexOf(' ', end - 1);
        if (boundary > i + 310) end = boundary + 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
      }
      out.add(new Passage(name, page, part++, text.substring(i, end).strip()));
      i = end;
    }
  }
}
