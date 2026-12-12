package linknote.ui;

import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.*;
import javafx.stage.Stage;
import linknote.graph.ForceLayout;
import linknote.model.Note;
import linknote.storage.NoteService;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Rendering reads the existing LinkIndex; there is no second relationship index. */
public final class GraphWindow implements AutoCloseable {
    private final Stage stage = new Stage();
    private final Pane canvas = new Pane();
    private final Label status = new Label();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> { var t = new Thread(r, "linknote-layout"); t.setDaemon(true); return t; });
    private final Consumer<Note> open;
    private ForceLayout.Ticket expected;
    private long request;
    private NoteService service;
    private double dragX, dragY;
    private boolean closed;
    public GraphWindow(Stage owner, Consumer<Note> open) {
        this.open = open;
        stage.initOwner(owner);
        stage.setTitle("LinkNote 知识图谱 · 双击打开；蓝色 Note / 橙色 Paper");
        canvas.setPrefSize(900, 640);
        canvas.setOnScroll(event -> {
            double scale = Math.max(.3, Math.min(3, canvas.getScaleX() * (event.getDeltaY() > 0 ? 1.1 : .9)));
            canvas.setScaleX(scale); canvas.setScaleY(scale); event.consume();
        });
        canvas.setOnMousePressed(event -> { dragX = event.getSceneX() - canvas.getTranslateX(); dragY = event.getSceneY() - canvas.getTranslateY(); });
        canvas.setOnMouseDragged(event -> { canvas.setTranslateX(event.getSceneX() - dragX); canvas.setTranslateY(event.getSceneY() - dragY); });
        var relayout = new Button("重新布局");
        relayout.setOnAction(event -> refresh(service));
        var reset = new Button("重置视图");
        reset.setOnAction(event -> { canvas.setScaleX(1); canvas.setScaleY(1); canvas.setTranslateX(0); canvas.setTranslateY(0); });
        var viewport = new Pane(canvas);
        var clip = new Rectangle(); clip.widthProperty().bind(viewport.widthProperty()); clip.heightProperty().bind(viewport.heightProperty()); viewport.setClip(clip);
        stage.setScene(new Scene(new BorderPane(viewport, new HBox(12, relayout, reset, status), null, null, null), 960, 720));
        stage.setOnHidden(event -> { expected = null; });
    }
    public void show(NoteService service) { stage.show(); stage.toFront(); refresh(service); }
    public void refresh(NoteService service) {
        this.service = service;
        if (!stage.isShowing() || closed || service == null) return;
        var nodes = service.notes(); var edges = service.index().edges();
        var ticket = new ForceLayout.Ticket(service.session(), service.generation(), ++request);
        expected = ticket;
        canvas.getChildren().clear();
        if (nodes.size() > ForceLayout.MAX_NODES) { status.setText(nodes.size() + " 个节点，超过上限 100；编辑、搜索仍可使用"); return; }
        status.setText("后台布局中 · " + nodes.size() + " 个节点");
        CompletableFuture.supplyAsync(() -> new ForceLayout().layout(nodes.stream().map(Note::id).toList(), edges), executor)
                .whenComplete((points, failure) -> Platform.runLater(() -> {
                    if (closed || expected == null || !ForceLayout.isCurrent(ticket, expected)
                            || !service.session().equals(ticket.session()) || service.generation() != ticket.generation()) return;
                    if (failure != null) { status.setText("布局失败：" + failure.getClass().getSimpleName()); return; }
                    Map<UUID, Group> positions = new HashMap<>();
                    var links = new Group(); var vertices = new Group();
                    for (Note note : nodes) {
                        var point = points.get(note.id());
                        var circle = new Circle(12, note.isPaper() ? Color.DARKORANGE : Color.STEELBLUE);
                        var label = new Label(note.title()); label.setTranslateX(16); label.setTranslateY(-10);
                        var group = new Group(circle, label); group.setTranslateX(point.x()); group.setTranslateY(point.y());
                        Tooltip.install(group, new Tooltip(note.title() + "\n" + note.path()));
                        group.setOnMousePressed(event -> { dragX = event.getSceneX() / canvas.getScaleX() - group.getTranslateX(); dragY = event.getSceneY() / canvas.getScaleY() - group.getTranslateY(); circle.setStroke(Color.BLACK); event.consume(); });
                        group.setOnMouseDragged(event -> { group.setTranslateX(event.getSceneX() / canvas.getScaleX() - dragX); group.setTranslateY(event.getSceneY() / canvas.getScaleY() - dragY); event.consume(); });
                        group.setOnMouseClicked(event -> { if (event.getClickCount() == 2) { open.accept(note); stage.toBack(); } event.consume(); });
                        positions.put(note.id(), group); vertices.getChildren().add(group);
                    }
                    for (var edge : edges) {
                        Group from = positions.get(edge.source()), to = positions.get(edge.target());
                        if (from == null || to == null) continue;
                        var line = new Line(); line.setStroke(Color.SILVER);
                        line.startXProperty().bind(from.translateXProperty()); line.startYProperty().bind(from.translateYProperty());
                        line.endXProperty().bind(to.translateXProperty()); line.endYProperty().bind(to.translateYProperty());
                        var direction = new Label("→");
                        direction.layoutXProperty().bind(from.translateXProperty().add(to.translateXProperty()).divide(2));
                        direction.layoutYProperty().bind(from.translateYProperty().add(to.translateYProperty()).divide(2));
                        Runnable angle = () -> direction.setRotate(Math.toDegrees(Math.atan2(to.getTranslateY() - from.getTranslateY(), to.getTranslateX() - from.getTranslateX())));
                        from.translateXProperty().addListener((o,a,b) -> angle.run()); from.translateYProperty().addListener((o,a,b) -> angle.run());
                        to.translateXProperty().addListener((o,a,b) -> angle.run()); to.translateYProperty().addListener((o,a,b) -> angle.run()); angle.run();
                        Tooltip.install(line, new Tooltip(edge.source() + " → " + edge.target()));
                        links.getChildren().addAll(line, direction);
                    }
                    canvas.getChildren().setAll(links, vertices);
                    status.setText(nodes.size() + " 个节点 · " + edges.size() + " 条有效有向边");
                }));
    }
    public void invalidate() { expected = null; canvas.getChildren().clear(); status.setText("索引待重建，请刷新笔记库"); }
    @Override public void close() { closed = true; expected = null; executor.shutdownNow(); stage.close(); }
}
