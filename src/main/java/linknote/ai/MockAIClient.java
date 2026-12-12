package linknote.ai;
import java.io.IOException;
import java.util.concurrent.*;
/** Explicit offline fixture, never an automatic fallback from a real API failure. */
public final class MockAIClient implements AIClient {
    public enum Scenario { SUCCESS, ERROR, MALFORMED, DELAY }
    private final Scenario scenario;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        var thread = new Thread(r, "linknote-mock"); thread.setDaemon(true); return thread;
    });
    public MockAIClient() { this(Scenario.SUCCESS); }
    public MockAIClient(Scenario scenario) { this.scenario = scenario; }
    @Override public String mode() { return "Mock（离线模拟）"; }
    @Override public CompletableFuture<AIResponse> complete(AIRequest request) {
        var result = new CompletableFuture<AIResponse>();
        var job = scheduler.schedule(() -> {
            if (scenario == Scenario.ERROR) result.completeExceptionally(new IOException("Mock 模拟网络故障"));
            else if (scenario == Scenario.MALFORMED) result.complete(new AIResponse("not JSON"));
            else if (request.instruction().contains("LATEX_COMPLETION")) result.complete(new AIResponse("x^{2} + y^{2} = z^{2}"));
            else if (request.instruction().contains("PAPER_JSON")) result.complete(new AIResponse("{\"research_question\":\"材料中的研究问题（Mock）\",\"method\":\"模拟方法，需核验\",\"contributions\":[\"模拟贡献\"],\"limitations\":[]}"));
            else result.complete(new AIResponse("[Mock 离线模拟]\n要点：" + request.material().substring(0, Math.min(160, request.material().length())) + "\n此内容仅用于验证操作流程。"));
        }, scenario == Scenario.DELAY ? 10_000 : 50, TimeUnit.MILLISECONDS);
        result.whenComplete((value, error) -> { if (result.isCancelled()) job.cancel(true); });
        return result;
    }
    @Override public void close() { scheduler.shutdownNow(); }
}
