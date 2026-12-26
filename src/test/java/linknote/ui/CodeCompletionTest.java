package linknote.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CodeCompletionTest {
    @Test
    void preservesIndentationWithinRealFencedBlocks() {
        assertIndentation("~~~java\n\tint value = 1;\n~~~", "int value", "\t");
        assertIndentation("> ~~~java\n>     int value = 1;\n> ~~~", "int value", ">     ");
        assertIndentation("~~~java\n> value\n~~~", "value", "");
    }

    private void assertIndentation(String markdown, String content, String expected) {
        var completion = new CodeCompletion(CompletionWords::defaultWords);
        int caret = markdown.indexOf(content) + content.length();
        var block = completion.blockAt(markdown, caret);
        assertNotNull(block);
        assertEquals(expected, completion.indentation(markdown, caret, block));
    }

    @Test
    void providesBasicTypesAndLibraryNamesForEachSupportedLanguage() {
        assertTrue(labels("~~~c\ndou|\n~~~").contains("double"));
        assertTrue(labels("~~~c\nstrl|\n~~~").contains("strlen"));
        assertEquals(List.of("std::cout"), labels("~~~c++\nstd::co|\n~~~"));
        assertEquals(List.of("Math.max"), labels("~~~JAVA\nMath.ma|\n~~~"));
        assertEquals(List.of("print"), labels("~~~python\npri|\n~~~"));
        assertEquals(List.of("console.log"), labels("~~~js\nconsole.lo|\n~~~"));
        assertTrue(labels("~~~javascript\nle|\n~~~").contains("let"));
        assertTrue(labels("~~~py\nflo|\n~~~").contains("float"));
        assertTrue(labels("~~~python\nstd::co|\n~~~").isEmpty());
        assertTrue(labels("~~~java\nsout|\n~~~").isEmpty());
        assertTrue(labels("~~~java\nret|\n~~~").contains("return"));
        assertTrue(labels("~~~java\n// sout|\n~~~").isEmpty());
        assertTrue(labels("~~~py\nsout|\n~~~").isEmpty());
        assertTrue(labels("~~~java\nfori|").isEmpty());
    }

    @Test
    void usesRealSourceOffsetsAndKeepsTheTextAfterTheCaret() {
        String marked = "说明\n\n~~~cpp\nstd::co| << total_count;\n~~~\n";
        int caret = marked.indexOf('|');
        String markdown = marked.replace("|", "");
        var candidate = new CodeCompletion(CompletionWords::defaultWords).suggest(markdown, caret).getFirst();
        assertEquals("std::co", markdown.substring(candidate.start(), candidate.end()));
        assertEquals(marked.replace("std::co|", "std::cout"),
                markdown.substring(0, candidate.start()) + candidate.label() + markdown.substring(candidate.end()));
        assertEquals(List.of("console.log"), labels("~~~js\nconsole.|(\"existing argument\");\n~~~"));
    }

    @Test
    void usesOnlyBuiltinsAndSkipsNonCodeText() {
        assertTrue(labels("~~~java\nint remembered;\nrem|\n~~~").isEmpty());
        assertTrue(labels("~~~ruby\nresult = 1\nres|\n~~~").isEmpty());
        assertTrue(labels("~~~java\nint remembered;\n~~~\n\n~~~java\nrem|\n~~~").isEmpty());
        assertTrue(labels("~~~java\n/* ret| */\n~~~").isEmpty());
        assertTrue(labels("~~~python\n# pri|\n~~~").isEmpty());
        assertTrue(labels("~~~python\n'''docstring\npri|\n'''\n~~~").isEmpty());
        assertTrue(labels("~~~java\n\"Math.ma|\"\n~~~").isEmpty());
    }

    @Test
    void keepsCompletionInsideFencesIncludingUnclosedDrafts() {
        assertTrue(labels("pri| in prose\n~~~python\nprint('x')\n~~~").isEmpty());
        assertTrue(labels("\u0060pri|\u0060 in prose").isEmpty());
        assertTrue(labels("    pri| indented Markdown code").isEmpty());
        assertTrue(labels("~~~py|thon\nprint('x')\n~~~").isEmpty());
        assertTrue(labels("~~~python\n    print('x')\n  |~~~").isEmpty());
        assertEquals(List.of("print"), labels("~~~py\n\npri|"));
        assertEquals(List.of("print"), labels("> ~~~py\n> pri|\n> ~~~"));
        assertTrue(labels("> ~~~py\n> print('x')\n\npri|").isEmpty());
        String draft = "~~~py\n";
        assertNotNull(new CodeCompletion(CompletionWords::defaultWords).blockAt(draft, draft.length()));
    }

    private static List<String> labels(String marked) {
        int caret = marked.indexOf('|');
        String markdown = marked.substring(0, caret) + marked.substring(caret + 1);
        return new CodeCompletion(CompletionWords::defaultWords).suggest(markdown, caret)
                .stream().map(CodeCompletion.Candidate::label).toList();
    }
}
