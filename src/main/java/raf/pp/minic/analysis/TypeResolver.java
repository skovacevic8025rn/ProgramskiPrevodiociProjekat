package raf.pp.minic.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;

import static raf.pp.minic.lexer.Token.Kind.*;

/**
 * Treći prolaz semantičke analize: tipovi izraza, izbor preopterećene funkcije
 * i provera da sve putanje kroz funkciju vraćaju vrednost.
 */
public final class TypeResolver {
    public record Result(Map<Ast.Expr, Token.Kind> expressionTypes,
                         Map<Ast.FunctionCall, Ast.FunctionDeclaration> calls) {
        public Result {
            expressionTypes = Collections.unmodifiableMap(new IdentityHashMap<>(expressionTypes));
            calls = Collections.unmodifiableMap(new IdentityHashMap<>(calls));
        }
    }

    // Veze tokena sa promenljivama koje je odredio NameResolver.
    private Map<Token, NameResolver.Variable> variables;

    // Tabela potpisa koju je napravio FunctionResolver.
    private Map<String, Ast.FunctionDeclaration> functions;

    // Izračunati tip svakog izraza. IdentityHashMap jer su dva ista literala jednaka record-a.
    private final Map<Ast.Expr, Token.Kind> expressionTypes = new IdentityHashMap<>();

    // Izabrana deklaracija funkcije za svaki poziv.
    private final Map<Ast.FunctionCall, Ast.FunctionDeclaration> calls = new IdentityHashMap<>();

    // Očekivani povratni tip trenutno analizirane funkcije.
    private Token.Kind returnType;

    private final Consumer<String> report;

    public TypeResolver(Consumer<String> report) { this.report = report; }

    public Result analyze(Ast.Program program,
            Map<Token, NameResolver.Variable> variables,
            Map<String, Ast.FunctionDeclaration> functions) {
        this.variables = variables;
        this.functions = functions;
        expressionTypes.clear();
        calls.clear();
        for (Ast.FunctionDeclaration function : program.functions()) {
            returnType = function.returnType().kind();
            report.accept("  " + FunctionResolver.signature(function) + " → "
                    + typeName(returnType));
            analyzeBlock(function.body());
            boolean returns = guaranteesReturn(function.body());
            report.accept("    sve putanje vraćaju vrednost: " + (returns ? "da" : "ne"));
            if (!returns) {
                throw error(function.name(), "ne vraćaju sve putanje vrednost");
            }
        }
        return new Result(expressionTypes, calls);
    }

    private void analyzeBlock(Ast.Block block) {
        for (Ast.Stmt stmt : block.statements()) analyzeStatement(stmt);
    }

    private void analyzeStatement(Ast.Stmt stmt) {
        switch (stmt) {
            case Ast.Block block -> analyzeBlock(block);
            case Ast.VarDeclaration declaration -> {
                Token.Kind initializer = analyzeExpression(declaration.initializer());
                requireType(initializer, declaration.type().kind(), declaration.name(), "inicijalizator");
                report.accept("    " + declaration.name().lexeme() + ": "
                        + typeName(declaration.type().kind()) + " ← inicijalizator: "
                        + typeName(initializer));
            }
            case Ast.Assign assignment -> {
                Token.Kind value = analyzeExpression(assignment.value());
                Token.Kind expected = variableType(assignment.name());
                requireType(value, expected, assignment.name(), "dodela");
                report.accept("    " + assignment.name().lexeme() + ": " + typeName(expected)
                        + " ← izraz: " + typeName(value));
            }
            case Ast.CallStatement call -> analyzeExpression(call.call());
            case Ast.Print print -> report.accept("    print: "
                    + typeName(analyzeExpression(print.value())));
            case Ast.Return returned -> {
                Token.Kind value = analyzeExpression(returned.value());
                requireType(value, returnType, returned.keyword(), "povratna vrednost");
                report.accept("    return: " + typeName(value) + " → " + typeName(returnType));
            }
            case Ast.If branch -> {
                requireType(analyzeExpression(branch.condition()), BOOL, branch.keyword(), "if uslov");
                report.accept("    if uslov: bool");
                analyzeStatement(branch.thenBranch());
                if (branch.elseBranch() != null) analyzeStatement(branch.elseBranch());
            }
            case Ast.While loop -> {
                requireType(analyzeExpression(loop.condition()), BOOL, loop.keyword(), "while uslov");
                report.accept("    while uslov: bool");
                analyzeBlock(loop.body());
            }
        }
    }

    private Token.Kind analyzeExpression(Ast.Expr expression) {
        Token.Kind type = switch (expression) {
            case Ast.IntLiteral ignored -> INT;
            case Ast.BoolLiteral ignored -> BOOL;
            case Ast.StringLiteral ignored -> STRING;
            case Ast.VarReference reference -> variableType(reference.token());
            case Ast.FunctionCall call -> analyzeCall(call);
            case Ast.Unary unary -> {
                Token.Kind expected = unary.operator().kind() == MINUS ? INT : BOOL;
                requireType(analyzeExpression(unary.right()), expected,
                        unary.operator(), "unarni operator");
                report.accept("    " + unary.operator().lexeme() + " " + typeName(expected)
                        + " → " + typeName(expected));
                yield expected;
            }
            case Ast.Binary binary -> analyzeBinary(binary);
        };
        expressionTypes.put(expression, type);
        return type;
    }

    private Token.Kind analyzeCall(Ast.FunctionCall call) {
        var argumentTypes = new ArrayList<Token.Kind>();
        for (Ast.Expr argument : call.arguments()) argumentTypes.add(analyzeExpression(argument));
        var signature = FunctionResolver.signature(call.name().lexeme(), argumentTypes);
        Ast.FunctionDeclaration target = functions.get(signature);
        if (target == null) throw error(call.name(), "ne postoji potpis " + signature);
        calls.put(call, target);
        report.accept("    poziv " + signature + " → " + typeName(target.returnType().kind())
                + " @" + call.name().line() + ":" + call.name().column());
        return target.returnType().kind();
    }

    private Token.Kind analyzeBinary(Ast.Binary binary) {
        Token.Kind left = analyzeExpression(binary.left());
        Token.Kind right = analyzeExpression(binary.right());
        Token operator = binary.operator();
        Token.Kind result = switch (operator.kind()) {
            case PLUS, MINUS, STAR, SLASH -> {
                requireType(left, INT, operator, "levi operand");
                requireType(right, INT, operator, "desni operand");
                yield INT;
            }
            case LESS, LESS_EQUAL, GREATER, GREATER_EQUAL -> {
                requireType(left, INT, operator, "levi operand");
                requireType(right, INT, operator, "desni operand");
                yield BOOL;
            }
            case EQUAL_EQUAL, BANG_EQUAL -> {
                if (left == STRING || right == STRING) {
                    throw error(operator, "poređenje stringova nije podržano");
                }
                requireType(right, left, operator, "operandi poređenja jednakosti");
                yield BOOL;
            }
            default -> throw new IllegalStateException("Neočekivan binarni operator: " + operator.kind());
        };
        report.accept("    " + typeName(left) + " " + operator.lexeme() + " "
                + typeName(right) + " → " + typeName(result));
        return result;
    }

    private Token.Kind variableType(Token name) {
        return variables.get(name).type();
    }

    /** Petlja sama ne garantuje povratak: može da se ne izvrši nijednom. */
    private boolean guaranteesReturn(Ast.Stmt stmt) {
        if (stmt instanceof Ast.Return) return true;
        if (stmt instanceof Ast.Block block) {
            for (Ast.Stmt statement : block.statements()) {
                if (guaranteesReturn(statement)) return true;
            }
            return false;
        }
        if (stmt instanceof Ast.If branch) {
            return branch.elseBranch() != null
                    && guaranteesReturn(branch.thenBranch())
                    && guaranteesReturn(branch.elseBranch());
        }
        return false;
    }

    private void requireType(Token.Kind actual, Token.Kind expected, Token at, String context) {
        if (actual != expected) {
            throw error(at, context + ": očekuje se " + typeName(expected)
                    + ", dobijen " + typeName(actual));
        }
    }

    private String typeName(Token.Kind type) {
        return switch (type) {
            case INT -> "int";
            case BOOL -> "bool";
            case STRING -> "string";
            default -> throw new IllegalStateException("Neočekivan tip: " + type);
        };
    }

    private SemanticException error(Token token, String message) {
        return SemanticException.at(token, message);
    }
}
