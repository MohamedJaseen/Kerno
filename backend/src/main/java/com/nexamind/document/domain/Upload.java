package com.nexamind.document.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public record Upload(String filename, String mediaType, String checksum, byte[] content) {
    private static final Pattern PDF_HEADER = Pattern.compile("%PDF-(?:1\\.[0-7]|2\\.0)[\\r\\n]");
    private static final Pattern PDF_END = Pattern.compile("startxref\\s+(\\d{1,10})\\s+%%EOF\\s*\\z");

    public record Limit(long bytes) {
        public Limit {
            // The worker reads at most 8 MiB per original.
            if (bytes < 1 || bytes > 8 * 1024 * 1024) {
                throw new IllegalArgumentException("DOCUMENT_MAX_BYTES must be between 1 and 8388608");
            }
        }
    }

    public Upload { content = content.clone(); }
    @Override public byte[] content() { return content.clone(); }
    public int size() { return content.length; }

    public static class Invalid extends RuntimeException {
        Invalid(String reason) { super(reason); }
    }

    public static Upload validate(String name, byte[] bytes, Limit limit) {
        if (name == null || name.isBlank() || name.length() > 240 || name.contains("/") || name.contains("\\")
            || name.contains(":") || name.startsWith(".") || !name.equals(name.strip())
            || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new Invalid("Invalid filename");
        }
        if (bytes.length == 0 || bytes.length > limit.bytes()) {
            throw new Invalid("Upload a nonempty file up to " + limit.bytes() + " bytes");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        String mime;
        if (lower.endsWith(".pdf")) {
            checkPdf(bytes);
            mime = "application/pdf";
        } else if (lower.endsWith(".txt") || lower.endsWith(".md")) {
            try {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if (text.startsWith("\uFEFF")) text = text.substring(1);
                if (text.isBlank() || text.stripLeading().startsWith("%PDF-")
                    || text.chars().anyMatch(c -> Character.isISOControl(c) && "\n\r\t\f".indexOf(c) < 0)) {
                    throw new Invalid("Invalid text");
                }
            } catch (CharacterCodingException e) {
                throw new Invalid("Text files must use UTF-8");
            }
            mime = "text/plain";
        } else {
            throw new Invalid("Supported formats: PDF, TXT and Markdown");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return new Upload(name, mime, HexFormat.of().formatHex(digest), bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // Cheap format checks before storage. The worker opens and validates the actual pages.
    private static void checkPdf(byte[] bytes) {
        String header = new String(bytes, 0, Math.min(10, bytes.length), StandardCharsets.US_ASCII);
        int tail = Math.max(0, bytes.length - 1024);
        var end = PDF_END.matcher(new String(bytes, tail, bytes.length - tail, StandardCharsets.US_ASCII));
        if (!PDF_HEADER.matcher(header).lookingAt() || !end.find()) {
            throw new Invalid("Invalid or incomplete PDF");
        }
        long offset = Long.parseLong(end.group(1));
        if (offset < 9 || offset >= tail + end.start()) throw new Invalid("Invalid PDF cross-reference offset");
        // Conventional PDFs use an xref table. Newer ones can point to an indirect stream object.
        String reference = new String(bytes, (int) offset, Math.min(64, bytes.length - (int) offset),
            StandardCharsets.US_ASCII);
        if (!reference.startsWith("xref") && !reference.matches("(?s)\\d+\\s+\\d+\\s+obj\\b.*")) {
            throw new Invalid("Invalid PDF cross-reference");
        }
    }
}
