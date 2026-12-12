package linknote;

import linknote.editor.JavaCompletion;
import linknote.ai.*;
import linknote.ui.MarkdownPreview;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class EditorExtrasTest {
    @Test void javaKeywordsTemplatesAndVariablesReplaceOnlyTheCurrentPrefix() {
        var completion = new JavaCompletion();
        for (String prefix : List.of("ret", "sout", "fori", "cou")) {
            String body = "```java\nint counter = 1;\n" + prefix + " // trailing content\n```";
            int caret = body.indexOf(prefix + " //") + prefix.length();
            var offer = completion.suggest(body, caret).orElseThrow();
            var selected = offer.candidates().getFirst();
            String result = completion.apply(offer, selected, body, caret);
            assertTrue(result.contains(" // trailing content"));
            assertTrue(result.contains(prefix.equals("ret") ? "return" : prefix.equals("sout") ? "System.out.println();" : prefix.equals("fori") ? "for (int i" : "counter"));
            assertThrows(IllegalArgumentException.class, () -> completion.apply(offer, selected, body + "x", caret));
            assertThrows(IllegalArgumentException.class, () -> completion.apply(offer, selected, body, caret - 1));
        }
    }
    @Test void nonJavaAndCodeCommentsNeverOfferJavaSuggestions() {
        var completion = new JavaCompletion();
        for (String body : List.of("ret", "`ret`", "```python\nret", "```java\nret\n```\nret", "```java\n// ret", "```java\nString s = \"ret"))
            assertTrue(completion.suggest(body, body.length()).isEmpty(), body);
    }
    @Test void formulaTaskRejectsInvalidTextAndKeepsLocalTargetBinding() throws Exception {
        var task = new CompletionTask("勾股定理", 2, 5, 3, false);
        var result = task.parseResponse(new AIResponse("x^{2}+y^{2}=z^{2}"));
        assertEquals(2, result.start()); assertEquals(5, result.end()); assertEquals(3, result.caret());
        for (String invalid : List.of("$x$", "x^{", "x}", "<script>", "```latex\nx\n```"))
            assertThrows(java.io.IOException.class, () -> task.parseResponse(new AIResponse(invalid)));
        var markdown = new MarkdownPreview();
        assertTrue(markdown.formulaAt("正文 $x$", 5).isPresent());
        assertTrue(markdown.formulaAt("$$x + y$$", 3).orElseThrow().display());
        assertTrue(markdown.formulaAt("`$x$`", 2).isEmpty());
        assertTrue(markdown.formulaAt("```java\n$x$\n```", 10).isEmpty());
    }
}
