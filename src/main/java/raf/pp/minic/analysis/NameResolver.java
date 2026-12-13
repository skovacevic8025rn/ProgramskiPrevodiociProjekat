package raf.pp.minic.analysis;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;

/**
 * Prvi prolaz semantičke analize: imena i opsezi.
 * Svaku upotrebu promenljive vezuje za njenu deklaraciju u najbližem vidljivom opsegu.
 */
public final class NameResolver {
    public record Variable(Token name, Token.Kind type) {}

    private final Deque<Map<String, Variable>> scopes = new ArrayDeque<>();
    private final Map<Token, Variable> variables = new HashMap<>();
    private final Consumer<String> report;
    private int depth;

    public NameResolver(Consumer<String> report) { this.report = report; }

    public Map<Token, Variable> analyze(Ast.Program program) {
        scopes.clear();
        variables.clear();
        depth = 0;
        for (Ast.FunctionDeclaration function : program.functions()) {
            // Parametri i telo funkcije dele isti opseg.
            enterScope("funkcija " + function.name().lexeme());
            try {
                for (Ast.Parameter parameter : function.parameters()) {
                    Token name = parameter.name();
                    Variable variable = new Variable(name, parameter.type().kind());
                    Variable previous = scopes.peek().putIfAbsent(name.lexeme(), variable);
                    if (previous != null) {
                        throw error(name, "parametar je već deklarisan (prvi put "
                                + position(previous.name()) + ")");
                    }
                    variables.put(name, variable);
                    line("parametar " + name.lexeme() + ": " + parameter.type().lexeme()
                            + " @" + position(name));
                }
                for (Ast.Stmt stmt : function.body().statements()) {
                    analyzeStatement(stmt);
                }
            } finally {
                exitScope();
            }
        }
        return Map.copyOf(variables);
    }

    private void analyzeBlock(Ast.Block block, String label) {
        enterScope(label);
        try {
            for (Ast.Stmt stmt : block.statements()) {
                analyzeStatement(stmt);
            }
        } finally {
            exitScope();
        }
    }

    private void analyzeStatement(Ast.Stmt stmt) {
        switch (stmt) {
            case Ast.Block nested -> analyzeBlock(nested, "blok");
            case Ast.VarDeclaration declaration -> {
                Token name = declaration.name();
                Variable previous = scopes.peek().get(name.lexeme());
                if (previous != null) {
                    throw error(name, "ime je već deklarisano u ovom bloku (prvi put "
                            + position(previous.name()) + ")");
                }
                // Novo ime postaje vidljivo tek posle inicijalizatora.
                analyzeExpression(declaration.initializer());
                Variable variable = new Variable(name, declaration.type().kind());
                scopes.peek().put(name.lexeme(), variable);
                variables.put(name, variable);
                line("deklaracija " + name.lexeme() + ": " + declaration.type().lexeme()
                        + " @" + position(name));
            }
            case Ast.Assign assignment -> {
                requireDeclared(assignment.name());
                analyzeExpression(assignment.value());
            }
            case Ast.CallStatement call -> analyzeExpression(call.call());
            case Ast.Print print -> analyzeExpression(print.value());
            case Ast.Return returned -> analyzeExpression(returned.value());
            case Ast.If branch -> {
                analyzeExpression(branch.condition());
                analyzeBranch(branch.thenBranch(), "if grana");
                if (branch.elseBranch() != null) analyzeBranch(branch.elseBranch(), "else grana");
            }
            case Ast.While loop -> {
                analyzeExpression(loop.condition());
                analyzeBlock(loop.body(), "while blok");
            }
        }
    }

    /** Deklaracija bez zagrada u if grani važi samo u toj grani. */
    private void analyzeBranch(Ast.Stmt statement, String label) {
        if (statement instanceof Ast.Block block) {
            analyzeBlock(block, label);
            return;
        }
        enterScope(label);
        try {
            analyzeStatement(statement);
        } finally {
            exitScope();
        }
    }

    private void analyzeExpression(Ast.Expr expression) {
        switch (expression) {
            case Ast.IntLiteral ignored -> { }
            case Ast.BoolLiteral ignored -> { }
            case Ast.StringLiteral ignored -> { }
            case Ast.VarReference reference -> requireDeclared(reference.token());
            case Ast.FunctionCall call -> {
                for (Ast.Expr argument : call.arguments()) analyzeExpression(argument);
            }
            case Ast.Unary unary -> analyzeExpression(unary.right());
            case Ast.Binary binary -> {
                analyzeExpression(binary.left());
                analyzeExpression(binary.right());
            }
        }
    }

    private void requireDeclared(Token name) {
        for (Map<String, Variable> scope : scopes) {
            Variable variable = scope.get(name.lexeme());
            if (variable != null) {
                variables.put(name, variable);
                line("upotreba " + name.lexeme() + " @" + position(name)
                        + " → deklaracija @" + position(variable.name()));
                return;
            }
        }
        throw error(name, "ime nije deklarisano u vidljivom opsegu");
    }

    private void enterScope(String label) {
        report.accept("  ".repeat(depth) + "▸ " + label);
        scopes.push(new HashMap<>());
        depth++;
    }

    private void exitScope() {
        scopes.pop();
        depth--;
    }

    private void line(String text) { report.accept("  ".repeat(depth) + text); }
    private String position(Token token) { return token.line() + ":" + token.column(); }

    private SemanticException error(Token token, String message) {
        return SemanticException.at(token, message);
    }
}
