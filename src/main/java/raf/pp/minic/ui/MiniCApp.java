package raf.pp.minic.ui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.MiniC;
import raf.pp.minic.lexer.Lexer;
import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;

/**
 * Prozor za MiniC: levo editor sa bojenjem, desno tokeni / AST / semantika / gramatika, dole greške.
 * Analiza se pokreće sama pri svakoj izmeni teksta.
 */
public final class MiniCApp extends Application {

    private record Example(String label, String source) {
        @Override public String toString() { return label; }
    }

    private final CodeArea code = new CodeArea();
    private final TableView<Token> tokenTable = new TableView<>();
    private final TreeView<String> astTree = new TreeView<>();
    private final Label astPlaceholder = new Label();
    private final ListView<Diagnostic> errorList = new ListView<>();
    private final Label lexStatus = new Label();
    private final Label parseStatus = new Label();
    private final Label semanticStatus = new Label();
    private final TextArea semanticReport = new TextArea();
    private final Label summary = new Label();
    private Tab tokensTab;
    private Tab astTab;
    private Tab semanticTab;
    private Stage stage;

    @Override public void start(Stage stage) {
        this.stage = stage;

        code.getStyleClass().add("minic-editor");
        code.setParagraphGraphicFactory(LineNumberFactory.get(code));
        code.textProperty().addListener((observable, previous, text) -> analyze());

        // ---- gornja traka ----
        ComboBox<Example> examples = new ComboBox<>();
        examples.setPromptText("Izaberi primer...");
        examples.getItems().addAll(loadExamples());
        examples.setVisibleRowCount(16);
        examples.valueProperty().addListener((observable, previous, chosen) -> {
            if (chosen != null) code.replaceText(chosen.source());
        });
        Button open = new Button("Otvori...");
        open.setOnAction(event -> openFile());
        Button save = new Button("Sačuvaj...");
        save.setOnAction(event -> saveFile());
        HBox toolbar = new HBox(8, new Label("Primer:"), examples,
                new Separator(Orientation.VERTICAL), open, save);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        toolbar.setPadding(new Insets(8, 10, 8, 10));

        // ---- tabovi sa desne strane: tokeni, AST, semantika, gramatika ----
        setupTokenTable();
        tokensTab = new Tab("Tokeni", tokenTable);
        StackPane astPane = new StackPane(astTree, astPlaceholder);
        astTab = new Tab("AST", astPane);
        semanticReport.setEditable(false);
        semanticReport.getStyleClass().add("mono");
        semanticTab = new Tab("Semantika", semanticReport);
        TextArea grammar = new TextArea(loadText("/gramatika.txt"));
        grammar.setEditable(false);
        grammar.getStyleClass().add("mono");
        Tab grammarTab = new Tab("Gramatika", grammar);
        TabPane tabs = new TabPane(tokensTab, astTab, semanticTab, grammarTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        SplitPane middle = new SplitPane(new VirtualizedScrollPane<>(code), tabs);
        middle.setDividerPositions(0.52);

        // ---- lista grešaka ----
        errorList.setPlaceholder(new Label("Nema grešaka."));
        errorList.getSelectionModel().selectedItemProperty().addListener((observable, previous, error) -> {
            if (error == null) return;
            int[] range = errorRange(error, code.getText());
            if (range != null) {
                code.selectRange(range[0], range[1]);
                code.requestFollowCaret();
                code.requestFocus();
            }
        });
        Label errorsHeader = new Label("Greške (klik na grešku označava mesto u kodu)");
        errorsHeader.getStyleClass().add("section-title");
        VBox errorBox = new VBox(4, errorsHeader, errorList);
        errorBox.setPadding(new Insets(6, 8, 6, 8));
        VBox.setVgrow(errorList, Priority.ALWAYS);

        SplitPane vertical = new SplitPane(middle, errorBox);
        vertical.setOrientation(Orientation.VERTICAL);
        vertical.setDividerPositions(0.76);

        // ---- statusna traka ----
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox status = new HBox(20, lexStatus, parseStatus, semanticStatus, spacer, summary);
        status.setPadding(new Insets(6, 10, 6, 10));
        status.getStyleClass().add("status-bar");

        BorderPane root = new BorderPane(vertical);
        root.setTop(toolbar);
        root.setBottom(status);

        Scene scene = new Scene(root, 1280, 760);
        scene.getStylesheets().add(MiniCApp.class.getResource("/minic.css").toExternalForm());
        stage.setTitle("MiniC - leksička, sintaksna i semantička analiza");
        stage.setScene(scene);
        stage.show();

        if (examples.getItems().isEmpty()) analyze();
        else examples.setValue(examples.getItems().getFirst());
    }

    // ------------------------------------------------------------------ analiza

    private void analyze() {
        String text = code.getText();
        MiniC.Result result = MiniC.analyze(text);

        highlight(text, result);

        tokenTable.getItems().setAll(result.tokens());
        tokensTab.setText("Tokeni (" + (result.tokens().size() - 1) + ")");

        showAst(result);
        showSemantic(result);
        errorList.getItems().setAll(result.errors());

        setStatus(lexStatus, "Leksička analiza: ", result.lexicalOk() ? "uspešna" : "greška",
                result.lexicalOk() ? "ok" : "bad");
        if (result.syntaxSkipped()) {
            setStatus(parseStatus, "Sintaksna analiza: ", "preskočena", "skipped");
        } else {
            setStatus(parseStatus, "Sintaksna analiza: ", result.syntaxOk() ? "uspešna" : "greška",
                    result.syntaxOk() ? "ok" : "bad");
        }
        if (result.semanticSkipped()) {
            setStatus(semanticStatus, "Semantička analiza: ", "preskočena", "skipped");
        } else {
            setStatus(semanticStatus, "Semantička analiza: ", result.ok() ? "uspešna" : "greška",
                    result.ok() ? "ok" : "bad");
        }
        if (result.ok()) {
            summary.setText("Program je ispravan: " + (result.tokens().size() - 1) + " tokena, "
                    + result.program().functions().size() + " funkcija");
        } else {
            summary.setText("Pronađeno grešaka: " + result.errors().size());
        }
    }

    private void showAst(MiniC.Result result) {
        if (result.program() == null) {
            astTree.setRoot(null);
            astPlaceholder.setText(result.syntaxSkipped()
                    ? "Sintaksno stablo nije građeno jer lexer prijavljuje greške."
                    : "Sintaksno stablo nije izgrađeno zbog sintaksne greške.");
            astPlaceholder.setVisible(true);
            astTab.setText("AST");
        } else {
            astTree.setRoot(toItem(Ast.toTree(result.program())));
            astPlaceholder.setVisible(false);
            astTab.setText("AST (" + result.program().functions().size() + " funkcija)");
        }
    }

    /** Izveštaj semantičke analize. Ako je bilo greške, vidi se do mesta greške. */
    private void showSemantic(MiniC.Result result) {
        if (result.semanticSkipped()) {
            semanticReport.setText("Semantička analiza nije pokrenuta zbog leksičkih ili sintaksnih grešaka.");
            semanticTab.setText("Semantika");
        } else if (result.ok()) {
            semanticReport.setText(result.semanticReport());
            semanticTab.setText("Semantika");
        } else {
            semanticReport.setText(result.semanticReport() + "\n\n✗ " + result.errors().get(0));
            semanticTab.setText("Semantika (Greška)");
        }
    }

    private static TreeItem<String> toItem(Ast.Node node) {
        TreeItem<String> item = new TreeItem<>(node.label());
        item.setExpanded(true);
        for (Ast.Node child : node.children()) item.getChildren().add(toItem(child));
        return item;
    }

    private static void setStatus(Label label, String title, String value, String styleClass) {
        label.setText(title + value);
        label.getStyleClass().removeAll("ok", "bad", "skipped");
        label.getStyleClass().add(styleClass);
    }

    // ----------------------------------------------------------- bojenje koda

    private void highlight(String text, MiniC.Result result) {
        if (text.isEmpty()) return;
        code.setStyleClass(0, text.length(), "plain");
        for (Token token : result.tokens()) {
            String style = styleFor(token.kind());
            if (style != null) paint(token.offset(), token.offset() + token.lexeme().length(), style);
        }
        for (Lexer.Span comment : result.comments()) paint(comment.start(), comment.end(), "comment");
        for (Diagnostic error : result.errors()) {
            int[] range = errorRange(error, text);
            if (range != null) paint(range[0], range[1], "error");
        }
    }

    private void paint(int start, int end, String style) {
        int from = Math.max(0, start);
        int to = Math.min(code.getLength(), end);
        if (from < to) code.setStyleClass(from, to, style);
    }

    /** Raspon za crveno označavanje greške. Greška na kraju datoteke označava poslednji znak. */
    private static int[] errorRange(Diagnostic error, String text) {
        if (text.isEmpty()) return null;
        int start = error.offset();
        int end = start + error.length();
        if (error.length() == 0 || start >= text.length()) {
            int i = Math.min(start, text.length()) - 1;
            while (i > 0 && Character.isWhitespace(text.charAt(i))) i--;
            start = Math.max(i, 0);
            end = start + 1;
        }
        return new int[] {start, Math.min(end, text.length())};
    }

    private static String styleFor(Token.Kind kind) {
        return switch (kind) {
            case INT, BOOL, STRING -> "type";
            case IF, ELSE, WHILE, PRINT, RETURN -> "keyword";
            case TRUE, FALSE -> "boolean";
            case NUMBER -> "number";
            case STRING_LITERAL -> "string";
            case LPAREN, RPAREN, LBRACE, RBRACE -> "bracket";
            case COMMA, SEMICOLON -> "punctuation";
            case ASSIGN, EQUAL_EQUAL, BANG, BANG_EQUAL, LESS, LESS_EQUAL, GREATER, GREATER_EQUAL,
                 PLUS, MINUS, STAR, SLASH -> "operator";
            case IDENT, EOF -> null;
        };
    }

    // ------------------------------------------------------------ tabela tokena

    private void setupTokenTable() {
        tokenTable.getColumns().add(column("TYPE", token -> token.kind().name(), 130));
        tokenTable.getColumns().add(column("LEXEME", MiniC::lexemeText, 150));
        tokenTable.getColumns().add(column("LITERAL", MiniC::literalText, 90));
        tokenTable.getColumns().add(column("LINE:COLUMNS", MiniC::positionText, 110));
        tokenTable.setPlaceholder(new Label("Nema tokena."));
        tokenTable.getSelectionModel().selectedItemProperty().addListener((observable, previous, token) -> {
            if (token == null || token.kind() == Token.Kind.EOF) return;
            code.selectRange(token.offset(), token.offset() + token.lexeme().length());
        });
    }

    private static TableColumn<Token, String> column(String title, Function<Token, String> value, double width) {
        TableColumn<Token, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        return column;
    }

    // -------------------------------------------------------- fajlovi i resursi

    private void openFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Otvori MiniC program");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("MiniC (*.mc)", "*.mc"),
                new FileChooser.ExtensionFilter("Svi fajlovi", "*.*"));
        File file = chooser.showOpenDialog(stage);
        if (file == null) return;
        try {
            code.replaceText(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            stage.setTitle("MiniC - " + file.getName());
        } catch (IOException ex) {
            new Alert(Alert.AlertType.ERROR, "Ne mogu da otvorim fajl: " + ex.getMessage()).showAndWait();
        }
    }

    private void saveFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sačuvaj MiniC program");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("MiniC (*.mc)", "*.mc"));
        chooser.setInitialFileName("program.mc");
        File file = chooser.showSaveDialog(stage);
        if (file == null) return;
        try {
            Files.writeString(file.toPath(), code.getText(), StandardCharsets.UTF_8);
            stage.setTitle("MiniC - " + file.getName());
        } catch (IOException ex) {
            new Alert(Alert.AlertType.ERROR, "Ne mogu da sačuvam fajl: " + ex.getMessage()).showAndWait();
        }
    }

    private static List<Example> loadExamples() {
        List<Example> examples = new ArrayList<>();
        for (String line : loadText("/examples/index.txt").split("\\R")) {
            if (line.isBlank()) continue;
            String[] parts = line.split("\\|", 2);
            examples.add(new Example(parts[1], loadText("/examples/" + parts[0])));
        }
        return examples;
    }

    private static String loadText(String resource) {
        try (InputStream in = MiniCApp.class.getResourceAsStream(resource)) {
            if (in == null) return "";
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "";
        }
    }
}
