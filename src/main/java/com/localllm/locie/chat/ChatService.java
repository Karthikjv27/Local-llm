package com.localllm.locie.chat;

import com.localllm.locie.common.ChatNotFoundException;
import com.localllm.locie.common.MessageNotFoundException;
import com.localllm.locie.model.LlmProvider;
import com.localllm.locie.rag.RagService;
import com.localllm.locie.search.WebSearchService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

/**
 * Conversation storage plus streamed generation. Replies are persisted only after the stream
 * finishes, fails or is stopped, so a message in the database always matches what the user saw.
 */
@Slf4j
@Service
public class ChatService {

    private static final int TITLE_LIMIT = 60;
    private static final int TOOL_OUTPUT_LIMIT = 4_000;
    private static final String DEFAULT_TITLE = "New chat";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ChatRepository chats;
    private final MessageRepository messages;
    private final LlmProvider llm;
    private final ActiveStreams activeStreams;
    private final ToolRunner toolRunner;
    private final ToolCallService toolCalls;
    private final RagService rag;
    private final WebSearchService webSearch;
    private final int contextTokens;
    private final int historyLimit;
    private final boolean toolsEnabled;
    /** Ollama's capabilities for a model are stable while it is installed, so one probe is enough. */
    private final Map<String, Boolean> toolCapable = new ConcurrentHashMap<>();

    public ChatService(ChatRepository chats, MessageRepository messages, LlmProvider llm,
                       ActiveStreams activeStreams, ToolRunner toolRunner, ToolCallService toolCalls,
                       RagService rag, WebSearchService webSearch,
                       @Value("${locie.chat.context-tokens:4096}") int contextTokens,
                       @Value("${locie.chat.history-limit:40}") int historyLimit,
                       @Value("${locie.chat.tools-enabled:false}") boolean toolsEnabled) {
        this.chats = chats;
        this.messages = messages;
        this.llm = llm;
        this.activeStreams = activeStreams;
        this.toolRunner = toolRunner;
        this.toolCalls = toolCalls;
        this.rag = rag;
        this.webSearch = webSearch;
        this.contextTokens = contextTokens;
        this.historyLimit = historyLimit;
        this.toolsEnabled = toolsEnabled;
    }

    /**
     * Tools are only offered when the build enables them and the model itself supports tool calls.
     * Ollama answers 400 when a non-tool model (for example llama3) receives a tools payload, and a
     * model that supports tools gets the approval UI's proposal flow.
     */
    List<LlmProvider.Tool> offeredTools(String model, boolean useTools) {
        if (!toolsEnabled || !useTools || !supportsTools(model)) {
            return List.of();
        }
        return toolRunner.tools();
    }

    private boolean supportsTools(String model) {
        return toolCapable.computeIfAbsent(model, name -> {
            try {
                LlmProvider.Detail detail = llm.show(name);
                return detail != null && detail.capabilities() != null
                        && detail.capabilities().contains("tools");
            } catch (RuntimeException ex) {
                log.warn("could not read the capabilities of {}: {}", name, ex.toString());
                return false;
            }
        });
    }

    @Transactional(readOnly = true)
    public List<ChatSummary> list(String query, boolean archived) {
        boolean blank = query == null || query.isBlank();
        List<Chat> found = archived
                ? (blank
                        ? chats.findByArchivedTrueOrderByUpdatedAtDesc()
                        : chats.findByArchivedTrueAndTitleContainingIgnoreCaseOrderByUpdatedAtDesc(query.trim()))
                : (blank
                        ? chats.findByArchivedFalseOrderByPinnedDescUpdatedAtDesc()
                        : chats.search(query.trim()));
        return found.stream().map(ChatSummary::from).toList();
    }

    @Transactional
    public ChatDetail create(CreateChatRequest request) {
        Chat chat = new Chat();
        chat.setTitle(request.title() == null || request.title().isBlank() ? DEFAULT_TITLE : request.title().trim());
        chat.setModel(request.model());
        chat.setSystemPrompt(blankToNull(request.systemPrompt()));
        return detail(chats.saveAndFlush(chat));
    }

    @Transactional(readOnly = true)
    public ChatDetail get(UUID id) {
        return detail(requireChat(id));
    }

    @Transactional
    public ChatDetail update(UUID id, UpdateChatRequest request) {
        Chat chat = requireChat(id);
        if (request.title() != null && !request.title().isBlank()) {
            chat.setTitle(request.title().trim());
        }
        if (request.model() != null && !request.model().isBlank()) {
            chat.setModel(request.model());
        }
        if (request.systemPrompt() != null) {
            chat.setSystemPrompt(blankToNull(request.systemPrompt()));
        }
        if (request.pinned() != null) {
            chat.setPinned(request.pinned());
        }
        if (request.archived() != null) {
            chat.setArchived(request.archived());
        }
        return detail(chats.saveAndFlush(chat));
    }

    @Transactional
    public void delete(UUID id) {
        chats.delete(requireChat(id));
    }

    /**
     * Persists the user's message, then streams the reply as SSE events: {@code token} chunks, a
     * final {@code done} carrying the stored message (with token counts and tok/s), or {@code error}.
     */
    public Flux<ServerSentEvent<ChatStreamEvent>> streamReply(UUID chatId, String content,
                                                              boolean useDocuments, boolean webSearchEnabled,
                                                              boolean useTools) {
        Chat chat = requireChat(chatId);
        String model = chat.getModel();

        Message userMessage = new Message();
        userMessage.setChat(chat);
        userMessage.setRole(MessageRole.USER);
        userMessage.setContent(content);
        userMessage.setSeq(nextSeq(chatId));
        messages.save(userMessage);
        chats.touch(chatId, Instant.now());

        if (DEFAULT_TITLE.equals(chat.getTitle())) {
            chat.setTitle(titleFrom(content));
            chats.save(chat);
        }

        Retrieval retrieval = buildRetrieval(
                contextWindow(chat).prompt(), content, useDocuments, webSearchEnabled);
        return stream(chat, model, retrieval.prompt(), retrieval.sources(), offeredTools(model, useTools));
    }

    /**
     * Drops the trailing reply and generates a new one from the same prompt. Refuses when the chat
     * does not currently end with a reply, so a failed regenerate cannot delete a user message.
     */
    public Flux<ServerSentEvent<ChatStreamEvent>> regenerate(UUID chatId, boolean useDocuments,
                                                             boolean webSearchEnabled, boolean useTools) {
        Chat chat = requireChat(chatId);
        List<Message> history = messages.findByChatIdOrderBySeqAsc(chatId);
        if (history.isEmpty() || history.get(history.size() - 1).getRole() != MessageRole.ASSISTANT) {
            throw new IllegalArgumentException("The last message is not a reply");
        }

        List<Message> dropped = new ArrayList<>();
        int index = history.size() - 1;
        while (index >= 0 && history.get(index).getRole() == MessageRole.ASSISTANT) {
            dropped.add(history.get(index));
            index--;
        }
        if (index < 0) {
            throw new IllegalArgumentException("Nothing to regenerate");
        }

        // Decided before the messages go: a proposal made by the reply being replaced must not
        // outlive it as a still-actionable card.
        toolCalls.discard(chatId, ids(dropped));
        dropped.forEach(messages::delete);

        chats.touch(chatId, Instant.now());
        // The remaining message is the prompt being regenerated; retrieval uses it as the query.
        String question = history.get(index).getContent();
        Retrieval retrieval = buildRetrieval(
                contextWindow(chat).prompt(), question, useDocuments, webSearchEnabled);
        return stream(chat, chat.getModel(), retrieval.prompt(), retrieval.sources(),
                offeredTools(chat.getModel(), useTools));
    }

    /** Signals the reply currently streaming in this chat to stop; false when nothing is running. */
    @Transactional(readOnly = true)
    public boolean stop(UUID id) {
        requireChat(id);
        return activeStreams.stop(id);
    }

    /**
     * Copies the conversation up to {@code fromSeq} (inclusive, default everything) into a new chat,
     * so the user can explore a different continuation without losing the original.
     */
    @Transactional
    public ChatDetail fork(UUID id, Integer fromSeq) {
        Chat source = requireChat(id);
        int limit = fromSeq == null ? Integer.MAX_VALUE : fromSeq;

        Chat copy = new Chat();
        copy.setTitle(source.getTitle() + " (fork)");
        copy.setModel(source.getModel());
        copy.setSystemPrompt(source.getSystemPrompt());
        Chat saved = chats.saveAndFlush(copy);

        for (Message original : messages.findByChatIdOrderBySeqAsc(id)) {
            if (original.getSeq() > limit) {
                break;
            }
            Message clone = new Message();
            clone.setChat(saved);
            clone.setSeq(original.getSeq());
            clone.setRole(original.getRole());
            clone.setContent(original.getContent());
            clone.setModel(original.getModel());
            clone.setPromptTokens(original.getPromptTokens());
            clone.setCompletionTokens(original.getCompletionTokens());
            clone.setLatencyMs(original.getLatencyMs());
            clone.setTokensPerSec(original.getTokensPerSec());
            clone.setError(original.getError());
            clone.setCancelled(original.isCancelled());
            messages.save(clone);
        }
        return detail(saved);
    }

    /** Deletes a message and everything after it, so the conversation can be rewound. */
    @Transactional
    public ChatDetail truncate(UUID chatId, UUID messageId) {
        Chat chat = requireChat(chatId);
        Message target = messages.findById(messageId)
                .orElseThrow(() -> new MessageNotFoundException("Message " + messageId + " not found"));
        if (!target.getChat().getId().equals(chatId)) {
            throw new MessageNotFoundException("Message " + messageId + " is not part of this chat");
        }
        int fromSeq = target.getSeq();
        List<Message> doomed = messages.findByChatIdOrderBySeqAsc(chatId).stream()
                .filter(message -> message.getSeq() >= fromSeq)
                .toList();
        // The tool_calls foreign key nulls message_id on delete, so the proposals of the rewound
        // turns are removed first; otherwise they would survive as cards for a conversation the
        // model no longer has.
        toolCalls.discard(chatId, ids(doomed));
        doomed.forEach(messages::delete);
        chats.touch(chatId, Instant.now());
        return detail(chat);
    }

    /** Totals and averages over this conversation's stored messages. */
    @Transactional(readOnly = true)
    public ChatStats stats(UUID id) {
        requireChat(id);
        return ChatStats.from(id, messages.findByChatIdOrderBySeqAsc(id));
    }

    /**
     * Continues the conversation after a proposed command was approved or denied, showing the model
     * what was decided and (when approved) what the command printed.
     */
    public Flux<ServerSentEvent<ChatStreamEvent>> continueAfterTool(UUID chatId, UUID callId) {
        Chat chat = requireChat(chatId);
        // Claims the outcome first: a second click (or a raced request) is rejected here rather than
        // appending another answer.
        toolCalls.claimForContinuation(chatId, callId);
        ToolCall call = toolCalls.require(chatId, callId);

        List<Map<String, Object>> prompt = new ArrayList<>(contextWindow(chat).prompt());
        prompt.add(toolRequestMessage(call));
        prompt.add(toolResultMessage(call));
        // No tools on the continuation: one approval covers one command, so the model answers
        // instead of proposing another round. The passages were already in the prompt this
        // conversation started from, so the continuation cites nothing new.
        return stream(chat, chat.getModel(), prompt, List.of(), List.of());
    }

    /**
     * Reads a tool call that a model printed as plain text: {@code {"name": "run_command",
     * "arguments": {"command_id": "tasklist"}}}, optionally inside a fenced code block. Returns
     * null when the text is an ordinary answer or a different kind of JSON.
     */
    static LlmProvider.ToolCall parseTextToolCall(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.strip();
        if (text.startsWith("```")) {
            int newline = text.indexOf('\n');
            if (newline < 0) {
                return null;
            }
            text = text.substring(newline + 1).strip();
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3).strip();
            }
        }
        if (!text.startsWith("{") || !text.endsWith("}")) {
            return null;
        }
        try {
            JsonNode root = JSON.readTree(text);
            JsonNode function = root.has("function") ? root.path("function") : root;
            String name = function.path("name").asText("");
            if (!ToolRunner.TOOL_NAME.equals(name)) {
                return null;
            }
            JsonNode arguments = function.path("arguments");
            if (arguments.isTextual()) {
                arguments = JSON.readTree(arguments.asText());
            }
            if (!arguments.isObject()) {
                return null;
            }
            String commandId = arguments.path("command_id").asText("").strip();
            if (commandId.isEmpty()) {
                return null;
            }
            Map<String, Object> parsed = new java.util.LinkedHashMap<>();
            parsed.put("command_id", commandId);
            JsonNode args = arguments.path("args");
            if (args.isTextual() && !args.asText().isBlank()) {
                parsed.put("args", args.asText());
            }
            return new LlmProvider.ToolCall(name, parsed);
        } catch (Exception ex) {
            return null;
        }
    }

    private static Map<String, Object> toolRequestMessage(ToolCall call) {
        Map<String, Object> arguments = new java.util.LinkedHashMap<>();
        arguments.put("command_id", call.getCommandId());
        if (call.getArgs() != null) {
            arguments.put("args", call.getArgs());
        }
        return Map.of(
                "role", "assistant",
                "content", "",
                "tool_calls", List.of(Map.of("function",
                        Map.of("name", ToolRunner.TOOL_NAME, "arguments", arguments))));
    }

    private static Map<String, Object> toolResultMessage(ToolCall call) {
        String body = switch (call.getStatus()) {
            case DENIED -> "The user denied this command. Nothing was executed.";
            case FAILED -> "The command could not run: "
                    + (call.getError() == null ? "unknown error" : call.getError());
            default -> "command: " + call.getCommandId()
                    + (call.getArgs() == null ? "" : " " + call.getArgs())
                    + "\nstatus: " + (call.getExitCode() == null ? "unknown" : "exit " + call.getExitCode())
                    + "\n\n" + (call.getOutput() == null ? "(no output)" : limit(call.getOutput()));
        };
        return Map.of("role", "tool", "tool_name", ToolRunner.TOOL_NAME, "content", body);
    }

    /** Command output is trimmed before it reaches the prompt, so one command cannot eat the window. */
    private static String limit(String output) {
        return output.length() <= TOOL_OUTPUT_LIMIT
                ? output
                : output.substring(0, TOOL_OUTPUT_LIMIT) + "\n… (truncated)";
    }

    /** Streams a reply for an already-built prompt and persists the result. */
    private Flux<ServerSentEvent<ChatStreamEvent>> stream(Chat chat, String model,
                                                          List<Map<String, Object>> prompt,
                                                          List<MessageSource> sources,
                                                          List<LlmProvider.Tool> tools) {
        UUID chatId = chat.getId();
        return Flux.defer(() -> {
            ActiveStreams.Registration registration = activeStreams.register(chatId);
            StringBuilder answer = new StringBuilder();
            AtomicReference<LlmProvider.Chunk> finalChunk = new AtomicReference<>();
            // Ollama sends tool calls on their own frame, before the final timing frame, so they
            // are collected from every chunk instead of only the done one.
            AtomicReference<List<LlmProvider.ToolCall>> proposed = new AtomicReference<>(List.of());
            AtomicBoolean saved = new AtomicBoolean(false);
            // Small local models often write a tool call as plain JSON text instead of Ollama's
            // native tool_calls frame. While tools are offered, text that could be such a call is
            // held back and only sent (or turned into a proposal card) once the reply ends.
            AtomicBoolean holding = new AtomicBoolean(!tools.isEmpty());
            AtomicBoolean wasToolCall = new AtomicBoolean(false);
            long startedAt = System.nanoTime();

            return llm.stream(model, prompt, tools)
                    // A stop request flips this flag; the upstream call is then cancelled here, so
                    // Stop works even when the browser never aborts its own request.
                    .takeWhile(chunk -> !registration.stopped())
                    .doOnNext(chunk -> {
                        if (chunk.done()) {
                            finalChunk.set(chunk);
                        }
                        if (!chunk.toolCalls().isEmpty()) {
                            proposed.set(chunk.toolCalls());
                        }
                    })
                    .mapNotNull(chunk -> {
                        String text = chunk.content();
                        if (text == null || text.isEmpty()) {
                            return null;
                        }
                        answer.append(text);
                        if (holding.get()) {
                            String lead = answer.toString().stripLeading();
                            if (lead.isEmpty() || lead.startsWith("{") || lead.startsWith("```")) {
                                return null;
                            }
                            holding.set(false);
                            return sse("token", ChatStreamEvent.token(answer.toString()));
                        }
                        return sse("token", ChatStreamEvent.token(text));
                    })
                    .publishOn(Schedulers.boundedElastic())
                    .concatWith(Flux.defer(() -> {
                        if (!saved.compareAndSet(false, true)) {
                            return Flux.empty();
                        }
                        List<ServerSentEvent<ChatStreamEvent>> events = new ArrayList<>();
                        boolean heldBack = holding.getAndSet(false);
                        if (!registration.stopped() && !tools.isEmpty() && proposed.get().isEmpty()) {
                            LlmProvider.ToolCall textCall = parseTextToolCall(answer.toString());
                            if (textCall != null) {
                                proposed.set(List.of(textCall));
                                wasToolCall.set(true);
                                // The proposal card takes the place of the raw JSON text.
                                answer.setLength(0);
                            }
                        }
                        MessageView stored = registration.stopped()
                                ? persistStopped(chat, model, answer.toString(), sources)
                                : persistAnswer(chat, model, answer.toString(), finalChunk.get(), startedAt, sources);

                        if (heldBack && !wasToolCall.get() && !registration.stopped()
                                && !answer.isEmpty()) {
                            events.add(sse("token", ChatStreamEvent.token(answer.toString())));
                        }
                        if (!registration.stopped() && !proposed.get().isEmpty()) {
                            // Recorded before the user sees them, so a refresh cannot lose a proposal.
                            toolCalls.record(chat, stored.id(), proposed.get()).stream()
                                    .map(view -> sse("tool", ChatStreamEvent.tool(view)))
                                    .forEach(events::add);
                        }
                        events.add(sse("done", ChatStreamEvent.done(stored)));
                        return Flux.fromIterable(events);
                    }))
                    .onErrorResume(ex -> {
                        if (saved.compareAndSet(false, true)) {
                            persistFailure(chat, model, answer.toString(), ex);
                        }
                        log.warn("streaming reply failed for chat {}: {}", chatId, ex.toString());
                        return Flux.just(sse("error", ChatStreamEvent.error(messageOf(ex))));
                    })
                    // The browser aborts the fetch when the user presses Stop. Reactor cancels
                    // upstream, so the partial answer is written off the cancelling thread.
                    .doOnCancel(() -> Schedulers.boundedElastic().schedule(() -> {
                        if (saved.compareAndSet(false, true)) {
                            persistStopped(chat, model, answer.toString(), sources);
                            log.info("reply for chat {} stopped after {} characters", chatId, answer.length());
                        }
                    }))
                    .doFinally(signal -> registration.close());
        });
    }

    private MessageView persistAnswer(Chat chat, String model, String content,
                                      LlmProvider.Chunk finalChunk, long startedAtNanos,
                                      List<MessageSource> sources) {
        int latencyMs = (int) ((System.nanoTime() - startedAtNanos) / 1_000_000);
        Integer promptTokens = finalChunk == null ? null : finalChunk.promptEvalCount();
        Integer completionTokens = finalChunk == null ? null : finalChunk.evalCount();
        Duration evalDuration = finalChunk == null ? null : finalChunk.evalDuration();
        BigDecimal rate = tokenRate(completionTokens, evalDuration);

        Message message = new Message();
        message.setChat(chat);
        message.setRole(MessageRole.ASSISTANT);
        message.setContent(content);
        message.setModel(model);
        message.setSeq(nextSeq(chat.getId()));
        message.setPromptTokens(promptTokens);
        message.setCompletionTokens(completionTokens);
        message.setLatencyMs(latencyMs);
        message.setTokensPerSec(rate);
        message.setSources(sources == null ? List.of() : sources);
        Message stored = messages.save(message);

        log.info("assistant reply saved for chat {}: {} tokens at {} tok/s (ollama eval_duration {} ms, "
                        + "load {} ms, wall clock {} ms)",
                chat.getId(), completionTokens, rate,
                evalDuration == null ? null : evalDuration.toMillis(),
                finalChunk == null || finalChunk.loadDuration() == null ? null : finalChunk.loadDuration().toMillis(),
                latencyMs);
        return MessageView.from(stored);
    }

    private void persistFailure(Chat chat, String model, String partial, Throwable error) {
        Message message = new Message();
        message.setChat(chat);
        message.setRole(MessageRole.ASSISTANT);
        message.setContent(partial == null ? "" : partial);
        message.setModel(model);
        message.setSeq(nextSeq(chat.getId()));
        message.setError(messageOf(error));
        messages.save(message);
    }

    /** Keeps what was generated before the user pressed Stop, marked so it is not mistaken for a failure. */
    private MessageView persistStopped(Chat chat, String model, String partial,
                                       List<MessageSource> sources) {
        Message message = new Message();
        message.setChat(chat);
        message.setRole(MessageRole.ASSISTANT);
        message.setContent(partial == null ? "" : partial);
        message.setModel(model);
        message.setSeq(nextSeq(chat.getId()));
        message.setCancelled(true);
        message.setSources(sources == null ? List.of() : sources);
        return MessageView.from(messages.save(message));
    }

    /**
     * Exactly Ollama's own counters: {@code eval_count} tokens produced in {@code eval_duration}.
     * No wall-clock estimate and no small-sample guard - the numbers come straight from the daemon.
     */
    private static BigDecimal tokenRate(Integer evalCount, Duration evalDuration) {
        if (evalCount == null || evalCount <= 0 || evalDuration == null
                || evalDuration.isZero() || evalDuration.isNegative()) {
            return null;
        }
        double seconds = evalDuration.toNanos() / 1_000_000_000.0;
        return BigDecimal.valueOf(evalCount / seconds).setScale(2, RoundingMode.HALF_UP);
    }

    private static ServerSentEvent<ChatStreamEvent> sse(String event, ChatStreamEvent data) {
        return ServerSentEvent.<ChatStreamEvent>builder().event(event).data(data).build();
    }

    /** Builds the prompt for one turn: web results first, then local passages, both after the system prompt. */
    Retrieval buildRetrieval(List<Map<String, Object>> prompt, String question,
                             boolean useDocuments, boolean useWebSearch) {
        Retrieval retrieval = withWebSearch(prompt, question, useWebSearch);
        return withRetrieval(retrieval.prompt(), question, useDocuments, retrieval.sources());
    }

    /** Adds web results as a system block; a failed search leaves the prompt exactly as it was. */
    Retrieval withWebSearch(List<Map<String, Object>> prompt, String question, boolean enabled) {
        if (!enabled) {
            return new Retrieval(prompt, List.of());
        }
        return webSearch.contextFor(question)
                .map(context -> {
                    List<Map<String, Object>> enriched = insertSystemBlock(prompt, context.text());
                    List<MessageSource> sources = context.results().stream()
                            .map(result -> new MessageSource(result.url(), 0, 0))
                            .toList();
                    return new Retrieval(enriched, sources);
                })
                .orElse(new Retrieval(prompt, List.of()));
    }

    /**
     * Puts the passages closest to the question in front of the conversation, directly after the
     * chat's own system prompt so the user's instructions keep priority. Nothing indexed, nothing
     * relevant, or an embedding model that is down all leave the prompt exactly as it was.
     */
    Retrieval withRetrieval(List<Map<String, Object>> prompt, String question) {
        return withRetrieval(prompt, question, true, List.of());
    }

    Retrieval withRetrieval(List<Map<String, Object>> prompt, String question, boolean enabled,
                            List<MessageSource> existingSources) {
        if (!enabled) {
            return new Retrieval(prompt, existingSources);
        }
        return rag.contextFor(question)
                .map(context -> {
                    List<Map<String, Object>> enriched = insertSystemBlock(prompt, context.text());
                    List<MessageSource> sources = new ArrayList<>(existingSources);
                    context.snippets().forEach(snippet ->
                            sources.add(new MessageSource(snippet.path(), snippet.ordinal(), snippet.score())));
                    return new Retrieval(enriched, List.copyOf(sources));
                })
                .orElse(new Retrieval(prompt, existingSources));
    }

    private static List<Map<String, Object>> insertSystemBlock(List<Map<String, Object>> prompt, String text) {
        List<Map<String, Object>> enriched = new ArrayList<>(prompt);
        int at = !enriched.isEmpty() && "system".equals(enriched.getFirst().get("role")) ? 1 : 0;
        enriched.add(at, Map.of("role", "system", "content", text));
        return enriched;
    }

    /** A prompt for one turn, and the files retrieval contributed to it (recorded with the reply). */
    record Retrieval(List<Map<String, Object>> prompt, List<MessageSource> sources) {
    }

    private ContextBudget.Window contextWindow(Chat chat) {
        return contextWindow(chat, messages.findByChatIdOrderBySeqAsc(chat.getId()));
    }

    /** Applies the message-count cut, then lets the token budget decide what actually fits. */
    private ContextBudget.Window contextWindow(Chat chat, List<Message> history) {
        List<Message> recent = history.size() > historyLimit
                ? history.subList(history.size() - historyLimit, history.size())
                : history;
        return ContextBudget.fit(chat.getSystemPrompt(), recent, contextTokens);
    }

    private ChatDetail detail(Chat chat) {
        List<Message> history = messages.findByChatIdOrderBySeqAsc(chat.getId());
        ContextBudget.Window window = contextWindow(chat, history);
        List<MessageView> messagesView = history.stream().map(MessageView::from).toList();
        return new ChatDetail(
                chat.getId(),
                chat.getTitle(),
                chat.getModel(),
                chat.getSystemPrompt(),
                chat.isPinned(),
                chat.isArchived(),
                chat.getCreatedAt(),
                chat.getUpdatedAt(),
                window.view(),
                messagesView,
                toolCalls.list(chat.getId()));
    }

    private static List<UUID> ids(List<Message> messages) {
        return messages.stream().map(Message::getId).toList();
    }

    private int nextSeq(UUID chatId) {
        return messages.findTopByChatIdOrderBySeqDesc(chatId).map(message -> message.getSeq() + 1).orElse(1);
    }

    private Chat requireChat(UUID id) {
        return chats.findById(id).orElseThrow(() -> new ChatNotFoundException("Chat " + id + " not found"));
    }

    private static String titleFrom(String content) {
        String compact = content.strip().replaceAll("\\s+", " ");
        return compact.length() <= TITLE_LIMIT ? compact : compact.substring(0, TITLE_LIMIT) + "…";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String messageOf(Throwable error) {
        String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
