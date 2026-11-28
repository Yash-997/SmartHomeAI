package com.smarthome.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the AI assistant (prefix {@code app.assistant}). With nothing configured the assistant still starts:
 * it retrieves from the database with a built-in local embedder and says plainly that no language model is set up.
 * Keys are read from the environment and are never logged or returned by any endpoint.
 */
@ConfigurationProperties(prefix = "app.assistant")
public record AssistantProperties(@DefaultValue Llm llm, @DefaultValue Ollama ollama, @DefaultValue Embedding embedding, @DefaultValue Rag rag,
		@DefaultValue Chat chat) {

	/** The local Ollama server that writes the answers ({@code LLM_PROVIDER=ollama}). */
	public record Ollama(
			@DefaultValue("http://localhost:11434") String baseUrl,
			/** The tag shown by {@code ollama list}. Blank = not configured. */
			@DefaultValue("") String model,
			/** The most one model call may take, in milliseconds. One whole answer has its own, shorter-or-equal deadline. */
			@DefaultValue("120000") int timeoutMs,
			/** Context window in tokens, sent with every request (Ollama's own default is too small for these prompts). */
			@DefaultValue("16384") int numCtx) {
	}

	/**
	 * Which language model answers, and how long and how random its replies are. {@code baseUrl} and {@code apiKey} are not
	 * used for chat: they are only the defaults of the optional HTTP embedding client.
	 */
	public record Llm(
			/** ollama or none. */
			@DefaultValue("none") String provider,
			@DefaultValue("") String baseUrl,
			@DefaultValue("") String apiKey,
			@DefaultValue("700") int maxOutputTokens,
			@DefaultValue("0.2") double temperature) {
	}

	public record Embedding(
			/** local (default, built in, no network) or openai (an OpenAI-compatible /embeddings endpoint). */
			@DefaultValue("local") String provider,
			/** Blank = the LLM base URL. */
			@DefaultValue("") String baseUrl,
			/** Blank = the LLM key. */
			@DefaultValue("") String apiKey,
			@DefaultValue("") String model,
			@DefaultValue("20") int timeoutSeconds) {
	}

	public record Rag(
			@DefaultValue("600") int chunkChars,
			@DefaultValue("80") int overlapChars,
			@DefaultValue("6") int topK,
			/** Cosine similarity below this is not evidence. Tuned for the local embedder; raise it for a neural one. */
			@DefaultValue("0.12") double minScore,
			/** Characters of context (database query results first, then retrieved chunks) sent to the model. */
			@DefaultValue("10000") int maxContextChars,
			/** Live facts are rebuilt from the database at most this often per user. */
			@DefaultValue("10") int refreshSeconds,
			/** How many days of per-day sensor summaries are indexed. */
			@DefaultValue("7") int historyDays,
			@DefaultValue("20000") int maxDocumentChars,
			@DefaultValue("20") int maxDocumentsPerUser) {
	}

	public record Chat(
			@DefaultValue("1000") int maxMessageChars,
			/** Earlier turns of the conversation sent to the model. */
			@DefaultValue("6") int historyTurns,
			@DefaultValue("15") int requestsPerMinute,
			@DefaultValue("60") int suggestionTtlMinutes,
			@DefaultValue("50") int maxConversationsPerUser) {
	}
}
