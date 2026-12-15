package com.localllm.locie.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class DocumentTextExtractorTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    @Test
    void readsTextFiles() {
        String text = extractor.extract("notes.md", "# Title\nbody".getBytes(StandardCharsets.UTF_8));

        assertThat(text).isEqualTo("# Title\nbody");
    }

    @Test
    void rejectsUnsupportedBinaryAndEmptyFiles() {
        assertThatThrownBy(() -> extractor.extract("image.png", new byte[] {1, 2, 3}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported file type");
        assertThatThrownBy(() -> extractor.extract("blank.txt", "   \n".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No readable text");
        assertThatThrownBy(() -> extractor.extract("binary.txt", new byte[] {'a', 0, 'b'}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("binary");
    }

    @Test
    void readsDocxParagraphsAndLineBreaks() throws Exception {
        String xml = "<w:document><w:body>"
                + "<w:p><w:r><w:t>Hello</w:t></w:r><w:r><w:t> world</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t>Line &amp; two</w:t></w:r></w:p>"
                + "</w:body></w:document>";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        String text = extractor.extract("letter.docx", bytes.toByteArray());

        assertThat(text).contains("Hello world").contains("Line & two");
    }
}
