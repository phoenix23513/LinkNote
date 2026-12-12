package linknote.ui;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import linknote.ai.*;
import linknote.model.*;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Owns request/review UI only. Confirmed suggestions are returned to the normal save coordinator. */
public final class AIPane extends VBox implements AutoCloseable {
    public record Context(NoteSnapshot snapshot, String material, PaperData paper, int caret) { }
    private final Stage owner;
    private final Supplier<Context> context;
    private final BiPredicate<AIResultEnvelope<?>, Set<String>> adopt;
    private AIService service = new AIService(new MockAIClient(), Duration.ofSeconds(30));
    private final Label status = new Label("Mock（离线模拟）· 密钥仅保留在本次会话");
    private final TextArea result = new TextArea();
    private final Button apply = new Button("审核并保存");
    private final Button summarize = new Button("总结选区/正文"), extract = new Button("提取 Paper"), cancel = new Button("取消任务");
    private final Button formula = new Button("AI 公式补全");
    private final javafx.scene.web.WebView formulaPreview = new javafx.scene.web.WebView();
    private final VBox fieldChoices = new VBox(4);
    private final Map<String, CheckBox> choices = new LinkedHashMap<>();
    private AIResultEnvelope<?> envelope;
    private long token;
    private boolean closed;
    private boolean formulaValidated;
    public AIPane(Stage owner, Supplier<Context> context, BiPredicate<AIResultEnvelope<?>, Set<String>> adopt) {
        super(7); this.owner = owner; this.context = context; this.adopt = adopt;
        var settings = new Button("AI 设置"); settings.setId("ai-settings"); settings.setOnAction(e -> settings());
        formula.setId("ai-formula"); formula.setOnAction(e -> formula());
        formulaPreview.setPrefHeight(130); formulaPreview.setVisible(false); formulaPreview.setManaged(false);
        summarize.setId("ai-summary"); extract.setId("ai-paper"); apply.setId("ai-apply"); cancel.setId("ai-cancel");
        result.setId("ai-result"); result.setEditable(false); result.setWrapText(true); result.setPrefRowCount(6);
        status.setWrapText(true); apply.setDisable(true); cancel.setDisable(true);
        summarize.setOnAction(e -> summarize()); extract.setOnAction(e -> extract());
        cancel.setOnAction(e -> { token++; service.cancel(); busy(false); status.setText("任务已取消"); });
        apply.setOnAction(e -> {
            if (envelope == null || !valid()) { contextChanged(); return; }
            Set<String> selected = new LinkedHashSet<>(); choices.forEach((key, box) -> { if (box.isSelected()) selected.add(key); });
            if (envelope.result() instanceof PaperData && selected.isEmpty()) { status.setText("请逐项勾选要保存的字段"); return; }
            if (!confirm(envelope.result() instanceof CompletionResult ? "确认插入公式草稿" : "确认保存 AI 建议", envelope.result() instanceof CompletionResult ? "替换目标公式内部文本，保留分隔符。仅插入草稿，请手动保存。" : envelope.result() instanceof PaperData
                    ? "保存已勾选字段；AI 来源均为未核验。个人正文保留。" : "将总结追加到当前正文末尾，并通过统一入口保存。")) return;
            boolean formulaResult = envelope.result() instanceof CompletionResult;
            if (adopt.test(envelope, selected)) { apply.setDisable(true); envelope = null; status.setText(formulaResult ? "已插入草稿；请 Ctrl+S 手动保存" : "已保存采纳结果"); }
            else { contextChanged(); status.setText("未采纳；请检查冲突提示，草稿和建议仍保留"); }
        });
        getChildren().addAll(new FlowPane(5, 5, settings, summarize, extract, formula, cancel), status, result, formulaPreview, fieldChoices, apply);
    }
    public void contextChanged() {
        if (envelope != null) {
            boolean valid = valid(); apply.setDisable(!valid);
            if (!valid) status.setText("结果已过期：笔记、会话或编辑版本改变；仍可选择并复制建议");
        }
    }
    private boolean valid() {
        Context current = context.get();
        return current != null && envelope != null && current.snapshot().equals(envelope.snapshot())
                && (!(envelope.result() instanceof CompletionResult completion) || formulaValidated && current.caret() == completion.caret());
    }
    private void busy(boolean running) { summarize.setDisable(running); extract.setDisable(running); cancel.setDisable(!running); formula.setDisable(running); }
    private void formula() {
        Context current = context.get();
        if (current == null) { status.setText("请先打开笔记"); return; }
        var span = new MarkdownPreview().formulaAt(current.snapshot().body(), current.caret());
        if (span.isEmpty()) { status.setText("请把光标放入 $...$ 或 $...$ 公式内部；代码区不触发"); return; }
        var target = span.get();
        var prompt = new TextInputDialog(current.snapshot().body().substring(target.start(), target.end()));
        prompt.initOwner(owner); prompt.setTitle("AI 公式补全"); prompt.setHeaderText("编辑要发送的公式或意图（最多 1200 字符）；结果确认后插入草稿");
        prompt.showAndWait().ifPresent(material -> {
            try { send(new CompletionTask(material, target.start(), target.end(), current.caret(), target.display()), current, "仅此框中的公式意图；不发送整篇笔记"); }
            catch (IllegalArgumentException failure) { status.setText(failure.getMessage()); }
        });
    }
    private void summarize() {
        Context current = context.get();
        if (current == null) { status.setText("请先打开笔记"); return; }
        send(new ReadingTask(current.material()), current, "选区；无选区时为当前编辑正文");
    }
    private void extract() {
        Context current = context.get();
        if (current == null || current.paper() == null) { status.setText("请先新建或打开 Paper"); return; }
        var dialog = new Dialog<ButtonType>(); dialog.initOwner(owner); dialog.setTitle("Paper 提取材料");
        var material = new TextArea(current.material()); material.setWrapText(true); material.setPrefRowCount(8);
        var scope = new ComboBox<String>(); scope.getItems().addAll("abstract", "excerpt", "full_text"); scope.setValue("abstract");
        var selected = new LinkedHashMap<String, CheckBox>(); var fields = new FlowPane(8, 5);
        for (String field : PaperData.EDITABLE) if (!field.equals("evidence_scope")) {
            var box = new CheckBox(field); box.setSelected(true); fields.getChildren().add(box); selected.put(field, box);
        }
        dialog.getDialogPane().setContent(new VBox(8, new Label("粘贴材料；仅发送此框内容。选择材料范围与提取字段："), scope, fields, material));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL); dialog.setResizable(true);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        Set<String> names = new LinkedHashSet<>(); selected.forEach((key, box) -> { if (box.isSelected()) names.add(key); });
        if (names.isEmpty()) { status.setText("至少选择一个提取字段"); return; }
        send(new PaperTask(material.getText(), scope.getValue(), names), current, "用户粘贴的 " + scope.getValue() + " 材料；字段 " + names);
    }
    private <R> void send(AITask<R> task, Context current, String scope) {
        AIRequest request;
        try { request = task.buildRequest(); } catch (IllegalArgumentException failure) { status.setText(failure.getMessage()); return; }
        var prompt = new Alert(Alert.AlertType.CONFIRMATION); prompt.initOwner(owner); prompt.setTitle("确认 AI 发送范围");
        prompt.setHeaderText(service.mode() + " · " + request.material().length() + " 字符");
        var text = new TextArea(request.material()); text.setEditable(false); text.setWrapText(true); text.setPrefRowCount(10);
        prompt.getDialogPane().setContent(new VBox(8, new Label(scope + "。以下为完整发送材料："), text)); prompt.setResizable(true);
        if (prompt.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        long run = ++token; formulaValidated = false; envelope = null; apply.setDisable(true); choices.clear(); fieldChoices.getChildren().clear(); result.clear();
        formulaPreview.setVisible(false); formulaPreview.setManaged(false);
        busy(true); status.setText(service.mode() + " · 执行中（可继续编辑或取消）");
        service.submit(task, current.snapshot()).whenComplete((value, error) -> Platform.runLater(() -> {
            if (closed || run != token) return;
            busy(false);
            if (error != null) {
                Throwable cause = error; while (cause.getCause() != null) cause = cause.getCause();
                status.setText("AI 失败：" + friendlyFailure(cause)); return;
            }
            envelope = value;
            if (value.result() instanceof PaperData paper) {
                var description = new StringBuilder("Paper 建议；基于 " + paper.display("evidence_scope") + "；所有来源待核验\n");
                for (String field : PaperData.EDITABLE) {
                    Object proposed = paper.value(field);
                    boolean known = proposed != null && (!(proposed instanceof List<?> list) || !list.isEmpty());
                    description.append(field).append(": ").append(known ? paper.display(field) : "未知 / 材料未说明").append('\n');
                    var box = new CheckBox(field + "：" + current.paper().display(field) + " → " + paper.display(field));
                    box.setSelected(false); box.setDisable(!known); box.setWrapText(true); choices.put(field, box); fieldChoices.getChildren().add(box);
                }
                result.setText(description.toString());
            } else if (value.result() instanceof CompletionResult completion) {
                result.setText(value.mode() + "\n" + completion.latex());
                formulaPreview.setVisible(true); formulaPreview.setManaged(true);
                String delimiter = completion.display() ? "$" : "$";
                formulaPreview.getEngine().loadContent(new MarkdownPreview().render(delimiter + completion.latex() + delimiter));
                apply.setDisable(true);
                formulaPreview.getEngine().getLoadWorker().stateProperty().addListener((o,a,b) -> {
                    if (b == javafx.concurrent.Worker.State.SUCCEEDED && envelope == value) {
                        boolean invalid = Boolean.TRUE.equals(formulaPreview.getEngine().executeScript("!!document.querySelector('.math-error') || !document.querySelector('.katex')"));
                        if (invalid) { envelope = null; apply.setDisable(true); status.setText("公式渲染校验失败；建议仅供复制，原文保留"); }
                        else { formulaValidated = true; contextChanged(); if (valid()) status.setText("公式可渲染；确认后仅插入草稿，再手动保存"); }
                    }
                });
            } else result.setText(value.mode() + "\n" + value.result());
            status.setText("待审核；尚未写入文件。文本可直接选择复制。");
            apply.setDisable(value.result() instanceof CompletionResult);
            if (!(value.result() instanceof CompletionResult)) contextChanged();
        }));
    }
    public void settings() {
        var dialog = new Dialog<ButtonType>(); dialog.initOwner(owner); dialog.setTitle("AI 设置（仅本次会话）");
        var mock = new CheckBox("使用 Mock 离线模拟"); mock.setSelected(true);
        var endpoint = new TextField("https://api.openai.com/v1/chat/completions");
        var model = new TextField(""); var key = new PasswordField(); var timeout = new TextField("30");
        var scenario = new ComboBox<MockAIClient.Scenario>(); scenario.getItems().setAll(MockAIClient.Scenario.values()); scenario.setValue(MockAIClient.Scenario.SUCCESS);
        var warning = new Label("使用兼容 Chat Completions 的完整 HTTPS 地址。密钥不写入笔记库或磁盘。"); warning.setWrapText(true);
        var error = new Label(); error.setWrapText(true); error.setId("ai-connection-status");
        var test = new Button("测试连接"); test.setId("ai-test-connection");
        var testing = new java.util.concurrent.atomic.AtomicReference<AIService>();
        var testFuture = new java.util.concurrent.atomic.AtomicReference<CompletableFuture<?>>();
        test.setOnAction(event -> {
            try {
                int seconds = Integer.parseInt(timeout.getText()); if (seconds < 1 || seconds > 180) throw new IllegalArgumentException("超时范围 1–180 秒");
                AIClient client = mock.isSelected() ? new MockAIClient(scenario.getValue()) : new CompatibleAIClient(new AISettings(URI.create(endpoint.getText().strip()), model.getText(), key.getText(), Duration.ofSeconds(seconds)));
                var probe = new AIService(client, Duration.ofSeconds(seconds)); testing.set(probe);
                error.setText("测试中：只发送 LinkNote 连接测试文本，不发送笔记。" + client.mode()); test.setDisable(true);
                var task = new AITask<String>() {
                    public AIRequest buildRequest() { return new AIRequest("Connection test. Reply OK only.", "LinkNote connection test; no note content."); }
                    public String parseResponse(AIResponse response) { return response.text(); }
                };
                var future = probe.submit(task, null); testFuture.set(future);
                future.whenComplete((value, failure) -> {
                    probe.close();
                    Platform.runLater(() -> {
                        if (!dialog.isShowing() || testing.get() != probe) return;
                        test.setDisable(false);
                        if (failure == null) error.setText("连接成功：" + value.mode() + "，收到有效 Chat Completions 文本响应。");
                        else {
                            Throwable cause = failure; while (cause.getCause() != null) cause = cause.getCause();
                            error.setText("连接失败：" + friendlyFailure(cause));
                        }
                    });
                });
            } catch (IllegalArgumentException failure) { error.setText("连接配置无效：" + failure.getMessage()); }
        });
        dialog.setOnHidden(event -> { var future = testFuture.get(); if (future != null) future.cancel(true); var probe = testing.get(); if (probe != null) probe.close(); });
        dialog.getDialogPane().setContent(new VBox(7, warning, mock, new Label("Mock 场景"), scenario,
                new Label("Endpoint"), endpoint, new Label("Model"), model, new Label("API Key"), key, new Label("超时秒数（1–180）"), timeout, test, error));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try {
                int seconds = Integer.parseInt(timeout.getText()); if (seconds < 1 || seconds > 180) throw new IllegalArgumentException("超时范围 1–180 秒");
                AIClient client = mock.isSelected() ? new MockAIClient(scenario.getValue()) : new CompatibleAIClient(new AISettings(URI.create(endpoint.getText().strip()), model.getText(), key.getText(), Duration.ofSeconds(seconds)));
                token++; service.close(); service = new AIService(client, Duration.ofSeconds(seconds)); envelope = null;
                apply.setDisable(true); busy(false); status.setText(service.mode() + " · 配置仅保留本次会话"); key.clear();
            } catch (IllegalArgumentException failure) { error.setText(failure.getMessage()); event.consume(); }
        });
        dialog.showAndWait(); key.clear();
    }
    private static String friendlyFailure(Throwable cause) {
        if (cause instanceof TimeoutException || cause instanceof java.net.http.HttpTimeoutException) return "请求超时；请检查网络或调大超时后重试";
        if (cause instanceof java.net.ConnectException || cause instanceof java.net.UnknownHostException) return "无法连接服务器；请检查 endpoint、网络与代理";
        if (cause instanceof javax.net.ssl.SSLException) return "TLS 连接失败；请检查服务地址及系统证书信任";
        if (cause instanceof com.fasterxml.jackson.core.JacksonException) return "响应 JSON 解析失败；服务需兼容 Chat Completions";
        if (cause instanceof CancellationException) return "请求已取消";
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
    private boolean confirm(String heading, String details) {
        var prompt = new Alert(Alert.AlertType.CONFIRMATION, details, ButtonType.OK, ButtonType.CANCEL);
        prompt.initOwner(owner); prompt.setHeaderText(heading); return prompt.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }
    @Override public void close() { closed = true; token++; service.close(); }
}
