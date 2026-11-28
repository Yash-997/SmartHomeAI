package com.smarthome.assistant;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.smarthome.assistant.AssistantProperties.Llm;
import com.smarthome.assistant.AssistantProperties.Ollama;
import com.smarthome.assistant.LlmUnavailableException.Reason;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * A local model served by Ollama, through its native {@code POST /api/chat}. The native endpoint is used (not the
 * OpenAI-compatible one) because the context window can be set per request. Replies are not streamed (the assistant checks
 * a whole answer before showing it) and thinking is off. Prompts and replies are never logged.
 */
public class OllamaLlmClient implements LlmClient {

	private static final Logger log = LoggerFactory.getLogger(OllamaLlmClient.class);
	private static final String WHAT = "Ollama server";

	/** A deliberately low estimate of characters per token, so prompts are trimmed early rather than late. */
	static final int CHARS_PER_TOKEN = 3;
	/** Tokens kept free for the chat template around the messages. */
	private static final int TEMPLATE_MARGIN_TOKENS = 256;
	/** With less time than this left there is no point in starting a call. */
	private static final long MIN_CALL_NANOS = TimeUnit.SECONDS.toNanos(1);

	private final Llm llm;
	private final Ollama cfg;
	private final ObjectMapper mapper;
	private final Long deadlineNanos;

	public OllamaLlmClient(Llm llm, Ollama cfg, ObjectMapper mapper) {
		this(llm, cfg, mapper, null);
	}

	private OllamaLlmClient(Llm llm, Ollama cfg, ObjectMapper mapper, Long deadlineNanos) {
		this.llm = llm;
		this.cfg = cfg;
		this.mapper = mapper;
		this.deadlineNanos = deadlineNanos;
	}

	@Override
	public LlmClient withDeadline(long deadline) {
		return new OllamaLlmClient(llm, cfg, mapper, deadline);
	}

	@Override
	public String provider() {
		return "ollama";
	}

	@Override
	public String model() {
		return cfg.model() == null ? "" : cfg.model().trim();
	}

	private String base() {
		return cfg.baseUrl() == null ? "" : cfg.baseUrl().trim();
	}

	@Override
	public String notConfiguredReason() {
		if (model().isEmpty()) {
			return "No model name is set (OLLAMA_MODEL).";
		}
		return base().isEmpty() ? "No Ollama address is set (OLLAMA_BASE_URL)." : "";
	}

	@Override
	public boolean configured() {
		return notConfiguredReason().isEmpty();
	}

	@Override
	public boolean supportsTools() {
		return configured();
	}

	@Override
	public String complete(String system, List<Message> messages) throws LlmUnavailableException {
		String text = chat(system, messages, List.of()).text();
		if (text == null || text.isBlank()) {
			throw new LlmUnavailableException(Reason.BAD_RESPONSE, "The language model returned an empty answer.");
		}
		return text;
	}

	@Override
	public Turn completeWithTools(String system, List<Message> messages, List<ToolSpec> tools) throws LlmUnavailableException {
		Turn t = chat(system, messages, tools);
		if ((t.text() == null || t.text().isBlank()) && !t.wantsTools()) {
			throw new LlmUnavailableException(Reason.BAD_RESPONSE, "The language model returned an empty answer.");
		}
		return t;
	}

	// ---- request -----------------------------------------------------------------------------------

	private Turn chat(String system, List<Message> messages, List<ToolSpec> tools) throws LlmUnavailableException {
		if (!configured()) {
			throw new LlmUnavailableException(Reason.NOT_CONFIGURED, "The language model is not configured. " + notConfiguredReason());
		}
		java.net.URI uri = ModelHttp.uri(base(), "/api/chat", WHAT);
		String body = body(system, fit(system, messages, tools), tools);
		Duration timeout = callTimeout();
		long started = System.nanoTime();
		ModelHttp.Response r;
		try {
			r = ModelHttp.postJson(uri, Map.of(), body, timeout, WHAT);
		} catch (LlmUnavailableException e) {
			log.warn("Ollama request failed: {} after {} ms", e.reason(), millisSince(started));
			if (e.reason() == Reason.NETWORK) {
				throw new LlmUnavailableException(Reason.NETWORK, e.getMessage() + " Check that Ollama is running.");
			}
			throw e;
		}
		if (r.status() / 100 != 2) {
			log.warn("Ollama request failed: HTTP {} after {} ms", r.status(), millisSince(started));
			throw failure(r);
		}
		return parse(r.body(), millisSince(started));
	}

	/** The configured per-call limit, or what is left until the answer's deadline if that is less. */
	private Duration callTimeout() throws LlmUnavailableException {
		Duration limit = Duration.ofMillis(Math.max(1, cfg.timeoutMs()));
		if (deadlineNanos == null) {
			return limit;
		}
		long left = deadlineNanos - System.nanoTime();
		if (left < MIN_CALL_NANOS) {
			throw new LlmUnavailableException(Reason.TIMEOUT, "There was no time left for the language model to answer this request.");
		}
		Duration remaining = Duration.ofNanos(left);
		return remaining.compareTo(limit) < 0 ? remaining : limit;
	}

	/**
	 * Leaves out the oldest earlier turns until the prompt is estimated to fit the context window. Only turns before the
	 * current question are dropped: the question, its sources, the tool calls and their results are always sent. The stored
	 * conversation is not changed.
	 */
	List<Message> fit(String system, List<Message> messages, List<ToolSpec> tools) {
		long budget = (long) Math.max(0, cfg.numCtx() - llm.maxOutputTokens() - TEMPLATE_MARGIN_TOKENS) * CHARS_PER_TOKEN;
		long size = system.length() + (tools.isEmpty() ? 0 : mapper.writeValueAsString(tools).length());
		int question = -1;
		for (int i = 0; i < messages.size(); i++) {
			size += chars(messages.get(i));
			if ("user".equals(messages.get(i).role())) {
				question = i;
			}
		}
		int drop = 0;
		while (size > budget && drop < question) {
			size -= chars(messages.get(drop++));
			while (drop < question && !"user".equals(messages.get(drop).role())) {
				size -= chars(messages.get(drop++));              // keep history starting with a user turn
			}
		}
		if (drop > 0) {
			log.info("Left {} earlier messages out of the prompt to fit the {}-token context", drop, cfg.numCtx());
		}
		return messages.subList(drop, messages.size());
	}

	private static long chars(Message m) {
		long n = m.content() == null ? 0 : m.content().length();
		if (m.toolCalls() != null) {
			for (ToolCall c : m.toolCalls()) {
				n += c.name().length() + (c.arguments() == null ? 0 : c.arguments().length());
			}
		}
		return n;
	}

	private String body(String system, List<Message> messages, List<ToolSpec> tools) {
		List<Map<String, Object>> all = new ArrayList<>();
		all.add(Map.of("role", "system", "content", system));
		for (Message m : messages) {
			Map<String, Object> o = new LinkedHashMap<>();
			o.put("role", m.role());
			o.put("content", m.content() == null ? "" : m.content());
			if ("tool".equals(m.role())) {
				o.put("tool_name", m.toolName() == null ? "" : m.toolName());
			} else if (m.toolCalls() != null && !m.toolCalls().isEmpty()) {
				List<Map<String, Object>> calls = new ArrayList<>();
				for (ToolCall c : m.toolCalls()) {
					calls.add(Map.of("id", c.id(), "function", Map.of("name", c.name(), "arguments", arguments(c.arguments()))));
				}
				o.put("tool_calls", calls);
			}
			all.add(o);
		}
		Map<String, Object> options = new LinkedHashMap<>();
		options.put("num_ctx", cfg.numCtx());
		options.put("num_predict", llm.maxOutputTokens());
		options.put("temperature", llm.temperature());
		Map<String, Object> req = new LinkedHashMap<>();
		req.put("model", model());
		req.put("messages", all);
		if (!tools.isEmpty()) {
			req.put("tools", tools.stream().map(t -> Map.of("type", "function", "function",
					Map.of("name", t.name(), "description", t.description(), "parameters", t.parameters()))).toList());
		}
		req.put("stream", false);
		req.put("think", false);
		req.put("options", options);
		return mapper.writeValueAsString(req);
	}

	/** Ollama wants tool arguments as a JSON object; the assistant keeps them as JSON text. */
	private Object arguments(String json) {
		try {
			Object v = mapper.readValue(json == null || json.isBlank() ? "{}" : json, Map.class);
			return v == null ? Map.of() : v;
		} catch (RuntimeException e) {
			return Map.of();
		}
	}

	// ---- response ----------------------------------------------------------------------------------

	/** Ollama's error text is only inspected here; it is never logged or shown. */
	private static LlmUnavailableException failure(ModelHttp.Response r) {
		if (r.status() == 404) {
			return new LlmUnavailableException(Reason.MODEL_NOT_FOUND,
					"Ollama could not find the configured model or address. Pull the model named in OLLAMA_MODEL and check OLLAMA_BASE_URL.");
		}
		if (r.status() == 400 && r.body() != null && r.body().contains("context length")) {
			return new LlmUnavailableException(Reason.BAD_RESPONSE, "The question and its data are too long for the model's context window.");
		}
		if (r.status() >= 500) {
			return new LlmUnavailableException(Reason.SERVER_ERROR, "The Ollama server reported an internal error (it may be out of memory).");
		}
		return LlmUnavailableException.fromStatus(r.status(), WHAT);
	}

	/** Only {@code content} and {@code tool_calls} are used; any {@code thinking} text is ignored. */
	private Turn parse(String json, long millis) throws LlmUnavailableException {
		try {
			JsonNode root = mapper.readTree(json);
			JsonNode message = root.path("message");
			if (!message.isObject()) {
				throw new LlmUnavailableException(Reason.BAD_RESPONSE, "The language model sent a reply that could not be read.");
			}
			List<ToolCall> calls = new ArrayList<>();
			for (JsonNode c : message.path("tool_calls")) {
				JsonNode fn = c.path("function");
				String id = c.path("id").asString("");
				if (id.isBlank()) {
					id = "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
				}
				JsonNode a = fn.path("arguments");
				String args = a.isObject() ? mapper.writeValueAsString(a) : a.asString("{}");
				calls.add(new ToolCall(id, fn.path("name").asString(""), args));
			}
			log.info("Ollama answered in {} ms ({} prompt tokens, {} output tokens, {})", millis, root.path("prompt_eval_count").asInt(0),
					root.path("eval_count").asInt(0), "length".equals(root.path("done_reason").asString("")) ? "cut off at the output limit" : "complete");
			return new Turn(message.path("content").asString(""), calls);
		} catch (RuntimeException e) {
			throw new LlmUnavailableException(Reason.BAD_RESPONSE, "The language model sent a reply that could not be read.");
		}
	}

	private static long millisSince(long startedNanos) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
	}
}
