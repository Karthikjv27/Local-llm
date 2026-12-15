package com.localllm.locie.rag;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded file into plain text for indexing.
 *
 * <p>Text and code files are read directly, PDF goes through PDFBox, and DOCX is read from the
 * {@code word/document.xml} part of the zip. Anything else is refused with a clear message rather
 * than indexed as garbage.
 */
@Component
public class DocumentTextExtractor {

    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            "txt", "md", "markdown", "rst", "csv", "tsv", "json", "xml", "yml", "yaml", "properties",
            "log", "html", "htm", "css", "js", "jsx", "ts", "tsx", "py", "java", "kt", "sql", "sh",
            "gradle", "toml", "adoc");

    /** Keeps one upload from filling the prompt and the embedding requests with megabytes. */
    static final int MAX_TEXT_CHARS = 400_000;

    public String extract(String filename, byte[] bytes) {
        String extension = extensionOf(filename);
        String text = switch (extension) {
            case "pdf" -> fromPdf(bytes);
            case "docx" -> fromDocx(bytes);
            default -> {
                if (!TEXT_EXTENSIONS.contains(extension)) {
                    throw new IllegalArgumentException(
                            "Unsupported file type" + (extension.isEmpty() ? "" : " ." + extension)
                                    + ". Use text, code, Markdown, PDF or DOCX.");
                }
                yield new String(bytes, StandardCharsets.UTF_8);
            }
        };
        if (text.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("The file looks binary, not text.");
        }
        String cleaned = text.strip();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("No readable text found in " + filename);
        }
        return cleaned.length() <= MAX_TEXT_CHARS ? cleaned : cleaned.substring(0, MAX_TEXT_CHARS);
    }

    private static String fromPdf(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            return new PDFTextStripper().getText(document);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read the PDF: " + ex.getMessage());
        }
    }

    private static String fromDocx(byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if ("word/document.xml".equals(entry.getName())) {
                    String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                    String withBreaks = xml
                            .replaceAll("</w:p>", "\n")
                            .replaceAll("<w:tab[^>]*/>", "\t")
                            .replaceAll("<w:br[^>]*/>", "\n");
                    return unescapeXml(withBreaks.replaceAll("<[^>]+>", ""));
                }
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read the DOCX: " + ex.getMessage());
        }
        throw new IllegalArgumentException("The DOCX file has no document body");
    }

    private static String extensionOf(String filename) {
        String name = filename == null ? "" : filename.strip();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String unescapeXml(String text) {
        return text
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }
}
