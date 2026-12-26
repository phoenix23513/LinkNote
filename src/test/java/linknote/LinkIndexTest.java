package linknote;

import linknote.links.LinkIndex;
import linknote.links.NoteCatalog;
import linknote.model.Note;
import linknote.ui.MarkdownPreview;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LinkIndexTest {
    @Test
    void keepsBothReferenceRangesForOneEdge() {
        Path root = Path.of("graph-vault").toAbsolutePath();
        String body = "📘 判重见 [[对象相等性]]。\n\n查分也要看 [[对象相等性]]。";
        String link = "[[对象相等性]]";
        var source = new Note(UUID.randomUUID(), "集合框架", root.resolve("source.md"), "", body, "");
        var target = new Note(UUID.randomUUID(), "对象相等性", root.resolve("target.md"), "", "", "");
        var notes = List.of(source, target);
        var index = new LinkIndex(new NoteCatalog(root, notes), notes, new MarkdownPreview()::wikiReferences);

        var references = index.referencesTo(target);
        assertEquals(2, references.size());
        var starts = List.of(body.indexOf(link), body.lastIndexOf(link));
        for (int i = 0; i < starts.size(); i++) {
            var reference = references.get(i);
            assertEquals(source.id(), reference.source().id());
            assertEquals(starts.get(i).intValue(), reference.link().start());
            assertEquals(starts.get(i) + link.length(), reference.link().end());
            assertEquals(link, body.substring(reference.link().start(), reference.link().end()));
        }
        assertEquals(List.of(source), index.backlinks(target));
        assertEquals(1, index.edges().size());
        assertEquals(Set.of(new LinkIndex.Edge(source.id(), target.id())), Set.copyOf(index.edges()));
    }

    @Test
    void rebuildsRelationsAfterEachRemoval() {
        Path root = Path.of("graph-vault").toAbsolutePath();
        UUID sourceId = UUID.randomUUID();
        var target = new Note(UUID.randomUUID(), "对象相等性", root.resolve("target.md"), "", "", "");
        String link = "[[对象相等性]]";
        var bodies = List.of("📘 判重见 [[对象相等性]]。\n\n查分也要看 [[对象相等性]]。",
                "查分也要看 [[对象相等性]]。", "📘 判重见对象相等性。\n\n查分也要看对象相等性。");
        for (int i = 0; i < bodies.size(); i++) {
            String body = bodies.get(i);
            var source = new Note(sourceId, "集合框架", root.resolve("source.md"), "", body, "");
            var notes = List.of(source, target);
            var index = new LinkIndex(new NoteCatalog(root, notes), notes, new MarkdownPreview()::wikiReferences);
            var refs = index.referencesTo(target);
            assertEquals(2 - i, refs.size());
            assertEquals(i == 2 ? List.of() : List.of(source), index.backlinks(target));
            assertEquals(i == 2 ? 0 : 1, index.edges().size());
            assertEquals(i == 2 ? Set.of() : Set.of(new LinkIndex.Edge(sourceId, target.id())), Set.copyOf(index.edges()));
            if (i == 1) {
                assertEquals(body.indexOf(link), refs.getFirst().link().start());
                assertEquals(body.indexOf(link) + link.length(), refs.getFirst().link().end());
                assertEquals(link, body.substring(refs.getFirst().link().start(), refs.getFirst().link().end()));
            }
            if (i == 2) assertEquals(List.of(), index.referencesToTitle("对象相等性"));
        }
    }

    @Test
    void derivesDirectedEdgesAndBacklinksFromTheSameResolvedReferences() {
        Path root = Path.of("graph-vault").toAbsolutePath();
        var source = new Note(UUID.randomUUID(), "来源", root.resolve("source.md"), "", """
                [[目标]] [[目标]] [[来源]] [[不存在]] [[同名]]
                `[[仅在代码里]]`

                ```java
                [[仅在代码里]]
                ```
                """, "");
        var target = new Note(UUID.randomUUID(), "目标", root.resolve("target.md"), "", "[[来源]]", "");
        var codeTarget = new Note(UUID.randomUUID(), "仅在代码里", root.resolve("code.md"), "", "", "");
        var duplicateA = new Note(UUID.randomUUID(), "同名", root.resolve("same-a.md"), "", "", "");
        var duplicateB = new Note(UUID.randomUUID(), "同名", root.resolve("same-b.md"), "", "", "");
        var notes = List.of(source, target, codeTarget, duplicateA, duplicateB);
        var index = new LinkIndex(new NoteCatalog(root, notes), notes, new MarkdownPreview()::wikiReferences);

        var expected = Set.of(new LinkIndex.Edge(source.id(), target.id()), new LinkIndex.Edge(target.id(), source.id()),
                new LinkIndex.Edge(source.id(), source.id()));
        assertEquals(expected.size(), index.edges().size());
        assertEquals(expected, Set.copyOf(index.edges()));
        assertEquals(List.of(source), index.backlinks(target));
        assertEquals(Set.of(source, target), Set.copyOf(index.backlinks(source)));
    }
}
