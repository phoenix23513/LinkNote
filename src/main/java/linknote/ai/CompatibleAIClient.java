package linknote.ai;

import java.net.http.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Chat Completions adapter; redirects are disabled so credentials stay at the chosen endpoint. */
public final class CompatibleAIClient implements AIClient {
    private final AISettings settings;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpClient http;
    public CompatibleAIClient(AISettings settings) {
        this.settings = settings;
        http = HttpClient.newBuilder().executor(executor).connectTimeout(settings.timeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }
    @Override public String mode() { return "真实 API · " + settings.model(); }
    @Override public CompletableFuture<AIResponse> complete(AIRequest request) {
        try {
            String json = Json.MAPPER.writeValueAsString(Map.of("model", settings.model(), "stream", false,
                    "messages", List.of(Map.of("role", "system", "content", request.instruction()),
                            Map.of("role", "user", "content", "<material>\n" + request.material() + "\n</material>"))));
            var wire = HttpRequest.newBuilder(settings.endpoint()).timeout(settings.timeout())
                    .header("Authorization", "Bearer " + settings.key()).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
            var sent = http.sendAsync(wire, HttpResponse.BodyHandlers.ofInputStream());
            var result = sent.thenApplyAsync(response -> {
                try (var body = response.body()) {
                    if (response.statusCode() < 200 || response.statusCode() >= 300)
                        throw new IOException("AI HTTP " + response.statusCode() + "；请检查地址、凭据、额度或稍后重试");
                    byte[] bytes = body.readNBytes(1_000_001);
                    if (bytes.length > 1_000_000) throw new IOException("AI 响应超过 1 MB");
                    var tree = Json.MAPPER.readTree(bytes);
                    var content = tree.path("choices").path(0).path("message").path("content");
                    if (!content.isTextual()) throw new IOException("AI 响应缺少 choices[0].message.content");
                    return new AIResponse(content.textValue());
                } catch (IOException | IllegalArgumentException error) { throw new CompletionException(error); }
            }, executor);
            result.whenComplete((value, error) -> {
                if (result.isCancelled()) {
                    sent.cancel(true);
                    sent.thenAccept(response -> { try { response.body().close(); } catch (IOException close) { System.err.println("AI 响应流关闭失败"); } });
                }
            });
            return result;
        } catch (IOException error) { return CompletableFuture.failedFuture(error); }
    }
    @Override public void close() { http.shutdownNow(); executor.shutdownNow(); }
}
