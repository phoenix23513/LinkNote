package linknote.ai;
public record CompletionResult(String latex, int start, int end, int caret, boolean display) { }
