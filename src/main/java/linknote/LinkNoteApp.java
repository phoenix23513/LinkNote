package linknote;

import javafx.animation.PauseTransition;
import javafx.application.*;
import javafx.concurrent.Worker;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.web.WebView;
import javafx.stage.*;
import javafx.util.Duration;
import linknote.ai.*;
import linknote.links.*;
import linknote.model.*;
import linknote.storage.*;
import linknote.ui.*;
import org.w3c.dom.Element;
import org.w3c.dom.events.EventTarget;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Composition and document lifecycle. Forms, graph, AI transport and storage have separate classes. */
public final class LinkNoteApp extends Application {
    private static final Path SAMPLE_NOTE = Path.of("sample_vault", "notes", "matrix_blocking.md");
    private final MarkdownPreview markdown = new MarkdownPreview();
    private Stage stage;
    private BorderPane view;
    private Node workspace;
    private TreeView<Path> tree;
    private ListView<NoteService.SearchHit> results;
    private TextField title, search;
    private TextArea editor;
    private WebView preview;
    private Label folderLabel, status;
    private Button saveButton;
    private TitledPane backlinks;
    private VBox backlinkEntries;
    private PaperEditor paperForm;
    private AIPane ai;
    private GraphWindow graph;
    private JavaCompletionPopup completion;
    private PauseTransition previewDelay;
    private MarkdownNoteRepository repository;
    private NoteService service;
    private NoteCatalog catalog;
    private LinkIndex linkIndex;
    private Note currentNote;
    private boolean populating;
    private long revision;
    private String savedPaperSignature = "";
    public static void main(String[] args) { launch(args); }
    @Override public void start(Stage window) {
        stage = window;
        view = buildView();
        previewDelay = new PauseTransition(Duration.millis(200)); previewDelay.setOnFinished(e -> refreshPreview());
        preview.getEngine().getLoadWorker().stateProperty().addListener((o,a,b) -> { if (b == Worker.State.SUCCEEDED) connectPreviewLinks(); });
        title.textProperty().addListener((o,a,b) -> changed());
        editor.textProperty().addListener((o,a,b) -> { changed(); if (!populating && currentNote != null) previewDelay.playFromStart(); });
        paperForm.onChanged(this::changed);
        completion = new JavaCompletionPopup(editor);
        editor.caretPositionProperty().addListener((o,a,b) -> ai.contextChanged());
        var scene = new Scene(view, 1400, 840);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/linknote.css")).toExternalForm());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN), this::saveCurrentNote);
        stage.setTitle("LinkNote 1.2"); stage.setMinWidth(1000); stage.setMinHeight(650); stage.setScene(scene);
        stage.setOnCloseRequest(e -> { if (!confirmLeave()) e.consume(); });
        stage.setOnHidden(e -> { previewDelay.stop(); ai.close(); if (graph != null) graph.close(); });
        stage.show();
    }
    private BorderPane buildView() {
        status = new Label("未打开笔记"); status.setId("save-status");
        var brand = new Label("LinkNote 1.2"); brand.getStyleClass().add("brand");
        saveButton = button("保存", "save-button", this::saveCurrentNote); saveButton.setDisable(true);
        var tools = new FlowPane(8, 7, brand, button("打开笔记库", "vault-button", this::chooseVault),
                button("打开文件", "open-button", this::chooseFile), button("打开示例", "example-button", this::openExample),
                button("新建文件夹", "folder-button", this::createFolder), button("新建笔记", "new-button", () -> chooseNewNote(false)),
                button("新建 Paper", "paper-button", () -> chooseNewNote(true)), saveButton,
                button("文件重命名", "rename-button", this::renameFile), button("删除", "delete-button", this::deleteCurrent),
                button("恢复", "restore-button", this::restoreNote), button("刷新", "refresh-button", this::refreshVault),
                button("图谱", "graph-button", this::showGraph),
                button("插入图片", "image-button", this::insertImage), button("分享 ZIP", "share-button", this::exportNote));
        tools.getStyleClass().add("toolbar");
        workspace = buildWorkspace();
        var welcome = new VBox(15, new Label("打开一个笔记库或 Markdown 文件"), button("打开文件", "welcome-open-button", this::chooseFile));
        welcome.setId("welcome"); welcome.setAlignment(Pos.CENTER);
        return new BorderPane(welcome, tools, null, status, null);
    }
    private Node buildWorkspace() {
        folderLabel = new Label(); folderLabel.setWrapText(true);
        tree = new TreeView<>(); tree.setId("vault-tree"); tree.setPrefHeight(180);
        tree.setCellFactory(v -> new TreeCell<>() {
            @Override protected void updateItem(Path item, boolean empty) {
                super.updateItem(item, empty); setText(empty || item == null ? null : item.getFileName().toString());
                setTooltip(empty || item == null ? null : new Tooltip(item.toString()));
            }
        });
        tree.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> {
            if (!populating && b != null && service != null) service.notes().stream().filter(n -> n.path().equals(b.getValue())).findFirst().ifPresent(this::openNote);
        });
        search = new TextField(); search.setId("search-field"); search.setPromptText("搜索标题和正文（多个词空格分隔）");
        search.textProperty().addListener((o,a,b) -> refreshSearch());
        results = new ListView<>(); results.setId("notes-list"); results.setPlaceholder(new Label("没有匹配的已保存笔记"));
        results.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(NoteService.SearchHit hit, boolean empty) {
                super.updateItem(hit, empty);
                if (empty || hit == null) { setText(null); setTooltip(null); }
                else { setText((hit.note().isPaper() ? "[Paper] " : "") + hit.note().title() + "\n" + hit.path() + "\n" + hit.snippet()); setTooltip(new Tooltip(hit.note().path().toString())); }
            }
        });
        results.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> { if (!populating && b != null) openNote(b.note()); });
        var library = new VBox(8, new Label("目录树（选中文件夹后在其中新建）"), folderLabel, tree, search, results);
        library.setMinWidth(210); library.setPrefWidth(270); VBox.setVgrow(tree, Priority.SOMETIMES); VBox.setVgrow(results, Priority.ALWAYS);
        title = new TextField(); title.setId("note-title"); title.setPromptText("笔记标题");
        editor = new TextArea(); editor.setId("note-editor"); editor.setWrapText(true);
        paperForm = new PaperEditor(); paperForm.setVisible(false); paperForm.setManaged(false);
        var editPane = new VBox(7, title, paperForm, editor); VBox.setVgrow(editor, Priority.ALWAYS);
        preview = new WebView(); preview.setId("note-preview"); preview.setMinWidth(0); preview.setMinHeight(100); preview.setContextMenuEnabled(false);
        preview.getEngine().setCreatePopupHandler(features -> null);
        backlinkEntries = new VBox(4); var backlinkScroll = new ScrollPane(backlinkEntries); backlinkScroll.setFitToWidth(true); backlinkScroll.setPrefViewportHeight(90);
        backlinks = new TitledPane("引用此笔记", backlinkScroll); backlinks.setId("backlinks"); backlinks.setAnimated(false);
        ai = new AIPane(stage, this::aiContext, this::adoptAI);
        var aiDrawer = new TitledPane("AI 阅读与论文提取", ai); aiDrawer.setAnimated(false);
        var details = new VBox(8, preview, backlinks, aiDrawer); VBox.setVgrow(preview, Priority.ALWAYS);
        var split = new SplitPane(library, editPane, details); split.setDividerPositions(.20, .58); split.getStyleClass().add("workspace");
        return split;
    }
    private Button button(String caption, String id, Runnable action) { var button = new Button(caption); button.setId(id); button.setOnAction(e -> action.run()); return button; }
    private void changed() {
        if (populating || currentNote == null) return;
        revision++; refreshDraftStatus(); ai.contextChanged();
    }
    private void openExample() {
        try { openFile(Files.isRegularFile(SAMPLE_NOTE) ? SAMPLE_NOTE : SampleVault.create()); }
        catch (IOException failure) { showMessage("示例载入失败", failure.getMessage()); }
    }
    private void chooseVault() { var path = chooseDirectory("选择笔记库"); if (path != null) openVault(path, null); }
    private Path chooseDirectory(String caption) {
        var chooser = new DirectoryChooser(); chooser.setTitle(caption);
        if (repository != null) chooser.setInitialDirectory(repository.root().toFile());
        var file = chooser.showDialog(stage); return file == null ? null : file.toPath();
    }
    private void chooseFile() {
        var chooser = new FileChooser(); chooser.setTitle("打开 Markdown"); chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Markdown", "*.md", "*.MD"));
        if (repository != null) chooser.setInitialDirectory(repository.root().toFile());
        var file = chooser.showOpenDialog(stage); if (file != null) openFile(file.toPath());
    }
    void openFile(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        Path root = repository != null && absolute.startsWith(repository.root()) ? repository.root() : absolute.getParent();
        openVault(root, absolute);
    }
    void openVault(Path directory, Path requested) {
        if (!confirmLeave()) return;
        try {
            var nextRepository = new MarkdownNoteRepository(directory);
            var pending = nextRepository.pendingRenames();
            if (!pending.isEmpty()) {
                if (!confirm("发现未完成重命名", "必须先恢复操作记录，冲突文件将保留并提示人工处理。是否尝试安全恢复？")) return;
                for (Path operation : pending) nextRepository.recoverRename(operation);
            }
            var next = new NoteService(nextRepository);
            Note selected = requested == null ? next.notes().stream().findFirst().orElse(null)
                    : next.notes().stream().filter(note -> note.path().equals(requested)).findFirst().orElseThrow(() -> new IOException("文件无法载入，检查 UUID、YAML 或是否位于恢复目录"));
            if (selected != null && selected.yaml() == null) {
                if (!confirmImport(selected)) return;
                selected = nextRepository.importMarkdown(selected); next.refresh();
            }
            service = next; repository = nextRepository; currentNote = null;
            refreshLibrary(); view.setCenter(workspace); displayNote(selected);
            if (!next.problems().isEmpty()) showMessage("部分文件未载入", String.join("\n", next.problems()));
        } catch (IOException error) { showMessage("无法打开笔记库", error.getMessage()); }
    }
    private boolean confirmImport(Note note) {
        return confirm("导入外部 Markdown", note.path() + "\n尚无 LinkNote 元数据。确认后补齐稳定 UUID、标题和时间；正文保留。");
    }
    private Path selectedDirectory() {
        var selected = tree.getSelectionModel().getSelectedItem();
        if (selected != null && Files.isDirectory(selected.getValue())) return selected.getValue();
        if (currentNote != null) return currentNote.path().getParent();
        return repository == null ? null : repository.root();
    }
    private void chooseNewNote(boolean paper) {
        var prompt = new TextInputDialog(); prompt.initOwner(stage); prompt.setTitle(paper ? "新建 Paper" : "新建笔记"); prompt.setHeaderText("输入笔记标题");
        var answer = prompt.showAndWait(); if (answer.isEmpty()) return;
        Path directory = selectedDirectory(); if (directory == null) directory = chooseDirectory("选择笔记库目录");
        if (directory == null || !confirmLeave()) return;
        createNote(directory, answer.get(), paper);
    }
    void createNote(Path directory, String newTitle) { createNote(directory, newTitle, false); }
    private void createNote(Path directory, String newTitle, boolean paper) {
        if (!confirmLeave()) return;
        try {
            if (service == null || !directory.toAbsolutePath().normalize().startsWith(repository.root())) {
                repository = new MarkdownNoteRepository(directory); service = new NoteService(repository);
            }
            Note created = service.create(directory, newTitle, paper); refreshLibrary(); view.setCenter(workspace); displayNote(created); editor.requestFocus();
        } catch (IOException error) { showMessage("无法新建笔记", error.getMessage()); }
    }
    private void createFolder() {
        if (repository == null) { chooseVault(); if (repository == null) return; }
        var prompt = new TextInputDialog(); prompt.initOwner(stage); prompt.setTitle("新建文件夹"); prompt.setHeaderText("在选中目录中新建");
        prompt.showAndWait().ifPresent(name -> { try { repository.createFolder(selectedDirectory(), name); refreshLibrary(); } catch (IOException error) { showMessage("新建失败", error.getMessage()); } });
    }
    private void openNote(Note listed) {
        if (currentNote != null && currentNote.path().equals(listed.path())) return;
        if (!confirmLeave()) return;
        try {
            Note read = repository.read(listed.path());
            if (!read.id().equals(listed.id()) || !read.title().equals(listed.title())) throw new IOException("身份或标题已在外部改变，请刷新");
            if (read.yaml() == null) { if (!confirmImport(read)) return; read = repository.importMarkdown(read); }
            service.refresh(); refreshLibrary(); displayNote(read);
        } catch (IOException error) { showMessage("无法打开笔记", error.getMessage()); }
    }
    private void displayNote(Note note) {
        if (completion != null) completion.hide();
        currentNote = note; revision++; populating = true;
        title.setText(note == null ? "" : note.title()); editor.setText(note == null ? "" : note.body());
        boolean paper = note instanceof PaperNote;
        paperForm.setVisible(paper); paperForm.setManaged(paper);
        if (note instanceof PaperNote p) paperForm.display(p.paper());
        savedPaperSignature = paperForm.signature();
        title.setDisable(note == null); editor.setDisable(note == null); populating = false;
        refreshDraftStatus(); refreshPreview(); showBacklinks(); ai.contextChanged();
    }
    private void refreshLibrary() throws IOException {
        catalog = service.catalog(); linkIndex = service.index();
        folderLabel.setText(repository.root() + (service.problems().isEmpty() ? "" : " · " + service.problems().size() + " 篇未载入"));
        var rootItem = new TreeItem<>(repository.root()); rootItem.setExpanded(true); Map<Path, TreeItem<Path>> folders = new HashMap<>(); folders.put(repository.root(), rootItem);
        var directories = repository.directories().stream().sorted(Comparator.comparingInt(Path::getNameCount).thenComparing(Path::toString)).toList();
        for (Path directory : directories) if (!directory.equals(repository.root())) {
            var item = new TreeItem<>(directory); item.setExpanded(true); folders.put(directory, item); folders.get(directory.getParent()).getChildren().add(item);
        }
        for (Note note : service.notes()) folders.get(note.path().getParent()).getChildren().add(new TreeItem<>(note.path()));
        populating = true; tree.setRoot(rootItem); populating = false; refreshSearch();
        if (graph != null) graph.refresh(service);
    }
    private void refreshSearch() {
        if (service == null || results == null) return;
        populating = true; results.getItems().setAll(service.search(search.getText())); populating = false;
    }
    private boolean isDirty() {
        return currentNote != null && (!currentNote.body().equals(editor.getText()) || !currentNote.title().equals(title.getText())
                || currentNote.isPaper() && !savedPaperSignature.equals(paperForm.signature()));
    }
    private void refreshDraftStatus() {
        boolean dirty = isDirty(); saveButton.setDisable(!dirty);
        status.setText(currentNote == null ? "笔记库已打开；请新建笔记" : (dirty ? "未保存修改（尚未进入搜索/图谱） · " : "已保存 · ") + currentNote.path().getFileName());
        stage.setTitle("LinkNote 1.2" + (currentNote == null ? "" : " · " + title.getText() + (dirty ? " *" : "")));
    }
    private boolean saveCurrentNote() {
        if (!isDirty()) return true;
        try {
            PaperData paper = currentNote.isPaper() ? paperForm.read() : null;
            Note saved = currentNote.title().equals(title.getText().strip())
                    ? service.save(currentNote, title.getText(), editor.getText(), paper)
                    : renameConfirmed(currentNote.path(), title.getText(), editor.getText(), paper);
            if (saved == null) return false;
            refreshLibrary(); displayNote(saved); return true;
        } catch (NoteService.SavedButIndexException partial) {
            catalog = null; linkIndex = null; refreshSearch(); if (graph != null) graph.invalidate();
            displayNote(partial.saved()); status.setText(partial.getMessage()); showMessage("文件已保存，索引待重建", partial.getMessage()); return true;
        } catch (IOException | IllegalArgumentException error) { status.setText("保存失败，草稿仍在编辑区"); showMessage("保存失败", error.getMessage()); return false; }
    }
    private Note renameConfirmed(Path destination, String newTitle, String body, PaperData paper) throws IOException {
        var plan = service.prepareRename(currentNote, destination, newTitle, body, paper);
        String affected = plan.changes().stream().map(change -> repository.root().relativize(change.original().path()).toString()).collect(java.util.stream.Collectors.joining("\n"));
        if (!confirm("确认重命名并更新引用", "将备份并更新下列文件，引用改用根相对路径。代码区保持原文。\n" + affected)) return null;
        return service.commitRename(plan);
    }
    private void renameFile() {
        if (currentNote == null || !confirmLeave()) return;
        var prompt = new TextInputDialog(currentNote.path().getFileName().toString()); prompt.initOwner(stage); prompt.setTitle("文件重命名"); prompt.setHeaderText("输入新的 .md 文件名（同一目录）");
        prompt.showAndWait().ifPresent(name -> {
            try { Note saved = renameConfirmed(currentNote.path().resolveSibling(name), currentNote.title(), currentNote.body(), currentNote instanceof PaperNote p ? p.paper() : null); if (saved != null) { refreshLibrary(); displayNote(saved); } }
            catch (NoteService.SavedButIndexException partial) {
                catalog = null; linkIndex = null; refreshSearch(); if (graph != null) graph.invalidate();
                displayNote(partial.saved()); status.setText(partial.getMessage()); showMessage("文件已保存，索引待重建", partial.getMessage());
            }
            catch (IOException | IllegalArgumentException error) { showMessage("重命名失败", error.getMessage()); }
        });
    }
    private void deleteCurrent() {
        if (currentNote == null || !confirmLeave()) return;
        if (!confirm("删除笔记并保留恢复副本", currentNote.path() + "\n有效入链 " + linkIndex.backlinks(currentNote).size() + " 个。删除后这些链接会失效，可从恢复入口找回。")) return;
        try { service.delete(currentNote); refreshLibrary(); displayNote(service.notes().stream().findFirst().orElse(null)); }
        catch (IOException error) { showMessage("删除失败", error.getMessage()); }
    }
    private void restoreNote() {
        if (repository == null || !confirmLeave()) return;
        try {
            var entries = repository.recoveries(); if (entries.isEmpty()) { showMessage("恢复", "没有可恢复笔记"); return; }
            var prompt = new ChoiceDialog<>(entries.getFirst(), entries); prompt.initOwner(stage); prompt.setTitle("恢复已删除笔记"); prompt.setHeaderText("恢复到原路径；已存在文件不会被覆盖");
            var choice = prompt.showAndWait(); if (choice.isPresent()) { Note restored = service.restore(choice.get()); refreshLibrary(); displayNote(restored); }
        } catch (IOException error) { showMessage("恢复失败", error.getMessage()); }
    }
    private void refreshVault() {
        if (repository != null) openVault(repository.root(), currentNote == null ? null : currentNote.path());
    }
    private void showGraph() { if (service != null && service.isHealthy()) { if (graph == null) graph = new GraphWindow(stage, this::openNote); graph.show(service); } }
    private AIPane.Context aiContext() {
        if (currentNote == null || service == null || !service.isHealthy()) return null;
        var snapshot = new NoteSnapshot(service.session(), currentNote.id(), revision, editor.getText(), title.getText() + "\u0000" + (currentNote.isPaper() ? paperForm.signature() : ""), currentNote.fingerprint());
        String material = editor.getSelectedText().isEmpty() ? editor.getText() : editor.getSelectedText();
        return new AIPane.Context(snapshot, material, currentNote instanceof PaperNote p ? p.paper() : null, editor.getCaretPosition());
    }
    private boolean adoptAI(AIResultEnvelope<?> envelope, Set<String> selected) {
        var context = aiContext();
        if (context == null || !context.snapshot().equals(envelope.snapshot())) { showMessage("结果已过期", "编辑版本或笔记已改变，请重新执行或复制建议"); return false; }
        if (envelope.result() instanceof CompletionResult formula) {
            if (editor.getCaretPosition() != formula.caret()) { showMessage("公式位置已改变", "请重新执行公式补全"); return false; }
            try {
                Note disk = repository.read(currentNote.path());
                if (!disk.fingerprint().equals(currentNote.fingerprint())) throw new IOException("磁盘文件已被其他程序修改");
                editor.replaceText(formula.start(), formula.end(), formula.latex());
                return true;
            } catch (IOException failure) { showMessage("无法插入公式", failure.getMessage()); return false; }
        }
        if (envelope.result() instanceof PaperData data) {
            try { paperForm.display(paperForm.read().accept(data, selected)); changed(); }
            catch (IllegalArgumentException error) { showMessage("字段无效", error.getMessage()); return false; }
        } else editor.appendText("\n\n## AI 阅读总结（" + envelope.mode() + "，待核验）\n" + envelope.result() + "\n");
        return saveCurrentNote();
    }
    private void insertImage() {
        if (currentNote == null) return;
        var chooser = new FileChooser(); chooser.setTitle("插入 PNG/JPEG 图片"); chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG/JPEG", "*.png", "*.jpg", "*.jpeg"));
        var source = chooser.showOpenDialog(stage); if (source == null) return;
        try { String url = new AssetService(repository.root()).importImage(currentNote, source.toPath()); editor.insertText(editor.getCaretPosition(), "![图片](" + url + ")"); }
        catch (IOException failure) { showMessage("图片导入失败", failure.getMessage()); }
    }
    private void exportNote() {
        if (currentNote == null || !confirmLeave()) return;
        var chooser = new FileChooser(); chooser.setTitle("导出单篇笔记及图片 ZIP"); chooser.setInitialFileName("LinkNote-share.zip"); chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP", "*.zip"));
        var destination = chooser.showSaveDialog(stage); if (destination == null) return;
        try { new AssetService(repository.root()).export(currentNote, destination.toPath()); status.setText("已导出单篇 ZIP；接收者解压后打开 note.md"); }
        catch (IOException | IllegalArgumentException failure) { showMessage("分享失败；原文件和已有包保留", failure.getMessage()); }
    }
    private boolean confirm(String heading, String details) {
        var prompt = new Alert(Alert.AlertType.CONFIRMATION, details, ButtonType.OK, ButtonType.CANCEL); prompt.initOwner(stage); prompt.setHeaderText(heading);
        return prompt.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }
    private void showBacklinks() {
        backlinkEntries.getChildren().clear();
        if (currentNote == null || linkIndex == null) { backlinks.setText("引用此笔记"); return; }
        var sources = linkIndex.backlinks(currentNote); backlinks.setText("引用此笔记 · " + sources.size());
        for (Note source : sources) { var link = new Button(source.title()); link.getStyleClass().add("backlink-button"); link.setTooltip(new Tooltip(source.path().toString())); link.setOnAction(e -> openNote(source)); backlinkEntries.getChildren().add(link); }
        if (sources.isEmpty()) backlinkEntries.getChildren().add(new Label("暂无反链"));
    }
    private boolean confirmLeave() {
        if (!isDirty()) {
            return true;
        }
        var save = new ButtonType("保存", ButtonBar.ButtonData.YES);
        var discard = new ButtonType("放弃修改", ButtonBar.ButtonData.NO);
        var cancel = new ButtonType("继续编辑", ButtonBar.ButtonData.CANCEL_CLOSE);
        var prompt = new Alert(Alert.AlertType.CONFIRMATION, "当前笔记还有未保存的修改。", save, discard, cancel);
        prompt.initOwner(stage);
        prompt.setHeaderText(currentNote.title());
        var choice = prompt.showAndWait().orElse(cancel);
        return choice == discard || (choice == save && saveCurrentNote());
    }

    private void refreshPreview() {
        previewDelay.stop();
        if (currentNote == null || repository == null) { preview.getEngine().loadContent(markdown.render(editor.getText()), "text/html"); return; }
        try {
            var assets = new AssetService(repository.root());
            preview.getEngine().loadContent(markdown.render(editor.getText(), url -> {
                try { return assets.dataUri(currentNote, url); }
                catch (IOException failure) { throw new java.io.UncheckedIOException(failure.getMessage(), failure); }
            }), "text/html");
        } catch (IOException failure) { status.setText("图片服务失败：" + failure.getMessage()); }

    }

    private void connectPreviewLinks() {
        var document = preview.getEngine().getDocument();
        if (document == null) {
            return;
        }
        var anchors = document.getElementsByTagName("a");
        for (int index = 0; index < anchors.getLength(); index++) {
            var anchor = (Element) anchors.item(index);
            String target = anchor.getAttribute("data-linknote-target");
            if (!target.isBlank() && catalog != null) {
                var resolution = catalog.resolve(target);
                if (resolution.match() != NoteCatalog.Match.FOUND) {
                    anchor.setAttribute("style", "color:#b04432;text-decoration:underline wavy");
                    anchor.setAttribute("title", resolution.match() == NoteCatalog.Match.AMBIGUOUS ? "同名标题：请使用根相对路径" : "失效链接：目标不存在");
                }
            }
            ((EventTarget) anchor).addEventListener("click", event -> {
                event.preventDefault();
                if (!target.isBlank()) {
                    Platform.runLater(() -> {
                        if (document.equals(preview.getEngine().getDocument())) {
                            followLink(target);
                        }
                    });
                }
            }, false);
        }
    }

    private void followLink(String target) {
        if (catalog == null || !service.isHealthy()) { showMessage("索引待重建", "请先刷新笔记库"); return; }
        var resolution = catalog.resolve(target);
        if (resolution.match() == NoteCatalog.Match.FOUND) {
            openNote(resolution.note());
        } else {
            showMessage("无法打开链接", (resolution.match() == NoteCatalog.Match.AMBIGUOUS ? "标题重名，请使用根相对路径，如 [[notes/name]]。" : "目标不存在或语法不受支持。") + "\n\n[[" + target + "]]");
        }
    }

    private void showMessage(String heading, String details) {
        var dialog = new Alert(Alert.AlertType.WARNING, details, ButtonType.OK);
        dialog.initOwner(stage);
        dialog.setTitle("LinkNote");
        dialog.setHeaderText(heading);
        dialog.setResizable(true);
        dialog.showAndWait();
    }
}
