package com.smarthome.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.smarthome.assistant.AssistantProperties.Embedding;
import com.smarthome.assistant.AssistantProperties.Llm;
import com.smarthome.assistant.LlmUnavailableException.Reason;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The optional HTTP embedding client against a throwaway local server that speaks the OpenAI embeddings format.
 */
class HttpModelClientsTest {

	private static final String KEY = "sk-test-key-do-not-leak-0123456789";
	private final ObjectMapper mapper = JsonMapper.builder().build();
	private HttpServer server;
	private volatile int status = 200;
	private volatile String reply = "";
	private volatile long delayMs = 0;
	private final AtomicReference<String> path = new AtomicReference<>();
	private final AtomicReference<String> body = new AtomicReference<>();
	private final AtomicReference<com.sun.net.httpserver.Headers> headers = new AtomicReference<>();

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			path.set(ex.getRequestURI().getPath());
			body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			headers.set(ex.getRequestHeaders());
			if (delayMs > 0) {
				try {
					Thread.sleep(delayMs);
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
				}
			}
			byte[] out = reply.getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().add("Content-Type", "application/json");
			try {
				ex.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
				if (out.length > 0) {
					ex.getResponseBody().write(out);
				}
			} catch (IOException ignored) {
				// the client gave up (timeout test)
			}
			ex.close();
		});
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	// ---- embeddings ----------------------------------------------------------------------------

	private HttpEmbeddingClient embeddings(String model) {
		return new HttpEmbeddingClient(new Embedding("openai", base() + "/v1", "", model, 5), new Llm("openai", "", KEY, 300, 0.1), mapper);
	}

	@Test
	void embeddingsAreReturnedInInputOrderEvenIfTheServerShufflesThem() throws Exception {
		reply = "{\"data\":[{\"index\":1,\"embedding\":[0.0,1.0]},{\"index\":0,\"embedding\":[1.0,0.0]}]}";
		List<float[]> v = embeddings("embed-small").embed(List.of("first", "second"));
		assertEquals(2, v.size());
		assertEquals(1.0f, v.get(0)[0]);
		assertEquals(1.0f, v.get(1)[1]);
		assertEquals("/v1/embeddings", path.get());
		assertEquals("Bearer " + KEY, headers.get().getFirst("Authorization"), "falls back to the LLM key");
		JsonNode req = mapper.readTree(body.get());
		assertEquals("embed-small", req.get("model").asString());
		assertEquals(2, req.get("input").size());
		assertEquals("openai:embed-small", embeddings("embed-small").modelId());
	}

	@Test
	void embeddingFailuresAreSafeToo() {
		reply = "{\"data\":[{\"index\":0,\"embedding\":[1.0]}]}";
		LlmUnavailableException wrongCount = assertThrows(LlmUnavailableException.class, () -> embeddings("m").embed(List.of("a", "b")));
		assertEquals(Reason.BAD_RESPONSE, wrongCount.reason());
		assertEquals(Reason.NOT_CONFIGURED, assertThrows(LlmUnavailableException.class, () -> embeddings("").embed(List.of("a"))).reason());
		status = 401;
		LlmUnavailableException auth = assertThrows(LlmUnavailableException.class, () -> embeddings("m").embed(List.of("a")));
		assertEquals(Reason.AUTH, auth.reason());
		assertNotNull(auth.getMessage());
	}
}
