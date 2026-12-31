package io.github.seadmustafa.citedrag.ingestion;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

enum FileKind {
  PDF("application/pdf"),
  WORD("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
  MARKDOWN("text/markdown");

  final String mediaType;

  FileKind(String mediaType) { this.mediaType = mediaType; }

  static FileKind of(String mediaType) {
    for (var kind : values()) if (kind.mediaType.equals(mediaType)) return kind;
    throw new IllegalArgumentException(mediaType);
  }

  /** Decided by the content and the name together. What the browser says about the type is not trusted. Null when it is none of them. */
  static FileKind recognise(String name, byte[] content) {
    var ending = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    return switch (ending) {
      case "pdf" -> startsWith(content, "%PDF-") ? PDF : null;
      case "docx" -> startsWith(content, "PK\u0003\u0004") ? WORD : null;
      case "md", "markdown", "txt" -> isText(content) ? MARKDOWN : null;
      default -> null;
    };
  }

  private static boolean startsWith(byte[] content, String start) {
    return content.length >= start.length() && new String(content, 0, start.length(), StandardCharsets.ISO_8859_1).equals(start);
  }

  private static boolean isText(byte[] content) {
    for (var b : content) if (b == 0) return false;
    try {
      StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content));
      return true;
    } catch (CharacterCodingException e) { return false; }
  }
}
