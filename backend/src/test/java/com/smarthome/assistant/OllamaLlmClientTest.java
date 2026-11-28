package com.smarthome.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smarthome.assistant.AssistantProperties.Llm;
import com.smarthome.assistant.AssistantProperties.Ollama;
import com.smarthome.assistant.LlmClient.Message;
import com.smarthome.assistant.LlmClient.ToolCall;
import com.smarthome.assistant.LlmClient.ToolSpec;
import com.smarthome.assistant.LlmClient.Turn;
import com.smarthome.assistant.LlmUnavailableException.Reason;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** The Ollama client against a local stub that plays back /api/chat replies. No real model is involved. */
class OllamaLlmClientTest {

	private static final String OK = "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello\"},\"done_reason\":\"stop\"}";
	private static final List<ToolSpec> TOOLS = List.of(new ToolSpec("get_current_readings", "Latest readings",
			Map.of("type", "object", "properties", Map.of())));

	private final ObjectMapper mapper = JsonMapper.builder().build();
	private StubModelServer server;

	@BeforeEach
	void start() throws IOException {
		server = new StubModelServer();
	}

	@AfterEach
	void stop() {
		server.close();
	}

	private static Llm llm(int maxOutputTokens) {
		return new Llm("ollama", "", "", maxOutputTokens, 0.2);
	}

	private OllamaLlmClient client(String base, String model, int timeoutMs, int numCtx) {
		return new OllamaLlmClient(llm(700), new Ollama(base, model, timeoutMs, numCtx), mapper);
	}

	private OllamaLlmClient client() {
		return client(server.base(), "test-model:4b", 5000, 16384);
	}

	private static List<Message> ask(String q) {
		return List.of(Message.user(q));
	}

	@Test
	void theRequestUsesTheNativeApiWithThinkingAndStreamingOff() throws Exception {
		server.reply(200, OK);
		assertEquals("Hello", client().complete("system text", ask("hi")));

		assertEquals("/api/chat", server.last().path());
		assertNull(server.last().headers().getFirst("Authorization"));
		JsonNode body = mapper.readTree(server.last().body());
		assertEquals("test-model:4b", body.path("model").asString());
		assertFalse(body.path("stream").asBoolean(true));
		assertFalse(body.path("think").asBoolean(true));
		assertEquals(16384, body.path("options").path("num_ctx").asInt());
		assertEquals(700, body.path("options").path("num_predict").asInt());
		assertEquals(0.2, body.path("options").path("temperature").asDouble(), 1e-9);
		assertEquals("system", body.path("messages").path(0).path("role").asString());
		assertEquals("system text", body.path("messages").path(0).path("content").asString());
		assertEquals("hi", body.path("messages").path(1).path("content").asString());
		assertTrue(body.path("tools").isMissingNode());
	}

	@Test
	void toolCallsAreReadAndSentBackWithTheirResults() throws Exception {
		server.reply(200, "{\"message\":{\"role\":\"assistant\",\"content\":\"\",\"tool_calls\":["
				+ "{\"id\":\"call_abc\",\"function\":{\"index\":0,\"name\":\"get_sensor_statistics\",\"arguments\":{\"period\":\"yesterday\"}}},"
				+ "{\"function\":{\"name\":\"get_current_readings\",\"arguments\":{}}}]}}");
		Turn t = client().completeWithTools("s", ask("average yesterday?"), TOOLS);

		assertEquals(2, t.toolCalls().size());
		assertEquals("call_abc", t.toolCalls().get(0).id());
		assertEquals("yesterday", mapper.readTree(t.toolCalls().get(0).arguments()).path("period").asString());
		assertTrue(t.toolCalls().get(1).id().startsWith("call_"), "a missing id is created");
		JsonNode first = mapper.readTree(server.last().body());
		assertEquals("function", first.path("tools").path(0).path("type").asString());
		assertEquals("get_current_readings", first.path("tools").path(0).path("function").path("name").asString());

		server.reply(200, OK);
		List<Message> conversation = new ArrayList<>(ask("average yesterday?"));
		conversation.add(Message.assistantCalls("", List.of(new ToolCall("call_abc", "get_sensor_statistics", "{\"period\":\"yesterday\"}"))));
		conversation.add(Message.toolResult("call_abc", "get_sensor_statistics", "average 23.9"));
		client().completeWithTools("s", conversation, TOOLS);

		JsonNode sent = mapper.readTree(server.last().body()).path("messages");
		JsonNode call = sent.path(2).path("tool_calls").path(0).path("function");
		assertTrue(call.path("arguments").isObject(), "arguments go back as an object, not as text");
		assertEquals("yesterday", call.path("arguments").path("period").asString());
		assertEquals("tool", sent.path(3).path("role").asString());
		assertEquals("get_sensor_statistics", sent.path(3).path("tool_name").asString());
		assertEquals("average 23.9", sent.path(3).path("content").asString());
	}

	@Test
	void thinkingTextIsNeverPartOfTheAnswer() throws Exception {
		server.reply(200, "{\"message\":{\"role\":\"assistant\",\"thinking\":\"secret reasoning\",\"content\":\"The answer\"}}");
		assertEquals("The answer", client().complete("s", ask("q")));
	}

	@Test
	void httpFailuresBecomeSafeReasons() {
		assertFailure(404, "{\"error\":\"model 'test-model:4b' not found PRIVATE\"}", Reason.MODEL_NOT_FOUND, "OLLAMA_MODEL");
		assertFailure(400, "{\"error\":\"the prompt is longer than the context length currently available PRIVATE\"}", Reason.BAD_RESPONSE,
				"context window");
		assertFailure(500, "{\"error\":\"out of memory PRIVATE\"}", Reason.SERVER_ERROR, "internal error");
		assertFailure(200, "not json PRIVATE", Reason.BAD_RESPONSE, "could not be read");
		assertFailure(200, "{\"error\":\"PRIVATE\"}", Reason.BAD_RESPONSE, "could not be read");
		assertFailure(200, "{\"message\":{\"role\":\"assistant\",\"content\":\"\"}}", Reason.BAD_RESPONSE, "empty answer");
	}

	private void assertFailure(int status, String body, Reason reason, String says) {
		server.reply(status, body);
		LlmUnavailableException e = assertThrows(LlmUnavailableException.class, () -> client().completeWithTools("s", ask("q"), TOOLS));
		assertEquals(reason, e.reason(), e.getMessage());
		assertTrue(e.getMessage().contains(says), e.getMessage());
		assertFalse(e.getMessage().contains("PRIVATE"), "the server's reply is not repeated");
		assertFalse(e.getMessage().contains("127.0.0.1"), "the address is not shown");
	}

	@Test
	void anUnreachableServerSaysToCheckThatOllamaIsRunning() throws IOException {
		int port;
		try (ServerSocket s = new ServerSocket(0)) {
			port = s.getLocalPort();
		}
		LlmUnavailableException e = assertThrows(LlmUnavailableException.class,
				() -> client("http://127.0.0.1:" + port, "m", 3000, 16384).complete("s", ask("q")));
		assertEquals(Reason.NETWORK, e.reason());
		assertTrue(e.getMessage().contains("Check that Ollama is running"), e.getMessage());
		assertFalse(e.getMessage().contains(String.valueOf(port)), e.getMessage());
	}

	@Test
	void aSlowModelTimesOutAtTheConfiguredLimit() {
		server.slowReply(3000, OK);
		long started = System.nanoTime();
		LlmUnavailableException e = assertThrows(LlmUnavailableException.class,
				() -> client(server.base(), "m", 300, 16384).complete("s", ask("q")));
		assertEquals(Reason.TIMEOUT, e.reason());
		assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 2500);
	}

	@Test
	void theAnswerDeadlineShortensTheCallTimeout() {
		server.slowReply(5000, OK);
		LlmClient limited = client(server.base(), "m", 120_000, 16384).withDeadline(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500));
		long started = System.nanoTime();
		LlmUnavailableException e = assertThrows(LlmUnavailableException.class, () -> limited.complete("s", ask("q")));
		assertEquals(Reason.TIMEOUT, e.reason());
		assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 4000);
	}

	@Test
	void aPassedDeadlineSendsNothing() {
		LlmClient late = client().withDeadline(System.nanoTime() - 1);
		LlmUnavailableException e = assertThrows(LlmUnavailableException.class, () -> late.complete("s", ask("q")));
		assertEquals(Reason.TIMEOUT, e.reason());
		assertTrue(server.requests.isEmpty());
	}

	@Test
	void withoutAModelNameItIsNotConfigured() {
		OllamaLlmClient c = client(server.base(), " ", 5000, 16384);
		assertFalse(c.configured());
		assertFalse(c.supportsTools());
		assertTrue(c.notConfiguredReason().contains("OLLAMA_MODEL"));
		assertEquals(Reason.NOT_CONFIGURED, assertThrows(LlmUnavailableException.class, () -> c.complete("s", ask("q"))).reason());
		assertTrue(server.requests.isEmpty());
	}

	@Test
	void anAddressThatIsNotHttpIsRejected() {
		assertEquals(Reason.NOT_CONFIGURED,
				assertThrows(LlmUnavailableException.class, () -> client("file:///etc/passwd", "m", 1000, 16384).complete("s", ask("q"))).reason());
	}

	@Test
	void theOldestHistoryIsLeftOutWhenThePromptWouldNotFit() {
		// (4000 - 700 - 256) tokens * 3 characters = 9132 characters
		OllamaLlmClient c = client(server.base(), "m", 1000, 4000);
		List<Message> messages = new ArrayList<>();
		for (int i = 1; i <= 4; i++) {
			messages.add(Message.user("q" + i + " " + "x".repeat(2000)));
			messages.add(Message.assistant("a" + i + " " + "y".repeat(2000)));
		}
		messages.add(Message.user("current question"));
		messages.add(Message.assistantCalls("", List.of(new ToolCall("c1", "t", "{}"))));
		messages.add(Message.toolResult("c1", "t", "result"));

		List<Message> kept = c.fit("system", messages, List.of());

		assertEquals(7, kept.size(), "the two newest exchanges, then the question, the tool call and its result");
		assertTrue(kept.get(0).content().startsWith("q3 "));
		assertEquals("current question", kept.get(4).content());
		assertEquals("result", kept.get(6).content());
		assertEquals(11, messages.size(), "the caller's list is not changed");
	}

	@Test
	void theQuestionItselfIsNeverDroppedAndASmallPromptIsUntouched() {
		OllamaLlmClient small = client(server.base(), "m", 1000, 1000);
		List<Message> oversized = List.of(Message.user("old"), Message.assistant("old"), Message.user("z".repeat(9000)));
		assertEquals(1, small.fit("system", oversized, List.of()).size());
		List<Message> normal = List.of(Message.user("old"), Message.assistant("old"), Message.user("new"));
		assertEquals(3, client().fit("system", normal, TOOLS).size());
	}

}
