package com.localllm.locie.chat;

import com.localllm.locie.common.ChatNotFoundException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Renders a conversation as a download.
 *
 * <p>Markdown is the readable copy; JSON is the lossless archive (including sources, errors,
 * cancellation and stats) that a future import can read back.
 */
@Service
public class ChatExportService {

    private final ChatRepository chats;
    private final MessageRepository messages;
    private final ObjectMapper mapper;

    public ChatExportService(ChatRepository chats, MessageRepository messages, ObjectMapper mapper) {
        this.chats = chats;
        this.messages = messages;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ChatExport markdown(UUID id) {
        Chat chat = requireChat(id);
        List<Message> history = messages.findByChatIdOrderBySeqAsc(id);

        StringBuilder markdown = new StringBuilder();
        markdown.append("# ").append(chat.getTitle()).append("\n\n");
        markdown.append("- **Model:** `").append(chat.getModel()).append("`\n");
        markdown.append("- **Created:** ").append(chat.getCreatedAt()).append("\n");
        markdown.append("- **Messages:** ").append(history.size()).append("\n\n---\n\n");

        for (Message message : history) {
            if (message.getRole() == MessageRole.USER) {
                markdown.append("### You\n\n");
            } else {
                markdown.append("### Assistant");
                if (message.getModel() != null && !message.getModel().isBlank()) {
                    markdown.append(" · `").append(message.getModel()).append('`');
                }
                markdown.append("\n\n");
            }

            String text = message.getContent() == null ? "" : message.getContent();
            markdown.append(text.isBlank() ? "_(empty)_" : text.strip()).append("\n\n");

            if (message.getError() != null) {
                markdown.append("> ").append(message.getError()).append("\n\n");
            }
            if (message.isCancelled()) {
                markdown.append("_Stopped by user._\n\n");
            }

            List<String> stats = stats(MessageView.from(message));
            if (!stats.isEmpty()) {
                markdown.append("<sub>").append(String.join(" · ", stats)).append("</sub>\n\n");
            }
        }
        return new ChatExport(fileName(chat.getTitle(), "md"), markdown.toString());
    }

    @Transactional(readOnly = true)
    public ChatExport json(UUID id) {
        Chat chat = requireChat(id);
        List<Message> history = messages.findByChatIdOrderBySeqAsc(id);

        Map<String, Object> document = new LinkedHashMap<>();
        document.put("format", "locie-chat/v1");
        document.put("title", chat.getTitle());
        document.put("model", chat.getModel());
        document.put("systemPrompt", chat.getSystemPrompt());
        document.put("createdAt", chat.getCreatedAt());
        document.put("updatedAt", chat.getUpdatedAt());

        List<Map<String, Object>> exported = new ArrayList<>();
        for (Message message : history) {
            MessageView view = MessageView.from(message);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("role", view.role());
            entry.put("content", view.content());
            entry.put("model", view.model());
            entry.put("createdAt", view.createdAt());
            entry.put("cancelled", view.cancelled());
            entry.put("error", view.error());
            entry.put("sources", view.sources());
            entry.put("promptTokens", view.promptTokens());
            entry.put("completionTokens", view.completionTokens());
            entry.put("latencyMs", view.latencyMs());
            entry.put("tokensPerSec", view.tokensPerSec());
            exported.add(entry);
        }
        document.put("messages", exported);

        String body;
        try {
            body = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(document);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Could not render the chat as JSON", ex);
        }
        return new ChatExport(fileName(chat.getTitle(), "json"), body);
    }

    private static List<String> stats(MessageView view) {
        List<String> stats = new ArrayList<>();
        if (view.completionTokens() != null) {
            stats.add(view.completionTokens() + " tokens");
        }
        if (view.tokensPerSec() != null) {
            stats.add(view.tokensPerSec() + " tok/s");
        }
        if (view.latencyMs() != null) {
            stats.add(view.latencyMs() + " ms");
        }
        return stats;
    }

    private Chat requireChat(UUID id) {
        return chats.findById(id).orElseThrow(() -> new ChatNotFoundException("Chat " + id + " not found"));
    }

    private static String fileName(String title, String extension) {
        String base = title == null ? "" : title
                .replaceAll("[^A-Za-z0-9._-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isBlank()) {
            base = "chat";
        }
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }
        return base + "." + extension;
    }
}
