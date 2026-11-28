package com.smarthome.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;

import tools.jackson.databind.json.JsonMapper;

/**
 * The real {@code src/main/resources/application.properties} with fake environment variables: proves the documented
 * variable names (OLLAMA_MODEL, OLLAMA_TIMEOUT, ...) bind, and that ModelConfig builds the right client.
 */
class LlmConfigBindingTest {

	private static AssistantProperties bind(Map<String, Object> env) throws Exception {
		StandardEnvironment e = new StandardEnvironment();
		e.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
		e.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
		e.getPropertySources().addFirst(new MapPropertySource("fakeEnv", env));
		new PropertiesPropertySourceLoader().load("main", new FileSystemResource(Path.of("src/main/resources/application.properties")))
				.forEach(e.getPropertySources()::addLast);
		return Binder.get(e).bind("app.assistant", AssistantProperties.class).get();
	}

	private static LlmClient client(AssistantProperties p) {
		return new ModelConfig().llmClient(p, JsonMapper.builder().build());
	}

	@Test
	void documentedVariablesBind() throws Exception {
		AssistantProperties p = bind(Map.of("LLM_PROVIDER", "ollama", "OLLAMA_BASE_URL", "http://host.docker.internal:11434", "OLLAMA_MODEL",
				"some-model:4b", "OLLAMA_TIMEOUT", "45000", "OLLAMA_NUM_CTX", "8192"));
		assertEquals("http://host.docker.internal:11434", p.ollama().baseUrl());
		assertEquals("some-model:4b", p.ollama().model());
		assertEquals(45000, p.ollama().timeoutMs());
		assertEquals(8192, p.ollama().numCtx());

		LlmClient c = assertInstanceOf(OllamaLlmClient.class, client(p));
		assertEquals("ollama", c.provider());
		assertEquals("some-model:4b", c.model());
		assertTrue(c.configured());
	}

	@Test
	void theDefaultsAreLocalOllamaWithNoModelNameBuiltIn() throws Exception {
		AssistantProperties p = bind(Map.of());
		assertEquals("ollama", p.llm().provider());
		assertEquals("http://localhost:11434", p.ollama().baseUrl());
		assertEquals(120000, p.ollama().timeoutMs());
		assertEquals(16384, p.ollama().numCtx());
		assertEquals(700, p.llm().maxOutputTokens());
		assertEquals(0.2, p.llm().temperature(), 1e-9);
		LlmClient c = client(p);
		assertFalse(c.configured());
		assertTrue(c.notConfiguredReason().contains("OLLAMA_MODEL"));
	}

	@Test
	void cloudProvidersAreRefusedEvenWithTheirKeysStillSet() throws Exception {
		for (String old : new String[] { "groq", "gemini", "openai", "anthropic" }) {
			LlmClient c = client(bind(Map.of("LLM_PROVIDER", old, "LLM_FALLBACK_PROVIDER", "groq", "GROQ_API_KEY", "q-key", "GEMINI_API_KEY", "g-key",
					"LLM_API_KEY", "k", "OLLAMA_MODEL", "some-model:4b")));
			assertInstanceOf(NoLlmClient.class, c, old);
			assertFalse(c.configured());
			assertTrue(c.notConfiguredReason().contains("Unsupported"), c.notConfiguredReason());
		}
	}

	@Test
	void noneTurnsTheLanguageModelOff() throws Exception {
		assertInstanceOf(NoLlmClient.class, client(bind(Map.of("LLM_PROVIDER", "none", "OLLAMA_MODEL", "some-model:4b"))));
	}
}
