package com.smarthome.assistant;

import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.ObjectMapper;

/** Chooses the model clients from configuration. Tests replace {@link LlmClient} with a scripted fake. */
@Configuration
public class ModelConfig {

	/** LLM_PROVIDER is "ollama" (the local model) or "none". There is no cloud provider and no fallback to one. */
	@Bean
	LlmClient llmClient(AssistantProperties props, ObjectMapper mapper) {
		String name = norm(props.llm().provider());
		if (name.isEmpty() || name.equals("none")) {
			return new NoLlmClient("No language model provider is set (LLM_PROVIDER).");
		}
		if (name.equals("ollama")) {
			return new OllamaLlmClient(props.llm(), props.ollama(), mapper);
		}
		return new NoLlmClient("Unsupported LLM_PROVIDER '" + name.replaceAll("[^a-z0-9_-]", "?") + "' (use ollama or none).");
	}

	private static String norm(String s) {
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
	}

	@Bean
	EmbeddingClient embeddingClient(AssistantProperties props, ObjectMapper mapper) {
		String provider = props.embedding().provider() == null ? "local" : props.embedding().provider().trim().toLowerCase(Locale.ROOT);
		return "openai".equals(provider) ? new HttpEmbeddingClient(props.embedding(), props.llm(), mapper) : new LocalHashEmbedding();
	}
}
