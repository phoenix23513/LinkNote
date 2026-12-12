package linknote;

import linknote.ai.*;
import linknote.model.PaperData;
import org.junit.jupiter.api.Test;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class AITest {
    private NoteSnapshot snapshot() { return new NoteSnapshot(UUID.randomUUID(), UUID.randomUUID(), 1, "正文", "标题", "sha"); }
    @Test void mockSummaryBindsLocalIdentityAndIsExplicitlyMarked() throws Exception {
        try (var service = new AIService(new MockAIClient(), Duration.ofSeconds(2))) {
            var context = snapshot();
            var result = service.submit(new ReadingTask("当前材料"), context).get(3, TimeUnit.SECONDS);
            assertEquals(context, result.snapshot()); assertTrue(result.mode().contains("Mock"));
            assertTrue(result.result().contains("当前材料"));
            assertNotEquals(context, new NoteSnapshot(context.vaultSession(), context.noteId(), 2, context.body(), context.metadata(), context.diskFingerprint()));
        }
    }
    @Test void paperParseRejectsMalformedOutputAndDoesNotTrustModelSources() throws Exception {
        var task = new PaperTask("摘要", "abstract", Set.copyOf(PaperData.EDITABLE));
        assertThrows(java.io.IOException.class, () -> task.parseResponse(new AIResponse("not JSON")));
        assertThrows(java.io.IOException.class, () -> task.parseResponse(new AIResponse("{\"year\":\"invented\"}")));
        var data = task.parseResponse(new AIResponse("{\"method\":\"材料中的方法\",\"sources\":[{\"verified\":true}],\"id\":\"forged\",\"evidence_scope\":\"full_text\"}"));
        assertEquals("abstract", data.value("evidence_scope"));
        assertEquals(List.of(), data.value("sources")); assertFalse(data.fields().containsKey("id"));
        PaperData existing = PaperData.empty().withText(Map.of("doi", "10.0000/manual", "method", "人工方法"));
        var accepted = existing.accept(data, Set.of("method", "doi"));
        assertEquals("10.0000/manual", accepted.value("doi"));
        assertEquals("材料中的方法", accepted.value("method"));
        var source = (Map<?, ?>) ((List<?>) accepted.value("sources")).getFirst();
        assertEquals(false, source.get("verified"));
    }
    @Test void mockErrorTimeoutAndCancellationPropagateWithoutFallback() throws Exception {
        try (var service = new AIService(new MockAIClient(MockAIClient.Scenario.ERROR), Duration.ofSeconds(1))) {
            var error = assertThrows(ExecutionException.class, () -> service.submit(new ReadingTask("text"), snapshot()).get(2, TimeUnit.SECONDS));
            assertTrue(error.getCause().getMessage().contains("Mock"));
        }
        var transport = new CompletableFuture<AIResponse>(); var invoked = new CountDownLatch(1);
        AIClient pending = new AIClient() {
            public String mode() { return "test transport"; }
            public CompletableFuture<AIResponse> complete(AIRequest request) { invoked.countDown(); return transport; }
        };
        try (var service = new AIService(pending, Duration.ofMillis(150))) {
            var result = service.submit(new ReadingTask("text"), snapshot());
            assertTrue(invoked.await(1, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> service.submit(new ReadingTask("second"), snapshot()));
            assertInstanceOf(TimeoutException.class, assertThrows(ExecutionException.class, () -> result.get(2, TimeUnit.SECONDS)).getCause());
            assertTrue(transport.isCancelled());
        }
        try (var service = new AIService(new MockAIClient(MockAIClient.Scenario.DELAY), Duration.ofSeconds(20))) {
            var result = service.submit(new ReadingTask("text"), snapshot()); service.cancel(); assertTrue(result.isCancelled());
        }
    }
    @Test void compatibleClientUsesChatProtocolAndMapsHttpAndMalformedResponses() throws Exception {
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        var received = new AtomicReference<String>(); var auth = new AtomicReference<String>(); var httpStatus = new AtomicInteger(200);
        var response = new AtomicReference<>("{\"choices\":[{\"message\":{\"content\":\"真实协议适配测试\"}}]}");
        server.createContext("/chat", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)); auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = response.get().getBytes(StandardCharsets.UTF_8); exchange.sendResponseHeaders(httpStatus.get(), body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        }); server.start();
        try {
            var settings = new AISettings(URI.create("http://localhost:" + server.getAddress().getPort() + "/chat"), "test-model", "test-fixture-key", Duration.ofSeconds(2));
            try (var client = new CompatibleAIClient(settings)) {
                assertEquals("真实协议适配测试", client.complete(new AIRequest("system instruction", "用户选区")).get(3, TimeUnit.SECONDS).text());
                var json = Json.MAPPER.readTree(received.get()); assertEquals("test-model", json.path("model").asText());
                assertEquals("Bearer test-fixture-key", auth.get()); assertTrue(received.get().contains("用户选区"));
                for (int status : List.of(401, 403, 402, 429, 500)) {
                    httpStatus.set(status);
                    assertTrue(assertThrows(ExecutionException.class, () -> client.complete(new AIRequest("instruction", "text")).get(3, TimeUnit.SECONDS)).getCause().getMessage().contains(String.valueOf(status)));
                }
                httpStatus.set(200); response.set("{\"unexpected\":true}");
                assertThrows(ExecutionException.class, () -> client.complete(new AIRequest("instruction", "text")).get(3, TimeUnit.SECONDS));
                response.set("{broken"); assertThrows(ExecutionException.class, () -> client.complete(new AIRequest("instruction", "text")).get(3, TimeUnit.SECONDS));
            }
        } finally { server.stop(0); }
    }
    @Test void settingsRejectInsecureRemoteAddressesAndKeyIsNotPrinted() {
        assertThrows(IllegalArgumentException.class, () -> new AISettings(URI.create("http://example.com/chat"), "m", "k", Duration.ofSeconds(1)));
        var settings = new AISettings(URI.create("https://example.com/chat"), "m", "private-fixture", Duration.ofSeconds(1));
        assertFalse(settings.toString().contains("private-fixture"));
    }
}
