package linknote.ai;
import java.util.concurrent.CompletableFuture;
/** Transport polymorphism: neither implementation has file write permissions. */
public interface AIClient extends AutoCloseable {
    CompletableFuture<AIResponse> complete(AIRequest request);
    String mode();
    @Override default void close() { }
}
