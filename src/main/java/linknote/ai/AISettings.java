package linknote.ai;
import java.net.URI;
import java.time.Duration;
/** Session-only configuration. Deliberately no generated toString containing the key. */
public final class AISettings {
    private final URI endpoint;
    private final String model, key;
    private final Duration timeout;
    public AISettings(URI endpoint, String model, String key, Duration timeout) {
        String host = endpoint.getHost();
        boolean loopback = "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
        if (host == null || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null
                || !("https".equals(endpoint.getScheme()) || loopback && "http".equals(endpoint.getScheme())))
            throw new IllegalArgumentException("API 地址必须为 HTTPS（本机测试允许 HTTP），不能含凭据或查询参数");
        if (model == null || model.isBlank() || key == null || key.isBlank() || key.contains("\n") || key.contains("\r"))
            throw new IllegalArgumentException("请填写模型和 API Key");
        if (timeout == null || timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(180)) > 0)
            throw new IllegalArgumentException("超时范围为 1–180 秒");
        this.endpoint = endpoint; this.model = model.strip(); this.key = key.strip(); this.timeout = timeout;
    }
    public URI endpoint() { return endpoint; }
    public String model() { return model; }
    public String key() { return key; }
    public Duration timeout() { return timeout; }
}
