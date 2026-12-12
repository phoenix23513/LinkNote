package linknote.ai;
import java.io.IOException;
public interface AITask<R> {
    AIRequest buildRequest();
    R parseResponse(AIResponse response) throws IOException;
}
