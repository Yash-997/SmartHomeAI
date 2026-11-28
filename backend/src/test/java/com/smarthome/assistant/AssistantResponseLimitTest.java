package com.smarthome.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.smarthome.assistant.AssistantDtos.ChatRequest;
import com.smarthome.assistant.AssistantDtos.ChatResponse;

/**
 * The chat endpoint answers within its limit even when the service is stuck somewhere no model timeout covers (here it
 * simply blocks, as a slow query or a lock would), and both limits stay inside nginx's 120 seconds.
 */
class AssistantResponseLimitTest {

	private final AssistantService service = mock(AssistantService.class);
	private final CountDownLatch release = new CountDownLatch(1);
	private final Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(UUID.randomUUID().toString()).build();
	private final ChatRequest request = new ChatRequest(null, "hi");

	@AfterEach
	void unblock() {
		release.countDown();
	}

	private AssistantController controller(long limitMs) {
		AssistantController c = new AssistantController(service);
		c.responseLimitMs = limitMs;
		return c;
	}

	@Test
	void theModelDeadlineEndsBeforeTheResponseLimitWhichEndsBeforeNginx() {
		long modelMs = TimeUnit.NANOSECONDS.toMillis(AssistantService.ANSWER_DEADLINE_NANOS);
		assertTrue(modelMs < AssistantController.RESPONSE_LIMIT_MS);
		assertTrue(AssistantController.RESPONSE_LIMIT_MS < 120_000);
	}

	@Test
	void aStuckRequestEndsAtTheLimit() {
		when(service.chat(any(), any(), any(), any(), any())).thenAnswer(i -> {
			release.await(30, TimeUnit.SECONDS);
			return null;
		});
		long started = System.nanoTime();
		AssistantExceptions.AssistantUnavailableException e = assertThrows(AssistantExceptions.AssistantUnavailableException.class,
				() -> controller(300).chat(jwt, request));
		assertTrue(e.getMessage().contains("took too long"), e.getMessage());
		assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 5000);
	}

	@Test
	void aStuckStreamEndsAtTheLimitWithOneErrorEvent() throws Exception {
		when(service.chat(any(), any(), any(), any(), any())).thenAnswer(i -> {
			i.<AssistantService.Progress>getArgument(4).update("searching", "Searching");
			release.await(30, TimeUnit.SECONDS);
			return null;
		});
		MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(500)).setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
		try {
			MvcResult started = mvc.perform(post("/api/assistant/chat/stream").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hi\"}"))
					.andExpect(request().asyncStarted()).andReturn();
			started.getAsyncResult(5000);
			String events = started.getResponse().getContentAsString();
			assertTrue(events.contains("event:progress"), events);
			assertTrue(events.contains("event:error") && events.contains("503") && events.contains("took too long"), events);
			assertFalse(events.contains("event:done"), events);
		} finally {
			SecurityContextHolder.clearContext();
		}
	}

	@Test
	void aQuickAnswerAndAServiceErrorPassThroughUnchanged() {
		ChatResponse answer = new ChatResponse(UUID.randomUUID(), "title", null, null);
		when(service.chat(any(), any(), any(), any(), any())).thenReturn(answer);
		assertEquals(answer, controller(5000).chat(jwt, request));

		RuntimeException rateLimit = new AssistantExceptions.TooManyChatRequestsException();
		when(service.chat(any(), any(), any(), any(), any())).thenThrow(rateLimit);
		assertSame(rateLimit, assertThrows(RuntimeException.class, () -> controller(5000).chat(jwt, request)));
	}
}
