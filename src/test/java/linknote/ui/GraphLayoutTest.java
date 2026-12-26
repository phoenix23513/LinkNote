package linknote.ui;

import linknote.links.LinkIndex;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class GraphLayoutTest {
    @Test
    void cancelsLayoutOnInterruptedWorker() throws Exception {
        var task = new FutureTask<>(() -> {
            Thread.currentThread().interrupt();
            return GraphLayout.calculate(List.of(new UUID(0, 1)), Set.of(), GraphLayout.Bounds.forCount(1));
        });
        Thread worker = new Thread(task, "graph-layout-test");
        worker.start();
        try {
            var failure = assertThrows(ExecutionException.class, () -> task.get(5, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, failure.getCause());
        } finally {
            task.cancel(true);
            worker.join(5000);
        }
    }

    @Test
    void treatsReciprocalEdgesAsOneSpring() {
        var ids = List.of(new UUID(0, 1), new UUID(0, 2), new UUID(0, 3));
        var x = ids.get(0);
        var y = ids.get(1);
        var xy = new LinkIndex.Edge(x, y);
        var yx = new LinkIndex.Edge(y, x);
        var loop = new LinkIndex.Edge(x, x);
        var bounds = GraphLayout.Bounds.forCount(ids.size());
        var single = GraphLayout.calculate(ids, Set.of(xy), bounds);
        var both = GraphLayout.calculate(ids, Set.of(xy, yx), bounds);
        var withLoop = GraphLayout.calculate(ids, Set.of(xy, yx, loop), bounds);
        var disconnected = GraphLayout.calculate(ids, Set.of(), bounds);
        assertEquals(single, both);
        assertEquals(single, withLoop);
        assertTrue(!single.get(x).equals(disconnected.get(x)) || !single.get(y).equals(disconnected.get(y)));
    }

    @Test
    void positionsEmptyIsolatedAndConnectedGraphsWithFiniteDeterministicCoordinates() {
        assertTrue(GraphLayout.calculate(List.of(), Set.of(), GraphLayout.Bounds.forCount(0)).isEmpty());
        var ids = IntStream.range(0, 100).mapToObj(index -> new UUID(0, index)).toList();
        var bounds = GraphLayout.Bounds.forCount(ids.size());
        var edges = Set.of(new LinkIndex.Edge(ids.get(0), ids.get(0)),
                new LinkIndex.Edge(ids.get(1), ids.get(2)), new LinkIndex.Edge(ids.get(2), ids.get(1)));
        var positions = GraphLayout.calculate(ids, edges, bounds);
        assertEquals(Set.copyOf(ids), positions.keySet());
        assertEquals(positions, GraphLayout.calculate(ids, edges, bounds));
        positions.values().forEach(point -> {
            assertTrue(Double.isFinite(point.getX()) && Double.isFinite(point.getY()));
            assertEquals(point, bounds.clamp(point));
        });
        assertNotEquals(positions.get(ids.get(1)), positions.get(ids.get(2)));
    }
}
