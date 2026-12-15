package raf.pp.minic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.analysis.FunctionResolver;
import raf.pp.minic.analysis.NameResolver;
import raf.pp.minic.analysis.SemanticException;
import raf.pp.minic.analysis.TypeResolver;
import raf.pp.minic.lexer.Lexer;
import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;
import raf.pp.minic.parser.ParseException;
import raf.pp.minic.parser.Parser;


public final class MiniC {
    private MiniC() {}

    public record Analysis(Map<Token, NameResolver.Variable> variables,
                           Map<String, Ast.FunctionDeclaration> functions,
                           TypeResolver.Result types) {
        public Analysis {
            variables = Map.copyOf(variables);
            functions = Map.copyOf(functions);
        }
    }

    public record Result(List<Token> tokens, List<Lexer.Span> comments,
                         List<Diagnostic> errors, Ast.Program program,
                         Analysis analysis, String semanticReport) {
        public boolean ok() { return errors.isEmpty(); }
        public boolean lexicalOk() { return noErrors(Phase.LEXICAL); }
        public boolean syntaxOk() { return lexicalOk() && noErrors(Phase.SYNTAX); }
        public boolean syntaxSkipped() { return !lexicalOk(); }
        public boolean semanticSkipped() { return !syntaxOk(); }

        private boolean noErrors(Phase phase) {
            return errors.stream().noneMatch(e -> e.phase() == phase);
        }
    }

    public static Result analyze(String source) {
        Lexer.Result lexed = Lexer.tokenize(source);
        if (!lexed.errors().isEmpty()) {
            return new Result(lexed.tokens(), lexed.comments(), lexed.errors(), null, null, "");
        }
        Ast.Program program;
        try {
            program = new Parser(lexed.tokens()).parse();
        } catch (ParseException ex) {
            return new Result(lexed.tokens(), lexed.comments(), List.of(ex.diagnostic()), null, null, "");
        }
        StringBuilder report = new StringBuilder();
        try {
            Analysis analysis = analyzeSemantic(program, line -> report.append(line).append('\n'));
            return new Result(lexed.tokens(), lexed.comments(), List.of(), program, analysis,
                    report.toString().stripTrailing());
        } catch (SemanticException ex) {
            return new Result(lexed.tokens(), lexed.comments(), List.of(ex.diagnostic()), program, null,
                    report.toString().stripTrailing());
        }
    }


    private static Analysis analyzeSemantic(Ast.Program program, Consumer<String> report) {
        report.accept("1. IMENA I OPSEZI");
        var variables = new NameResolver(report).analyze(program);
        report.accept("Sva imena su razrešena.");

        report.accept("");
        report.accept("2. POTPISI FUNKCIJA");
        var functions = new FunctionResolver(report).analyze(program);
        report.accept("Potpisi funkcija i main su provereni.");

        report.accept("");
        report.accept("3. TIPOVI I RETURN");
        var types = new TypeResolver(report).analyze(program, variables, functions);
        report.accept("Tipovi i povratne putanje su provereni.");
        return new Analysis(variables, functions, types);
    }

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
