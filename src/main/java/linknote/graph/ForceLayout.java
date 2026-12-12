package linknote.graph;

import linknote.links.LinkIndex;
import java.util.*;

/** Bounded deterministic force layout. Pure data code, safe to execute off the FX thread. */
public final class ForceLayout {
    public static final int MAX_NODES = 100;
    public record Point(double x, double y) { }
    public Map<UUID, Point> layout(List<UUID> nodes, Set<LinkIndex.Edge> edges) {
        int n = nodes.size();
        if (n > MAX_NODES) throw new IllegalArgumentException("图谱 " + n + " 个节点，超过上限 " + MAX_NODES);
        if (n == 0) return Map.of();
        double[] x = new double[n], y = new double[n], vx = new double[n], vy = new double[n];
        Map<UUID, Integer> ids = new HashMap<>();
        for (int i = 0; i < n; i++) {
            ids.put(nodes.get(i), i);
            x[i] = 450 + 250 * Math.cos(2 * Math.PI * i / n);
            y[i] = 320 + 230 * Math.sin(2 * Math.PI * i / n);
        }
        for (int iteration = 0; iteration < 240; iteration++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
                double dx = x[i] - x[j], dy = y[i] - y[j], distance = Math.max(25, dx * dx + dy * dy);
                double force = 900 / distance;
                vx[i] += dx * force; vy[i] += dy * force;
                vx[j] -= dx * force; vy[j] -= dy * force;
            }
            for (var edge : edges) {
                Integer i = ids.get(edge.source()), j = ids.get(edge.target());
                if (i == null || j == null || i.equals(j)) continue;
                double dx = x[j] - x[i], dy = y[j] - y[i];
                vx[i] += dx * .005; vy[i] += dy * .005;
                vx[j] -= dx * .005; vy[j] -= dy * .005;
            }
            for (int i = 0; i < n; i++) {
                vx[i] = Math.max(-9, Math.min(9, vx[i] * .72));
                vy[i] = Math.max(-9, Math.min(9, vy[i] * .72));
                x[i] = Math.max(55, Math.min(845, x[i] + vx[i]));
                y[i] = Math.max(45, Math.min(595, y[i] + vy[i]));
            }
        }
        Map<UUID, Point> result = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) result.put(nodes.get(i), new Point(x[i], y[i]));
        return Collections.unmodifiableMap(result);
    }
    public record Ticket(UUID session, long generation, long request) { }
    public static boolean isCurrent(Ticket result, Ticket expected) { return result.equals(expected); }
}
