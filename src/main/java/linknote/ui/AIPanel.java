package linknote.ui;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import linknote.ai.AIClient;
import linknote.ai.AIService;
import linknote.ai.AITask;
import linknote.ai.CompletionTask;
import linknote.ai.NoteSnapshot;
import linknote.ai.PaperTask;
import linknote.ai.ReadingTask;
import linknote.ai.WritingTask;
import linknote.model.PaperField;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class AIPanel extends Stage {
    public record Context(NoteSnapshot snapshot, String title, String sourceText, String sourceLabel, boolean paper) { }
    public record FormulaInput(String source, java.util.function.BiFunction<Integer, Integer, String> nearby,
                               boolean display, boolean unclosed, FormulaAdopter adopter) { }

    @FunctionalInterface
    public interface Adopter {
        void save(List<PaperTask.Suggestion> selected, PaperTask.Scope scope)
                throws IOException;
    }

    @FunctionalInterface
    public interface FormulaAdopter {
        void replace(String suggestion) throws IOException;
    }

    @FunctionalInterface
    public interface TextAdopter {
        void save(String value) throws IOException;
    }

    private final boolean writing;
    private final TextAdopter saveText;
    private final Context context;
    private final BooleanSupplier current;
    private final Adopter adopter;
    private final FormulaInput formula;
    private final java.util.function.Supplier<AIClient> clientFactory;
    private final AISettings settings;
    private final CheckBox nearby = new CheckBox("发送下方附近文字");
    private final TextArea local = sourceBox("ai-context", "");
    private final javafx.scene.control.TitledPane extra = new javafx.scene.control.TitledPane();
    private final TextArea material = new TextArea();
    private final AIProfile profile;
    private final ComboBox<PaperTask.Scope> scope = new ComboBox<>(
            FXCollections.observableArrayList(PaperTask.Scope.values()));
    private final Map<PaperField, CheckBox> requested = new LinkedHashMap<>();
    private final Map<PaperTask.Suggestion, CheckBox> proposed = new LinkedHashMap<>();
    private final Label sending = new Label();
    private final Label status = new Label();
    private final VBox output = new VBox(5);
    private final Button run = new Button("确认并执行");
    private final Button cancel = new Button("取消");
    private final Button apply = new Button("保存选中字段");
    private CompletableFuture<?> ongoing;
    private AIService service;

    public AIPanel(Stage owner, Context context, BooleanSupplier current, boolean writing, TextAdopter saveText, Adopter adopter,
                   java.util.function.Supplier<AIClient> clientFactory, AIProfile profile, Runnable openHelp) {
        this(owner, context, current, writing, saveText, adopter, null, clientFactory, profile, openHelp);
    }

    public AIPanel(Stage owner, Context context, BooleanSupplier current, FormulaInput formula,
                   java.util.function.Supplier<AIClient> clientFactory, AIProfile profile, Runnable openHelp) {
        this(owner, context, current, false, null, null, formula, clientFactory, profile, openHelp);
    }

    private AIPanel(Stage owner, Context context, BooleanSupplier current, boolean writing, TextAdopter saveText,
                    Adopter adopter, FormulaInput formula,
                    java.util.function.Supplier<AIClient> clientFactory, AIProfile profile, Runnable openHelp) {
        this.writing = writing;
        this.saveText = saveText;
        this.context = context;
        this.current = current;
        this.adopter = adopter;
        this.formula = formula;
        this.clientFactory = clientFactory;
        settings = new AISettings(profile);
        initOwner(owner);
        String action = writing ? "AI 智能整理" : formula != null ? "AI 公式补全" : paper() ? "AI 论文提取" : "AI 总结";
        setTitle(action + " · " + context.title());
        this.profile = profile;
        scope.setId("ai-scope");
        scope.setValue(PaperTask.Scope.ABSTRACT);
        material.setId("ai-material");
        material.setText(context.sourceText());
        material.setPromptText(formula == null ? "在此粘贴论文摘要或正文" : "补充要求（可选）");
        material.setEditable(paper() || formula != null);
        material.setWrapText(true);
        material.setPrefRowCount(formula == null ? 6 : 2);
        sending.setWrapText(true);
        sending.setTooltip(new javafx.scene.control.Tooltip());
        sending.getTooltip().textProperty().bind(sending.textProperty());
        status.setId("ai-status");
        status.setWrapText(true);
        run.setId("ai-send");
        cancel.setId("ai-cancel");
        apply.setId("ai-adopt");
        if (formula != null) {
            cancel.visibleProperty().bind(cancel.disableProperty().not());
            cancel.managedProperty().bind(cancel.visibleProperty());
        }
        cancel.setDisable(true);
        apply.setDisable(true);
        Node resultArea = output;
        if (paper()) {
            var resultScroll = new ScrollPane(output);
            resultScroll.setFitToWidth(true);
            resultScroll.setPrefViewportHeight(210);
            resultArea = resultScroll;
        }
        VBox.setVgrow(resultArea, Priority.ALWAYS);
        var help = new Button("帮助");
        help.setId("ai-help");
        help.setOnAction(event -> openHelp.run());
        var setup = new Button("AI 设置");
        setup.setId("ai-settings");
        setup.setOnAction(e -> profile.edit(this));
        var options = new HBox(9, setup, help);
        var root = new VBox(6, options);
        Runnable refresh = () -> {
            cancelRequest();
            clearResult();
            if (formula != null) loadContext();
            status.setText("AI 设置已更新，请确认发送范围。");
            updateRange();
        };
        profile.listen(refresh);
        if (paper()) {
            root.getChildren().addAll(new HBox(9, new Label("材料范围"), scope), selectFields());
        }
        initStyle(javafx.stage.StageStyle.UNDECORATED);
        var exit = new Button(formula == null ? "返回编辑" : "Esc 关闭");
        exit.setOnAction(event -> close());
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        options.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        var heading = new Label(action);
        heading.getStyleClass().add("ai-heading");
        options.getChildren().setAll(heading, spacer, setup, help, exit);
        root.getStyleClass().add("ai-panel");
        if (formula != null) {
            run.setText("重新生成");
            nearby.setId("ai-nearby");
            nearby.selectedProperty().addListener((obs, old, value) -> inputChanged());
            var original = sourceBox("ai-original", formula.source().strip());
            original.setPrefRowCount(1);
            extra.setText("更多选项");
            extra.setContent(new VBox(5, new Label("原式"), original, material, nearby, local));
            extra.setAnimated(false);
            extra.setExpanded(false);
            root.getChildren().addAll(output, status, new HBox(8, run, cancel), sending, extra);
            extra.expandedProperty().addListener((obs, old, expanded) -> {
                if (isShowing()) {
                    setHeight(expanded ? 565 : 305);
                    locate(owner);
                }
            });
            loadContext();
        } else {
            var left = new VBox(6, new Label(paper() ? "论文材料" : "原文 · " + context.sourceLabel()), materialTabs());
            VBox.setVgrow(left.getChildren().get(1), Priority.ALWAYS);
            var right = new VBox(6, new Label(paper() ? "选中内容将追加到笔记" : writing ? "整理建议" : "总结建议"), resultArea);
            var panes = new javafx.scene.control.SplitPane(left, right);
            VBox.setVgrow(panes, Priority.ALWAYS);
            root.getChildren().addAll(sending, panes, new HBox(9, run, cancel), status);
        }
        root.setPadding(new Insets(12));
        var scroll = new ScrollPane(root);
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        var scene = new Scene(scroll, formula != null ? 465 : owner.getScene().getWidth(),
                formula != null ? 305 : owner.getScene().getHeight());
        scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        setScene(scene);
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                event.consume();
                close();
            } else if (formula != null && event.getCode() == javafx.scene.input.KeyCode.TAB
                    && !material.isFocused() && !composing && !event.isShiftDown() && !event.isControlDown() && !apply.isDisabled() && apply.getScene() == scene) {
                event.consume();
                apply.fire();
            }
        });
        material.addEventFilter(javafx.scene.input.InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                event -> composing = !event.getComposed().isEmpty());
        setOnShown(event -> {
            locate(owner);
            if (formula != null) {
                if (clientFactory == null && profile.config().key().isBlank()) {
                    status.setText("请在 AI 设置中保存配置，再点击生成。");
                    run.setText("生成");
                } else if (profile.contextChoice() == null && !local.getText().isBlank()) {
                    run.setText("确认并生成");
                    status.setText("首次补全请核对接收服务和下方文字。可取消勾选，生成后记住选择。");
                    extra.setExpanded(true);
                } else send();
            }
        });
        run.setOnAction(event -> send());
        cancel.setOnAction(event -> cancelRequest());
        scope.valueProperty().addListener((obs, before, after) -> inputChanged());
        material.textProperty().addListener((obs, before, after) -> inputChanged());

        setOnHidden(event -> {
            cancelRequest();
            profile.listen(() -> {});
            var editor = owner.getScene().lookup("#note-editor");
            if (editor != null) editor.requestFocus();
        });
        updateRange();
    }

    private TabPane materialTabs() {
        var preview = new MarkdownReadView("ai-material-preview");
        var previewTab = new Tab("预览", preview.view());
        var rawTab = new Tab("Markdown 原文", material);
        var tabs = new TabPane(previewTab, rawTab);
        tabs.setId("ai-material-tabs");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.setPrefHeight(170);
        tabs.getSelectionModel().select(paper() ? rawTab : previewTab);
        previewTab.selectedProperty().addListener((obs, before, selected) -> {
            if (selected) {
                showMaterial(preview);
            }
        });
        material.textProperty().addListener((obs, before, after) -> {
            if (previewTab.isSelected()) {
                showMaterial(preview);
            }
        });
        if (previewTab.isSelected()) {
            showMaterial(preview);
        }
        return tabs;
    }

    private void locate(Stage owner) {
        var bounds = owner.getScene().getRoot().localToScreen(owner.getScene().getRoot().getBoundsInLocal());
        if (bounds == null) return;
        if (formula == null) {
            setX(bounds.getMinX());
            setY(bounds.getMinY());
            return;
        }
        var editor = (TextArea) owner.getScene().lookup("#note-editor");
        if (editor == null || !(editor.getSkin() instanceof javafx.scene.control.skin.TextAreaSkin skin)) return;
        editor.layout();
        var caret = editor.localToScreen(skin.getCaretBounds());
        if (caret == null) return;
        var screen = javafx.stage.Screen.getScreensForRectangle(caret.getMinX(), caret.getMinY(), 1, 1)
                .stream().findFirst().orElse(javafx.stage.Screen.getPrimary()).getVisualBounds();
        double below = screen.getMaxY() - caret.getMaxY() - 6;
        double above = caret.getMinY() - screen.getMinY() - 6;
        double h = Math.min(getHeight(), Math.max(above, below));
        setHeight(h);
        setX(Math.clamp(caret.getMinX(), screen.getMinX(), Math.max(screen.getMinX(), screen.getMaxX()-getWidth())));
        setY(below >= h ? caret.getMaxY()+6 : caret.getMinY()-h-6);
    }

    private void loadContext() {
        var limits = profile.limits();
        local.setText(formula.nearby().apply(limits.before(), limits.after()));
        nearby.setSelected(!local.getText().isBlank() && !Boolean.FALSE.equals(profile.contextChoice()));
        nearby.setVisible(!local.getText().isBlank());
        nearby.setManaged(nearby.isVisible());
        local.setVisible(nearby.isVisible());
        local.setManaged(local.isVisible());
    }

    private String formulaContext() {
        return nearby.isSelected() ? (local.getText() + "\n" + material.getText()).strip() : material.getText();
    }

    private static TextArea sourceBox(String id, String value) {
        var source = new TextArea(value);
        source.setId(id);
        source.setEditable(false);
        source.setWrapText(true);
        source.setPrefRowCount(2);
        return source;
    }

    private Node selectFields() {
        var grid = new FlowPane(10, 5);
        for (PaperField field : PaperField.values()) {
            var check = new CheckBox(field.label());
            check.setId("ai-field-" + field.key());
            check.setSelected(field == PaperField.QUESTION || field == PaperField.METHOD
                    || field == PaperField.CONTRIBUTIONS || field == PaperField.LIMITATIONS);
            check.selectedProperty().addListener((obs, before, after) -> inputChanged());
            requested.put(field, check);
            grid.getChildren().add(check);
        }
        return grid;
    }

    public void documentChanged() {
        if (isShowing() && !current.getAsBoolean()) {
            if (formula != null) {
                cancelRequest();
                clearResult();
                run.setDisable(true);
                status.setText("公式目标已变化，请在当前公式重新发起补全。");
                return;
            }
            apply.setDisable(true);
            run.setDisable(true);
            status.setText("原笔记已变化。结果可供查看，重新打开 AI 面板可处理当前版本。");
        }
    }

    private int tokens() {
        var limits = profile.limits();
        return formula != null ? limits.formula() : writing ? limits.writing() : paper() ? limits.paper() : limits.summary();
    }

    private int length() {
        String input = formula == null ? material.getText() : formula.source() + formulaContext();
        return input.codePointCount(0, input.length());
    }

    private void updateRange() {
        String range = paper() ? "粘贴的" + scope.getValue() : context.sourceLabel();
        if (formula != null) range = nearby.isSelected() ? "公式及附近文字" : "公式及补充要求";
        sending.setText(range + " · " + length() + " / " + profile.limits().material()
                + " 字符 · 请求输出上限 " + tokens() + " tokens\n接收服务 · " + settings.targetLabel());
    }

    private void showMaterial(MarkdownReadView materialPreview) {
        String source = material.getText();
        if (source.isBlank()) {
            source = "请先提供待处理的文本。";
        } else if (length() > profile.limits().material()) {
            source = "材料超过 " + profile.limits().material() + " 字符。请切换到「Markdown 原文」查看，缩小选区或减少粘贴的内容。";
        }
        materialPreview.show(source);
    }

    private void inputChanged() {
        updateRange();
        if (ongoing == null && !output.getChildren().isEmpty()) {
            clearResult();
            status.setText("任务输入或设置已变化，请重新执行。");
        }
    }

    private void send() {
        if (ongoing != null || !current.getAsBoolean()) {
            return;
        }
        try {
            String text = material.getText();
            if (length() > profile.limits().material()) {
                status.setText("材料超过 " + profile.limits().material() + " 字符。请缩短内容或调整 AI 设置。");
                return;
            }
            if (formula != null) {
                if (!local.getText().isBlank() && (clientFactory != null || !profile.config().key().isBlank())
                        && !Boolean.valueOf(nearby.isSelected()).equals(profile.contextChoice())) {
                    try {
                        profile.rememberContext(nearby.isSelected());
                    } catch (IOException failure) {
                        status.setText("无法保存发送范围，请在 AI 设置中重新保存。未发送请求。");
                        return;
                    }
                }
                extra.setExpanded(false);
                var task = new CompletionTask(formula.source(), formulaContext(), formula.display());
                start(task, this::showCompletion);
            } else if (writing) {
                var task = new WritingTask(text);
                start(task, this::showText);
            } else if (paper()) {
                var selected = requested.entrySet().stream().filter(entry -> entry.getValue().isSelected())
                        .map(Map.Entry::getKey).toList();
                var task = new PaperTask(text, scope.getValue(), selected);
                start(task, result -> showSuggestions(task, result));
            } else {
                start(new ReadingTask(text), this::showText);
            }
        } catch (IllegalArgumentException invalid) {
            status.setText(invalid.getMessage());
        }
    }

    private <R> void start(AITask<R> task, Consumer<AIService.Result<R>> show) {
        AIClient client = clientFactory == null ? settings.connect() : clientFactory.get();
        service = new AIService(client, ForkJoinPool.commonPool(), settings.timeoutSeconds());
        CompletableFuture<AIService.Result<R>> request;
        try {
            request = service.submit(task, context.snapshot(), tokens());
        } catch (RuntimeException failure) {
            finishRequest();
            throw new IllegalArgumentException("无法启动 AI 请求，请检查连接设置。");
        }
        clearResult();
        setBusy(true);
        status.setText("正在等待模型回答");
        ongoing = request;
        request.whenComplete((result, failure) -> Platform.runLater(() -> {
            if (ongoing != request || !isShowing()) {
                return;
            }
            finishRequest();
            Throwable cause = failure instanceof java.util.concurrent.CompletionException ? failure.getCause() : failure;
            if (cause instanceof linknote.ai.CompatibleAIClient.Truncated cut) {
                run.setText("重新生成");
                status.setText("服务端截断了回答（请求上限 " + tokens() + " tokens）。"
                        + (cut.partial.isBlank() ? "没有返回正文。" : "内容不完整，仅供复制。"));
                if (!cut.partial.isBlank()) {
                    var raw = sourceBox("ai-partial", cut.partial);
                    VBox.setVgrow(raw, Priority.ALWAYS);
                    output.getChildren().setAll(raw, copyButton("复制片段", cut.partial));
                }
            } else if (failure != null) {
                status.setText(AIService.errorMessage(failure));
            } else {
                show.accept(result);
                documentChanged();
            }
        }));
    }

    private static Button copyButton(String caption, String text) {
        var copy = new Button(caption);
        copy.setOnAction(event -> {
            var data = new ClipboardContent();
            data.putString(text);
            Clipboard.getSystemClipboard().setContent(data);
        });
        return copy;
    }

    private void showText(AIService.Result<String> result) {
        var preview = new MarkdownReadView(writing ? "writing-preview" : "ai-summary");
        preview.show(result.value());
        var raw = sourceBox(writing ? "writing-source" : "ai-summary-source", result.value());
        var tabs = new TabPane(new Tab("预览", preview.view()), new Tab("Markdown 原文", raw));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        var reject = new Button("保留原文");
        reject.setOnAction(event -> close());
        var copy = copyButton(writing ? "复制建议" : "复制总结", result.value());
        configureTextSave(result, writing ? "确认应用并保存" : "确认追加总结并保存");
        output.getChildren().setAll(tabs, new FlowPane(8, 6, reject, copy, apply));
        status.setText(writing ? "整理前 " + material.getLength() + " 字符，整理后 "
                + result.value().length() + " 字符。请核对事实和数字，确认后保存当前草稿。" : "总结已返回");
    }

    private void configureTextSave(AIService.Result<String> result, String caption) {
        apply.setText(caption);
        apply.setDisable(!current.getAsBoolean());
        apply.setOnAction(event -> {
            if (apply.isDisabled() || !current.getAsBoolean()) {
                documentChanged();
                return;
            }
            apply.setDisable(true);
            try {
                saveText.save(result.value());
                run.setDisable(true);
                status.setText((writing ? "已保存整理结果" : "已追加并保存总结"));
            } catch (IOException failure) {
                apply.setDisable(!current.getAsBoolean());
                status.setText("原稿与建议已保留。" + failure.getMessage());
            }
        });
    }

    private void showCompletion(AIService.Result<CompletionTask.CompletionResult> result) {
        if (!current.getAsBoolean()) {
            return;
        }
        if (!result.value().hasSuggestion()) {
            run.setText("重新生成");
            status.setText(result.value().hint());
            return;
        }
        String combined = result.value().formula();
        var preview = new MarkdownReadView("ai-formula-preview");
        VBox.setVgrow(preview.view(), Priority.ALWAYS);
        var code = sourceBox("ai-formula-source", combined);
        if (formula.unclosed()) {
            var mark = formula.display() ? "$$" : "$";
            code.setText(mark + combined + mark);
        }
        code.setPrefRowCount(1);
        preview.view().setPrefHeight(78);
        output.getChildren().setAll(preview.view());
        ((VBox) extra.getContent()).getChildren().add(code);
        apply.setText("Tab 接受");
        if (!apply.getStyleClass().contains("primary")) apply.getStyleClass().add("primary");
        var actions = (HBox) run.getParent();
        if (!actions.getChildren().contains(apply)) actions.getChildren().add(0, apply);
        run.setText("重新生成");
        apply.setOnAction(event -> adoptFormula(combined));
        status.setText("正在验证公式预览。");
        preview.showFormula(combined, formula.display(), valid -> {
            if (isShowing() && output.getChildren().contains(preview.view()) && current.getAsBoolean()) {
                apply.setDisable(!valid);
                status.setText((valid ? "请核对渲染结果及公式含义。"
                        : "生成公式无法渲染，请重新补全。"));
            }
        });
    }

    private void adoptFormula(String insertion) {
        if (!current.getAsBoolean()) {
            documentChanged();
            return;
        }
        try {
            formula.adopter().replace(insertion);
            close();
        } catch (IOException invalid) {
            status.setText(invalid.getMessage());
        }
    }

    private void showSuggestions(PaperTask task, AIService.Result<List<PaperTask.Suggestion>> result) {
        status.setText("基于" + task.scope() + "提取。请逐项审核。");
        for (PaperTask.Suggestion suggestion : result.value()) {
            var field = suggestion.field();
            var take = new CheckBox(field.label());
            take.setId("ai-take-" + field.key());
            take.setDisable(!suggestion.known() || field == PaperField.TITLE);
            take.selectedProperty().addListener((obs, before, after) -> updateApply());
            proposed.put(suggestion, take);
            String description = "建议：" + displayValue(suggestion.value());
            if (suggestion.known()) {
                description += "\n原文依据：" + suggestion.evidence();
                if (field == PaperField.TITLE) {
                    description += "\n如需采用标题，请使用笔记的「重命名」。";
                }
            }
            var detail = new Label(description);
            detail.setWrapText(true);
            var row = new VBox(4, take, detail);
            row.setPadding(new Insets(4, 5, 7, 5));
            output.getChildren().add(row);
        }
        apply.setOnAction(event -> adopt(task));
        output.getChildren().addAll(new Label("选中内容将追加到正文。灰色项缺少原文依据或需使用重命名。"), apply);
        updateApply();
    }

    private void adopt(PaperTask task) {
        if (!current.getAsBoolean()) {
            documentChanged();
            return;
        }
        var selected = proposed.entrySet().stream()
                .filter(entry -> !entry.getValue().isDisabled() && entry.getValue().isSelected())
                .map(Map.Entry::getKey).toList();
        if (selected.isEmpty()) {
            return;
        }
        try {
            adopter.save(selected, task.scope());
            apply.setDisable(true);
            proposed.values().forEach(check -> check.setDisable(true));
            status.setText("已保存选中字段");
        } catch (IOException failure) {
            status.setText("保存失败，建议与原草稿已保留。 " + failure.getMessage());
        }
    }

    private static String displayValue(Object value) {
        return value == null || (value instanceof List<?> list && list.isEmpty()) ? "未知" : value.toString();
    }

    private void clearResult() {
        output.getChildren().clear();
        proposed.clear();
        apply.setDisable(true);
        if (formula != null) ((VBox) extra.getContent()).getChildren().removeIf(node -> "ai-formula-source".equals(node.getId()));
        if (formula != null && apply.getParent() instanceof HBox bar) bar.getChildren().remove(apply);
    }

    private void updateApply() {
        long count = proposed.values().stream().filter(box -> !box.isDisabled() && box.isSelected()).count();
        apply.setText("追加并保存（" + count + "）");
        apply.setDisable(!current.getAsBoolean() || count == 0);
    }

    private boolean composing;

    private boolean paper() {
        return context.paper();
    }

    private void setBusy(boolean busy) {
        run.setDisable(busy || !current.getAsBoolean());
        cancel.setDisable(!busy);
        nearby.setDisable(busy);
        material.setEditable(!busy && (paper() || formula != null));
        scope.setDisable(busy);
        requested.values().forEach(check -> check.setDisable(busy));
    }

    private void finishRequest() {
        ongoing = null;
        if (service != null) {
            service.close();
            service = null;
        }
        setBusy(false);
    }

    private void cancelRequest() {
        if (ongoing == null) {
            return;
        }
        var request = ongoing;
        ongoing = null;
        request.cancel(true);
        finishRequest();
        status.setText("已取消。");
    }
}
