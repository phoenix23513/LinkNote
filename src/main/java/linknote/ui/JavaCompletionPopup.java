package linknote.ui;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.input.*;
import linknote.editor.JavaCompletion;

/** Keyboard-controlled candidates bind to one exact prefix, body and caret. */
public final class JavaCompletionPopup {
    private final TextArea editor;
    private final JavaCompletion completion = new JavaCompletion();
    private final ContextMenu menu = new ContextMenu();
    private final ListView<JavaCompletion.Candidate> candidates = new ListView<>();
    private JavaCompletion.Offer offer;
    private boolean applying;
    public JavaCompletionPopup(TextArea editor) {
        this.editor = editor; menu.setAutoFix(true); menu.setAutoHide(true);
        candidates.setId("java-completion-list"); candidates.setPrefSize(300, 170);
        candidates.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(JavaCompletion.Candidate item, boolean empty) { super.updateItem(item, empty); setText(empty || item == null ? null : item.label()); }
        });
        menu.getItems().add(new CustomMenuItem(candidates, false));
        candidates.setOnMouseClicked(event -> { if (event.getClickCount() == 2) accept(); });
        editor.textProperty().addListener((o,a,b) -> { menu.hide(); if (!applying) Platform.runLater(this::refresh); });
        editor.caretPositionProperty().addListener((o,a,b) -> { if (!applying && offer != null && b.intValue() != offer.end()) hide(); });
        editor.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.SPACE && event.isControlDown()) { refresh(); event.consume(); return; }
            handle(event);
        });
        menu.addEventFilter(KeyEvent.KEY_PRESSED, this::handle);
    }
    private void handle(KeyEvent event) {
        if (!menu.isShowing()) return;
        switch (event.getCode()) {
            case ESCAPE -> { hide(); event.consume(); }
            case TAB, ENTER -> { accept(); event.consume(); }
            case DOWN -> { candidates.getSelectionModel().select(Math.min(candidates.getItems().size() - 1, candidates.getSelectionModel().getSelectedIndex() + 1)); event.consume(); }
            case UP -> { candidates.getSelectionModel().select(Math.max(0, candidates.getSelectionModel().getSelectedIndex() - 1)); event.consume(); }
            default -> { }
        }
    }
    public void hide() { menu.hide(); offer = null; }
    private void refresh() {
        if (!editor.isFocused() || !editor.isEditable() || editor.getScene() == null) return;
        var found = completion.suggest(editor.getText(), editor.getCaretPosition()); if (found.isEmpty()) { hide(); return; }
        offer = found.get(); candidates.getItems().setAll(offer.candidates()); candidates.getSelectionModel().selectFirst();
        menu.show(editor, javafx.geometry.Side.BOTTOM, 5, -12);
    }
    private void accept() {
        var selected = candidates.getSelectionModel().getSelectedItem();
        if (offer == null || selected == null) return;
        if (!offer.body().equals(editor.getText()) || offer.end() != editor.getCaretPosition()) { hide(); return; }
        var accepted = offer;
        applying = true;
        try { editor.replaceText(accepted.start(), accepted.end(), selected.insertion()); editor.positionCaret(accepted.start() + selected.insertion().length()); }
        finally { applying = false; hide(); editor.requestFocus(); }
    }
}
