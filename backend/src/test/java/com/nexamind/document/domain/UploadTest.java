package com.nexamind.document.domain;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadTest {
    private static final Upload.Limit LIMIT = new Upload.Limit(8388608);

    @Test
    void callersCannotChangeValidatedBytes() {
        byte[] source = {65};
        Upload upload = Upload.validate("notes.txt", source, LIMIT);
        source[0] = 66;
        upload.content()[0] = 67;
        assertThat(upload.content()).containsExactly(65);
    }

    @Test
    void validatesTextAndHashesTheOriginalBytes() {
        Upload upload = Upload.validate("Notes.MD", "abc".getBytes(StandardCharsets.UTF_8), LIMIT);
        assertThat(upload.mediaType()).isEqualTo("text/plain");
        assertThat(upload.checksum()).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void rejectsPathsUnexpectedTypesAndInvalidContent() {
        for (String name : new String[]{"../file.md", "C:\\notes.txt", "bad\nname.txt", "script.html", "fake.pdf",
                "C:notes.txt", ".txt", " notes.txt", "dir\\file.txt"}) {
            assertThatThrownBy(() -> Upload.validate(name, new byte[]{65}, LIMIT)).isInstanceOf(Upload.Invalid.class);
        }
        for (byte[] bytes : new byte[][]{new byte[0], new byte[]{0}, new byte[]{(byte)0xff}, new byte[8388609]}) {
            assertThatThrownBy(() -> Upload.validate("file.txt", bytes, LIMIT)).isInstanceOf(Upload.Invalid.class);
        }
    }

    @Test
    void respectsConfiguredSizeAndWorkerCeiling() {
        var limit = new Upload.Limit(2);
        assertThat(Upload.validate("note.txt", new byte[]{65,66}, limit).size()).isEqualTo(2);
        assertThatThrownBy(() -> Upload.validate("note.txt", new byte[]{65,66,67}, limit))
            .isInstanceOf(Upload.Invalid.class);
        for (long size : new long[]{0, -1, 8388609}) {
            assertThatThrownBy(() -> new Upload.Limit(size)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsTruncatedPdfsAndBinaryOrDisguisedText() {
        for (String pdf : new String[]{"%PDF-1.7\n", "%PDF-1.4\nstartxref\n9999999\n%%EOF", "%PDF-fake\n%%EOF",
                "%PDF-1.4\nfake\nstartxref\n9\n%%EOF"}) {
            assertThatThrownBy(() -> Upload.validate("report.pdf", pdf.getBytes(StandardCharsets.US_ASCII), LIMIT))
                .isInstanceOf(Upload.Invalid.class);
        }
        for (String text : new String[]{"\uFEFF  \n", "%PDF-1.7\nfake", "a\u0001b"}) {
            assertThatThrownBy(() -> Upload.validate("note.txt", text.getBytes(StandardCharsets.UTF_8), LIMIT))
                .isInstanceOf(Upload.Invalid.class);
        }
    }
}
