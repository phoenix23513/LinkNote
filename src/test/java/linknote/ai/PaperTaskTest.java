package linknote.ai;

import linknote.model.PaperField;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PaperTaskTest {
    @Test
    void onlyReturnsRequestedFieldsWithMaterialEvidence() {
        String material = "2026 年。作者 Lin 和 Wang。本文使用分层采样，并明确说明样本较少。";
        var task = new PaperTask(material, PaperTask.Scope.ABSTRACT,
                List.of(PaperField.AUTHORS, PaperField.YEAR, PaperField.METHOD, PaperField.DOI,
                        PaperField.LIMITATIONS, PaperField.URL));
        var result = task.parse("""
                {"fields":{
                  "authors":{"value":["Lin","Wang"],"evidence":"作者 Lin 和 Wang。","verified":true},
                  "year":{"value":2025,"evidence":"2026 年。"},
                  "method":{"value":"分层采样","evidence":"本文使用分层采样"},
                  "doi":{"value":"10.1234/guess","evidence":"2026 年。"},
                  "limitations":{"value":["样本较少"],"evidence":"明确说明样本较少"},
                  "url":{"value":"file:///private","evidence":"2026 年。"},
                  "contributions":{"value":["越权字段"],"evidence":"本文使用分层采样"}
                }}
                """);
        assertEquals(List.of("Lin", "Wang"), result.get(0).value());
        assertFalse(result.get(1).known());
        assertEquals("分层采样", result.get(2).value());
        assertFalse(result.get(3).known());
        assertEquals(List.of("样本较少"), result.get(4).value());
        assertFalse(result.get(5).known());
        assertEquals(6, result.size());
    }

    @Test
    void handlesMissingAndWrongTypesAndRejectsInvalidSchemas() {
        var task = new PaperTask("使用分层采样。", PaperTask.Scope.EXCERPT,
                List.of(PaperField.METHOD, PaperField.LIMITATIONS));
        assertThrows(IllegalStateException.class, () -> task.parse("not JSON"));
        assertThrows(IllegalStateException.class, () -> task.parse("{\"fields\":[]}"));
        var unknown = task.parse("{\"fields\":{\"method\":{\"value\":42,\"evidence\":\"使用分层采样。\"}}}");
        assertTrue(unknown.stream().noneMatch(PaperTask.Suggestion::known));
        assertThrows(IllegalArgumentException.class, () -> new ReadingTask("a".repeat(AITask.MAX_INPUT + 1)));
    }

    @Test
    void separatesChineseSummariesFromVerbatimEvidenceInRequestedFields() {
        var task = new PaperTask("English paper.", PaperTask.Scope.ABSTRACT,
                List.of(PaperField.QUESTION, PaperField.METHOD, PaperField.CONTRIBUTIONS, PaperField.LIMITATIONS));
        String prompt = task.prompt();
        assertTrue(prompt.contains("简体中文"));
        assertTrue(prompt.contains("逐字复制"));
        assertTrue(prompt.contains("保留原文语言"));
        assertTrue(prompt.contains("\"research_question\":{\"value\":\"用中文"));
        assertTrue(prompt.contains("\"method\":{\"value\":\"用中文"));
        assertTrue(prompt.contains("\"contributions\":{\"value\":[\"用中文"));
        assertTrue(prompt.contains("\"limitations\":{\"value\":[\"用中文"));
        assertFalse(prompt.contains("\"authors\":"));
    }

    @Test
    void savesChineseMethodWithEnglishEvidenceAndRejectsTranslatedEvidence() {
        var task = new PaperTask("We trace dependencies between operations.", PaperTask.Scope.EXCERPT,
                List.of(PaperField.METHOD, PaperField.QUESTION));
        var result = task.parse("""
                {"fields":{
                  "method":{"value":"追踪操作之间的依赖关系。","evidence":"We trace dependencies between operations."},
                  "research_question":{"value":"操作间有何依赖？","evidence":"我们追踪操作之间的依赖关系。"}
                }}
                """);
        assertTrue(result.getFirst().known());
        assertFalse(result.getLast().known());
        String saved = PaperTask.markdown(result, task.scope());
        assertTrue(saved.contains("追踪操作之间的依赖关系。"));
        assertTrue(saved.contains("We trace dependencies between operations."));
        assertFalse(saved.contains("操作间有何依赖？"));
    }
}
