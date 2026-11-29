package raf.pp.minic.parser;

import java.util.ArrayList;
import java.util.List;

import raf.pp.minic.lexer.Token;

/**
 * AST čvorovi (isti oblik kao na vežbama, da kasnije faze mogu da se nadovežu).
 * Pored čvorova ovde je i pretvaranje stabla u opšte stablo za prikaz (toTree / format).
 */
public final class Ast {
    private Ast() {}

    public record Program(List<FunctionDeclaration> functions) {
        public Program { functions = List.copyOf(functions); }
    }
    public record FunctionDeclaration(Token returnType, Token name,
                                      List<Parameter> parameters, Block body) {
        public FunctionDeclaration { parameters = List.copyOf(parameters); }
    }
    public record Parameter(Token type, Token name) {}

    public sealed interface Stmt permits Block, VarDeclaration, Assign, CallStatement,
            Print, Return, If, While {}
    public record Block(List<Stmt> statements) implements Stmt {
        public Block { statements = List.copyOf(statements); }
    }
    public record VarDeclaration(Token type, Token name, Expr initializer) implements Stmt {}
    public record Assign(Token name, Expr value) implements Stmt {}
    public record CallStatement(FunctionCall call) implements Stmt {}
    public record Print(Expr value) implements Stmt {}
    public record Return(Token keyword, Expr value) implements Stmt {}
    public record If(Token keyword, Expr condition, Stmt thenBranch, Stmt elseBranch) implements Stmt {}
    public record While(Token keyword, Expr condition, Block body) implements Stmt {}

    public sealed interface Expr permits IntLiteral, BoolLiteral, StringLiteral, VarReference,
            FunctionCall, Unary, Binary {}
    public record IntLiteral(int value) implements Expr {}
    public record BoolLiteral(boolean value) implements Expr {}
    public record StringLiteral(String value) implements Expr {}
    public record VarReference(Token token) implements Expr {}
    public record FunctionCall(Token name, List<Expr> arguments) implements Expr {
        public FunctionCall { arguments = List.copyOf(arguments); }
    }
    public record Unary(Token operator, Expr right) implements Expr {}
    public record Binary(Expr left, Token operator, Expr right) implements Expr {}

    // ---------------------------------------------------------------- prikaz

    /** Opšti čvor stabla za prikaz: tekst i deca. Koristi ga i TreeView i tekstualni ispis. */
    public record Node(String label, List<Node> children) {
        public Node(String label, Node... children) { this(label, List.of(children)); }
        public Node { children = List.copyOf(children); }
    }

    /** Tekstualni ispis stabla, uvlačenje od po dva razmaka. */
    public static String format(Program program) {
        StringBuilder out = new StringBuilder();
        write(toTree(program), 0, out);
        return out.toString();
    }

    private static void write(Node node, int depth, StringBuilder out) {
        out.append("  ".repeat(depth)).append(node.label()).append('\n');
        for (Node child : node.children()) write(child, depth + 1, out);
    }

    public static Node toTree(Program program) {
        List<Node> functions = new ArrayList<>();
        for (FunctionDeclaration function : program.functions()) functions.add(function(function));
        return new Node("Program", functions);
    }

    private static Node function(FunctionDeclaration f) {
        StringBuilder header = new StringBuilder("Function ")
                .append(f.returnType().lexeme()).append(' ')
                .append(f.name().lexeme()).append('(');
        for (int i = 0; i < f.parameters().size(); i++) {
            if (i > 0) header.append(", ");
            Parameter p = f.parameters().get(i);
            header.append(p.type().lexeme()).append(' ').append(p.name().lexeme());
        }
        return new Node(header.append(')').toString(), block(f.body()));
    }

    private static Node block(Block block) {
        List<Node> children = new ArrayList<>();
        for (Stmt stmt : block.statements()) children.add(stmt(stmt));
        return new Node("Block", children);
    }

    private static Node stmt(Stmt stmt) {
        return switch (stmt) {
            case Block block -> block(block);
            case VarDeclaration d -> new Node("VarDeclaration " + d.type().lexeme() + " " + d.name().lexeme(),
                    expr(d.initializer()));
            case Assign a -> new Node("Assign " + a.name().lexeme(), expr(a.value()));
            case CallStatement c -> new Node("CallStatement", expr(c.call()));
            case Print p -> new Node("Print", expr(p.value()));
            case Return r -> new Node("Return", expr(r.value()));
            case If i -> {
                List<Node> children = new ArrayList<>();
                children.add(expr(i.condition()));
                children.add(new Node("Then", stmt(i.thenBranch())));
                if (i.elseBranch() != null) children.add(new Node("Else", stmt(i.elseBranch())));
                yield new Node("If", children);
            }
            case While w -> new Node("While", expr(w.condition()), block(w.body()));
        };
    }

    private static Node expr(Expr expr) {
        return switch (expr) {
            case IntLiteral n -> new Node("IntLiteral " + n.value());
            case BoolLiteral b -> new Node("BoolLiteral " + b.value());
            case StringLiteral s -> new Node("StringLiteral \"" + s.value() + "\"");
            case VarReference v -> new Node("VarReference " + v.token().lexeme());
            case FunctionCall c -> {
                List<Node> arguments = new ArrayList<>();
                for (Expr argument : c.arguments()) arguments.add(expr(argument));
                yield new Node("FunctionCall " + c.name().lexeme(), arguments);
            }
            case Unary u -> new Node("Unary " + u.operator().lexeme(), expr(u.right()));
            case Binary b -> new Node("Binary " + b.operator().lexeme(), expr(b.left()), expr(b.right()));
        };
    }
}
