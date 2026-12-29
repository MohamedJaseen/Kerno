package com.nexamind.document.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

public record Upload(String filename, String mediaType, String checksum, byte[] content) {
    public Upload { content = content.clone(); }
    @Override public byte[] content() { return content.clone(); }
    public int size() { return content.length; }

    public static class Invalid extends RuntimeException {
        Invalid(String reason) { super(reason); }
    }

    public static Upload validate(String name, byte[] bytes) {
        if (name == null || name.isBlank() || name.length() > 240 || name.contains("/") || name.contains("\\")
            || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new Invalid("Invalid filename");
        }
        if (bytes.length == 0 || bytes.length > 8 * 1024 * 1024) {
            throw new Invalid("Upload a nonempty file up to 8 MiB");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        String mime;
        if (lower.endsWith(".pdf") && bytes.length >= 5 &&
            new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
            mime = "application/pdf";
        } else if (lower.endsWith(".txt") || lower.endsWith(".md")) {
            try {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if (text.isBlank() || text.indexOf('\0') >= 0) throw new Invalid("Invalid text");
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
}
