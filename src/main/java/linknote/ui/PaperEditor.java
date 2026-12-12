package linknote.ui;

import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import linknote.model.PaperData;
import java.util.*;

/** Form values are drafts. Only the normal save operation can persist them. */
public final class PaperEditor extends TitledPane {
    private final Map<String, TextField> fields = new LinkedHashMap<>();
    private PaperData base = PaperData.empty();
    private boolean loading;
    private final Label sourceStatus = new Label();
    private Runnable changed = () -> { };
    public PaperEditor() {
        setId("paper-form");
        setText("Paper 结构化字段（空白表示未知；列表用分号分隔）"); setAnimated(false); setExpanded(false);
        var form = new VBox(5);
        String[] captions = {"作者", "年份", "发表场所", "DOI", "URL", "研究问题", "方法", "贡献", "局限", "材料范围 abstract/excerpt/full_text"};
        for (int i = 0; i < PaperData.EDITABLE.size(); i++) {
            String key = PaperData.EDITABLE.get(i);
            var input = new TextField(); input.setId("paper-" + key); input.setPromptText("未知");
            input.textProperty().addListener((o,a,b) -> { if (!loading) changed.run(); });
            fields.put(key, input); form.getChildren().addAll(new Label(captions[i]), input);
        }
        var verify = new Button("人工核验来源…"); verify.setOnAction(event -> verifySource());
        sourceStatus.setWrapText(true); form.getChildren().addAll(sourceStatus, verify);
        var scroll = new ScrollPane(form); scroll.setFitToWidth(true); scroll.setPrefViewportHeight(220); setContent(scroll);
    }
    public void onChanged(Runnable callback) { changed = callback; }
    public void display(PaperData data) {
        base = data; loading = true;
        fields.forEach((key,input) -> input.setText(data.display(key)));
        loading = false;
        sourceStatus.setText("来源：" + ((List<?>) data.value("sources")).stream().map(item -> {
            Map<?, ?> source = (Map<?, ?>) item;
            return source.get("field") + " · " + (Boolean.TRUE.equals(source.get("verified")) ? "已人工核验" : "未核验");
        }).collect(java.util.stream.Collectors.joining("；")));
    }
    public PaperData read() {
        Map<String, String> edits = new LinkedHashMap<>(); fields.forEach((key,input) -> edits.put(key, input.getText()));
        return base.withText(edits);
    }
    private void verifySource() {
        try {
            PaperData current = read();
            var sources = (List<?>) current.value("sources");
            var names = sources.stream().map(item -> String.valueOf(((Map<?, ?>) item).get("field"))).distinct().toList();
            if (names.isEmpty()) { var alert = new Alert(Alert.AlertType.INFORMATION, "尚无可核验的来源记录；请先保存提取字段。", ButtonType.OK); alert.initOwner(getScene().getWindow()); alert.showAndWait(); return; }
            var pick = new ChoiceDialog<>(names.getFirst(), names); pick.initOwner(getScene().getWindow()); pick.setHeaderText("仅在已经查看可靠来源后，选择要人工核验的字段");
            var field = pick.showAndWait(); if (field.isEmpty()) return;
            var locator = new TextInputDialog(); locator.initOwner(getScene().getWindow()); locator.setHeaderText("请输入已查阅的出版页/DOI地址或材料定位；确认表示你已核验该字段");
            var location = locator.showAndWait(); if (location.isEmpty() || location.get().isBlank()) return;
            List<Object> revised = new ArrayList<>();
            for (Object item : sources) {
                Map<?, ?> old = (Map<?, ?>) item;
                if (field.get().equals(old.get("field"))) revised.add(Map.of("field", field.get(), "kind", "manual", "locator", location.get().strip(), "verified", true));
                else revised.add(old);
            }
            Map<String, Object> metadata = new LinkedHashMap<>(current.fields()); metadata.put("sources", revised);
            display(new PaperData(metadata)); changed.run();
        } catch (IllegalArgumentException failure) { var alert = new Alert(Alert.AlertType.WARNING, failure.getMessage(), ButtonType.OK); alert.initOwner(getScene().getWindow()); alert.showAndWait(); }
    }
    public String signature() { return base.value("sources").toString() + "\n" + fields.values().stream().map(TextField::getText).collect(java.util.stream.Collectors.joining("\u0000")); }
}
