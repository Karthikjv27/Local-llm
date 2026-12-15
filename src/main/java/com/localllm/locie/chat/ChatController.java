package com.localllm.locie.chat;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chats")
public class ChatController {

    private final ChatService chats;
    private final ToolCallService toolCalls;
    private final ChatExportService exports;

    public ChatController(ChatService chats, ToolCallService toolCalls, ChatExportService exports) {
        this.chats = chats;
        this.toolCalls = toolCalls;
        this.exports = exports;
    }

    @GetMapping
    public List<ChatSummary> list(@RequestParam(name = "q", required = false) String query,
                                  @RequestParam(name = "archived", defaultValue = "false") boolean archived) {
        return chats.list(query, archived);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ChatDetail create(@Valid @RequestBody CreateChatRequest request) {
        return chats.create(request);
    }

    @GetMapping("/{id}")
    public ChatDetail get(@PathVariable UUID id) {
        return chats.get(id);
    }

    @PatchMapping("/{id}")
    public ChatDetail update(@PathVariable UUID id, @RequestBody UpdateChatRequest request) {
        return chats.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        chats.delete(id);
    }

    @PostMapping(value = "/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<ChatStreamEvent>> send(@PathVariable UUID id,
                                                       @Valid @RequestBody SendMessageRequest request) {
        return chats.streamReply(id, request.content(), request.documents(), request.web(), request.tools());
    }

    @PostMapping(value = "/{id}/regenerate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<ChatStreamEvent>> regenerate(
            @PathVariable UUID id,
            @RequestParam(name = "documents", defaultValue = "true") boolean documents,
            @RequestParam(name = "web", defaultValue = "false") boolean web,
            @RequestParam(name = "tools", defaultValue = "false") boolean tools) {
        return chats.regenerate(id, documents, web, tools);
    }

    /** Stops the reply that is streaming right now, even if this client stopped listening. */
    @PostMapping("/{id}/stop")
    public StopResult stop(@PathVariable UUID id) {
        return new StopResult(chats.stop(id));
    }

    /** Copies the conversation into a new chat that can diverge from this point. */
    @PostMapping("/{id}/fork")
    @ResponseStatus(HttpStatus.CREATED)
    public ChatDetail fork(@PathVariable UUID id,
                           @RequestParam(name = "fromSeq", required = false) Integer fromSeq) {
        return chats.fork(id, fromSeq);
    }

    /** Rewinds the chat: removes this message and everything after it. */
    @DeleteMapping("/{id}/messages/{messageId}")
    public ChatDetail truncate(@PathVariable UUID id, @PathVariable UUID messageId) {
        return chats.truncate(id, messageId);
    }

    @GetMapping("/{id}/stats")
    public ChatStats stats(@PathVariable UUID id) {
        return chats.stats(id);
    }

    /** Runs a command the model proposed. The allowlist is re-checked server-side. */
    @PostMapping("/{id}/tool-calls/{callId}/approve")
    public ToolCallView approve(@PathVariable UUID id, @PathVariable UUID callId) {
        return toolCalls.approve(id, callId);
    }

    @PostMapping("/{id}/tool-calls/{callId}/deny")
    public ToolCallView deny(@PathVariable UUID id, @PathVariable UUID callId) {
        return toolCalls.deny(id, callId);
    }

    /** Streams the model's answer after a command was approved or denied — **SSE**. */
    @PostMapping(value = "/{id}/tool-calls/{callId}/continue", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<ChatStreamEvent>> continueAfterTool(@PathVariable UUID id,
                                                                    @PathVariable UUID callId) {
        return chats.continueAfterTool(id, callId);
    }

    /** Downloads one conversation as Markdown (readable) or JSON (lossless backup). */
    @GetMapping("/{id}/export")
    public ResponseEntity<String> export(@PathVariable UUID id,
                                         @RequestParam(defaultValue = "markdown") String format) {
        boolean json = "json".equalsIgnoreCase(format);
        ChatExport document = json ? exports.json(id) : exports.markdown(id);
        MediaType type = json
                ? MediaType.parseMediaType("application/json;charset=UTF-8")
                : MediaType.parseMediaType("text/markdown;charset=UTF-8");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(document.filename()).build().toString())
                .contentType(type)
                .body(document.body());
    }

    /** Whether a stream was running when the stop request arrived. */
    public record StopResult(boolean stopped) {
    }
}
