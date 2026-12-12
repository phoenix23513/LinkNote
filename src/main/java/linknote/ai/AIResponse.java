package linknote.ai;
public record AIResponse(String text) {
    public AIResponse {
        if (text == null || text.isBlank() || text.length() > 1_000_000)
            throw new IllegalArgumentException("AI 响应为空或超限");
    }
}
