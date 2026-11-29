package raf.pp.minic;

import java.util.ArrayList;
import java.util.List;

import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.lexer.Lexer;
import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;
import raf.pp.minic.parser.ParseException;
import raf.pp.minic.parser.Parser;

/** Ceo prednji deo prevodioca: leksička analiza pa sintaksna analiza. */
public final class MiniC {
    private MiniC() {}

    /**
     * Rezultat analize. program je null ako je bilo grešaka.
     * Ako lexer prijavi grešku, parser se ne pokreće (sintaksna analiza je preskočena).
     */
    public record Result(List<Token> tokens, List<Lexer.Span> comments,
                         List<Diagnostic> errors, Ast.Program program) {
        public boolean ok() { return errors.isEmpty(); }
        public boolean lexicalOk() { return errors.stream().noneMatch(e -> e.phase() == Phase.LEXICAL); }
        public boolean syntaxSkipped() { return !lexicalOk(); }
    }

    public static Result analyze(String source) {
        Lexer.Result lexed = Lexer.tokenize(source);
        if (!lexed.errors().isEmpty()) {
            return new Result(lexed.tokens(), lexed.comments(), lexed.errors(), null);
        }
        try {
            Ast.Program program = new Parser(lexed.tokens()).parse();
            return new Result(lexed.tokens(), lexed.comments(), List.of(), program);
        } catch (ParseException ex) {
            return new Result(lexed.tokens(), lexed.comments(), List.of(ex.diagnostic()), null);
        }
    }

    /** Tekstualna tabela tokena (isti stupci kao u prozoru), za ispis iz konzole. */
    public static String tokenTable(List<Token> tokens) {
        List<String> lines = new ArrayList<>();
        lines.add(String.format("%-15s %-14s %-10s %s", "TYPE", "LEXEME", "LITERAL", "LINE:COLUMNS"));
        for (Token t : tokens) {
            lines.add(String.format("%-15s %-14s %-10s %s", t.kind(), lexemeText(t),
                    literalText(t), positionText(t)));
        }
        return String.join("\n", lines);
    }

    public static String lexemeText(Token t) { return t.kind() == Token.Kind.EOF ? "" : t.lexeme(); }

    public static String literalText(Token t) { return t.literal() == null ? "N/A" : String.valueOf(t.literal()); }

    public static String positionText(Token t) { return t.line() + ":" + t.column() + "-" + t.endColumn(); }
}
