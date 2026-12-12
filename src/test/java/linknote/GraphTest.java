package linknote;
import linknote.graph.ForceLayout;
import linknote.links.LinkIndex;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class GraphTest {
    @Test void deterministicLayoutHasFiniteBoundedCoordinatesAndEnforcesLimit() {
        List<UUID> ids = new ArrayList<>(); for (int i=0;i<100;i++) ids.add(UUID.nameUUIDFromBytes(("node"+i).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        Set<LinkIndex.Edge> edges = Set.of(new LinkIndex.Edge(ids.get(0), ids.get(1)), new LinkIndex.Edge(ids.get(1), ids.get(1)));
        var layout = new ForceLayout(); var first = layout.layout(ids, edges);
        assertEquals(first, layout.layout(ids, edges)); assertEquals(100, first.size());
        first.values().forEach(point -> { assertTrue(Double.isFinite(point.x()) && Double.isFinite(point.y())); assertTrue(point.x()>=55 && point.x()<=845); assertTrue(point.y()>=45 && point.y()<=595); });
        assertEquals(Map.of(), layout.layout(List.of(), Set.of())); ids.add(UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> layout.layout(ids, edges));
    }
    @Test void staleSessionGenerationOrRequestCannotReplaceCurrentLayout() {
        UUID session = UUID.randomUUID(); var expected = new ForceLayout.Ticket(session, 3, 5);
        assertTrue(ForceLayout.isCurrent(expected, expected));
        assertFalse(ForceLayout.isCurrent(new ForceLayout.Ticket(UUID.randomUUID(),3,5), expected));
        assertFalse(ForceLayout.isCurrent(new ForceLayout.Ticket(session,2,5), expected));
        assertFalse(ForceLayout.isCurrent(new ForceLayout.Ticket(session,3,4), expected));
    }
}
