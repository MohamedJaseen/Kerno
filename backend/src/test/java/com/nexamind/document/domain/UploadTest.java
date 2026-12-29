package com.nexamind.document.domain;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadTest {
    @Test
    void callersCannotChangeValidatedBytes() {
        byte[] source = {65};
        Upload upload = Upload.validate("notes.txt", source);
        source[0] = 66;
        upload.content()[0] = 67;
        assertThat(upload.content()).containsExactly(65);
    }

    @Test
    void validatesTextAndHashesTheOriginalBytes() {
        Upload upload = Upload.validate("Notes.MD", "abc".getBytes(StandardCharsets.UTF_8));
        assertThat(upload.mediaType()).isEqualTo("text/plain");
        assertThat(upload.checksum()).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void rejectsPathsUnexpectedTypesAndInvalidContent() {
        for (String name : new String[]{"../file.md", "C:\\notes.txt", "bad\nname.txt", "script.html", "fake.pdf"}) {
            assertThatThrownBy(() -> Upload.validate(name, new byte[]{65})).isInstanceOf(Upload.Invalid.class);
        }
        for (byte[] bytes : new byte[][]{new byte[0], new byte[]{0}, new byte[]{(byte)0xff}, new byte[8388609]}) {
            assertThatThrownBy(() -> Upload.validate("file.txt", bytes)).isInstanceOf(Upload.Invalid.class);
        }
    }
}
