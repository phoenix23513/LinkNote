package linknote.ai;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;

/** One active task; transport, parsing and local file persistence have separate responsibilities. */
public final class AIService implements AutoCloseable {
    private final AIClient client;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private CompletableFuture<?> active;
    public AIService(AIClient client, Duration timeout) { this.client = client; this.timeout = timeout; }
    public String mode() { return client.mode(); }
    public synchronized <R> CompletableFuture<AIResultEnvelope<R>> submit(AITask<R> task, NoteSnapshot snapshot) {
        if (active != null && !active.isDone()) throw new IllegalStateException("已有 AI 任务正在执行");
        UUID id = UUID.randomUUID();
        // Even request construction happens off the JavaFX thread.
        var transport = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<AIResponse>>();
        var stopped = new java.util.concurrent.atomic.AtomicBoolean();
        var wire = CompletableFuture.supplyAsync(task::buildRequest, executor).thenCompose(request -> {
            var sent = client.complete(request);
            transport.set(sent);
            if (stopped.get()) sent.cancel(true);
            return sent;
        });
        var result = wire.thenApplyAsync(response -> {
            try { return new AIResultEnvelope<>(id, snapshot, client.mode(), task.parseResponse(response)); }
            catch (IOException error) { throw new CompletionException(error); }
        }, executor).orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
        result.whenComplete((value, error) -> {
            if (error != null) {
                stopped.set(true); wire.cancel(true);
                var sent = transport.get(); if (sent != null) sent.cancel(true);
            }
        });
        active = result;
        return result;
    }
    public synchronized void cancel() { if (active != null) active.cancel(true); }
    @Override public void close() { cancel(); client.close(); executor.shutdownNow(); }
}
