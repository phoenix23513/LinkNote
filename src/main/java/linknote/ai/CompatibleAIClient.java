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
                        throw new IOException(httpFailure(response.statusCode()));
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
    public static String httpFailure(int status) {
        String reason = switch (status) {
            case 400 -> "请求参数或模型不受支持，请检查 endpoint/model";
            case 401 -> "认证失败，请检查 API Key";
            case 403 -> "服务拒绝访问，请检查账号或模型权限";
            case 402 -> "余额或额度不足，请在服务商控制台核对";
            case 404 -> "接口或模型不存在，请检查完整 endpoint 和 model";
            case 408, 504 -> "服务请求超时，请稍后重试";
            case 429 -> "请求频率或额度受限，请在服务商控制台核对后重试";
            default -> status >= 500 ? "服务端暂不可用，请稍后重试" : "服务返回失败，请检查接口配置";
        };
        return "AI HTTP " + status + "：" + reason;
    }
    @Override public void close() { http.shutdownNow(); executor.shutdownNow(); }
}
