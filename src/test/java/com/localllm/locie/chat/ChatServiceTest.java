package com.localllm.locie.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.localllm.locie.model.LlmProvider;
import com.localllm.locie.rag.RagContext;
import com.localllm.locie.rag.RagService;
import com.localllm.locie.rag.RagSnippet;
import com.localllm.locie.search.SearchResult;
import com.localllm.locie.search.WebSearchContext;
import com.localllm.locie.search.WebSearchService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import reactor.core.publisher.Flux;

/** Rewind and regenerate must take the proposals of the discarded turns with them. */
class ChatServiceTest {

    private final ChatRepository chats = mock(ChatRepository.class);
    private final MessageRepository messages = mock(MessageRepository.class);
    private final LlmProvider llm = mock(LlmProvider.class);
    private final ActiveStreams activeStreams = mock(ActiveStreams.class);
    private final ToolRunner toolRunner = mock(ToolRunner.class);
    private final ToolCallService toolCalls = mock(ToolCallService.class);
    private final RagService rag = mock(RagService.class);
    private final WebSearchService webSearch = mock(WebSearchService.class);
    private final ChatService service = new ChatService(
            chats, messages, llm, activeStreams, toolRunner, toolCalls, rag, webSearch, 4096, 40, false);

    private final Chat chat = new Chat();

    @BeforeEach
    void setUp() {
        chat.setId(UUID.randomUUID());
        chat.setTitle("tool check");
        chat.setModel("qwen2.5-coder:3b");
        when(chats.findById(chat.getId())).thenReturn(Optional.of(chat));
        when(toolCalls.list(chat.getId())).thenReturn(List.of());
        when(llm.stream(any(), any(), any())).thenReturn(Flux.empty());
    }

    @Test
    void rewindingDropsTheProposalsMadeByTheRemovedTurns() {
        Message question = message(1, MessageRole.USER);
        Message proposalTurn = message(2, MessageRole.ASSISTANT);
        Message followUp = message(3, MessageRole.USER);
        when(messages.findByChatIdOrderBySeqAsc(chat.getId()))
                .thenReturn(List.of(question, proposalTurn, followUp));
        when(messages.findById(proposalTurn.getId())).thenReturn(Optional.of(proposalTurn));

        service.truncate(chat.getId(), proposalTurn.getId());

        // Proposals first: their message_id is nulled by the foreign key once the message is gone.
        InOrder order = inOrder(toolCalls, messages);
        order.verify(toolCalls).discard(chat.getId(), List.of(proposalTurn.getId(), followUp.getId()));
        order.verify(messages).delete(proposalTurn);
        order.verify(messages).delete(followUp);
        verify(messages, never()).delete(question);
    }

    @Test
    void regeneratingDropsTheProposalsMadeByTheReplacedReply() {
        Message question = message(1, MessageRole.USER);
        Message reply = message(2, MessageRole.ASSISTANT);
        when(messages.findByChatIdOrderBySeqAsc(chat.getId())).thenReturn(List.of(question, reply));

        service.regenerate(chat.getId(), true, false, false);

        InOrder order = inOrder(toolCalls, messages);
        order.verify(toolCalls).discard(chat.getId(), List.of(reply.getId()));
        order.verify(messages).delete(reply);
        verify(messages, never()).delete(question);
    }

    @Test
    void regeneratingWithNothingToReplaceChangesNothing() {
        Message reply = message(1, MessageRole.ASSISTANT);
        when(messages.findByChatIdOrderBySeqAsc(chat.getId())).thenReturn(List.of(reply));

        assertThatThrownBy(() -> service.regenerate(chat.getId(), true, false, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nothing to regenerate");
        verify(toolCalls, never()).discard(any(), any());
        verify(messages, never()).delete(any());
    }

    @Test
    void retrievedContextIsInsertedAfterTheSystemPrompt() {
        List<Map<String, Object>> prompt = List.of(
                Map.of("role", "system", "content", "be brief"),
                Map.of("role", "user", "content", "where is the config?"));
        RagSnippet snippet = new RagSnippet(UUID.randomUUID(), "a.md", 2, 0.912, "alpha");
        when(rag.contextFor("where is the config?"))
                .thenReturn(Optional.of(new RagContext("CONTEXT", List.of(snippet))));

        ChatService.Retrieval retrieval = service.withRetrieval(prompt, "where is the config?");
        List<Map<String, Object>> enriched = retrieval.prompt();

        assertThat(enriched).hasSize(3);
        assertThat(enriched.get(0).get("content")).isEqualTo("be brief");
        assertThat(enriched.get(1).get("content")).isEqualTo("CONTEXT");
        assertThat(enriched.get(2).get("content")).isEqualTo("where is the config?");
        // The passages travel with the prompt, so the reply can cite them.
        assertThat(retrieval.sources()).containsExactly(new MessageSource("a.md", 2, 0.912));
        // The caller's list is copied, not mutated.
        assertThat(prompt).hasSize(2);
    }

    @Test
    void withoutRetrievalThePromptIsLeftExactlyAsItWas() {
        List<Map<String, Object>> prompt = List.of(Map.of("role", "user", "content", "hi"));
        when(rag.contextFor("hi")).thenReturn(Optional.empty());

        ChatService.Retrieval retrieval = service.withRetrieval(prompt, "hi");
        assertThat(retrieval.prompt()).isSameAs(prompt);
        assertThat(retrieval.sources()).isEmpty();
    }

    @Test
    void toolsNeedAnOptInAndAModelThatSupportsThem() {
        ChatService enabled = new ChatService(
                chats, messages, llm, activeStreams, toolRunner, toolCalls, rag, webSearch, 4096, 40, true);
        when(llm.show("qwen2.5-coder:3b")).thenReturn(new LlmProvider.Detail(
                null, null, null, null, List.of("completion", "tools"), null, null, Map.of()));
        when(llm.show("llama3:latest")).thenReturn(new LlmProvider.Detail(
                null, null, null, null, List.of("completion"), null, null, Map.of()));
        LlmProvider.Tool tool = new LlmProvider.Tool("run_command", "desc", Map.of());
        when(toolRunner.tools()).thenReturn(List.of(tool));

        assertThat(enabled.offeredTools("qwen2.5-coder:3b", false)).isEmpty();
        assertThat(enabled.offeredTools("llama3:latest", true)).isEmpty();
        assertThat(enabled.offeredTools("qwen2.5-coder:3b", true)).containsExactly(tool);
        assertThat(service.offeredTools("qwen2.5-coder:3b", true)).isEmpty();
    }

    @Test
    void webResultsAreInsertedAfterTheSystemPromptAndCited() {
        List<Map<String, Object>> prompt = List.of(
                Map.of("role", "system", "content", "be brief"),
                Map.of("role", "user", "content", "who won?"));
        when(webSearch.contextFor("who won?")).thenReturn(Optional.of(new WebSearchContext(
                "WEB", List.of(new SearchResult("Final", "https://example.com/final", "score")))));

        ChatService.Retrieval retrieval = service.withWebSearch(prompt, "who won?", true);

        assertThat(retrieval.prompt()).hasSize(3);
        assertThat(retrieval.prompt().get(0).get("content")).isEqualTo("be brief");
        assertThat(retrieval.prompt().get(1).get("content")).isEqualTo("WEB");
        assertThat(retrieval.sources()).containsExactly(new MessageSource("https://example.com/final", 0, 0));
    }

    @Test
    void retrievalFlagsTurnBothContextsOff() {
        List<Map<String, Object>> prompt = List.of(Map.of("role", "user", "content", "hi"));

        ChatService.Retrieval retrieval = service.buildRetrieval(prompt, "hi", false, false);

        assertThat(retrieval.prompt()).isSameAs(prompt);
        assertThat(retrieval.sources()).isEmpty();
        verify(rag, never()).contextFor(any());
        verify(webSearch, never()).contextFor(any());
    }

    @Test
    void textFormToolCallIsParsedAndOtherJsonIsNot() {
        assertThat(ChatService.parseTextToolCall(
                "{\"name\": \"run_command\", \"arguments\": {\"command_id\": \"tasklist\", \"args\": {}}}"))
                .isEqualTo(new LlmProvider.ToolCall("run_command", Map.of("command_id", "tasklist")));
        assertThat(ChatService.parseTextToolCall(
                "```json\n{\"name\":\"run_command\",\"arguments\":{\"command_id\":\"ollama-show\",\"args\":\"llama3:latest\"}}\n```"))
                .isEqualTo(new LlmProvider.ToolCall(
                        "run_command", Map.of("command_id", "ollama-show", "args", "llama3:latest")));
        assertThat(ChatService.parseTextToolCall("{\"name\":\"other_tool\",\"arguments\":{\"command_id\":\"tasklist\"}}"))
                .isNull();
        assertThat(ChatService.parseTextToolCall("{\"name\":\"run_command\",\"arguments\":{}}")).isNull();
        assertThat(ChatService.parseTextToolCall("{\"answer\": 42}")).isNull();
        assertThat(ChatService.parseTextToolCall("plain answer")).isNull();
    }

    private Message message(int seq, MessageRole role) {
        Message message = new Message();
        message.setId(UUID.randomUUID());
        message.setChat(chat);
        message.setSeq(seq);
        message.setRole(role);
        message.setContent(role == MessageRole.USER ? "are any models loaded?" : "");
        return message;
    }
}
