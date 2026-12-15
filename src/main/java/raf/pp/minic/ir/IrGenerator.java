package raf.pp.minic.ir;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import raf.pp.minic.MiniC;
import raf.pp.minic.analysis.NameResolver;
import raf.pp.minic.ir.Instr.BinOp;
import raf.pp.minic.ir.Instr.Callee;
import raf.pp.minic.ir.Instr.UnOp;
import raf.pp.minic.ir.Operand.Const;
import raf.pp.minic.ir.Operand.Var;
import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;

/**
 * Prevodi sintaksno stablo u troadresni međujezik.
 *
 * Oslanja se na semantičku analizu: svaka upotreba imena je već povezana sa
 * deklaracijom (NameResolver), pa se senčenje rešava ovde samo davanjem različitih
 * imena promenljivama (x, x.1, ...), a svaki poziv je povezan sa tačnom
 * preopterećenom funkcijom (TypeResolver).
 */
public final class IrGenerator {

    private final Map<Token, NameResolver.Variable> variables;
    private final Map<Ast.FunctionCall, Ast.FunctionDeclaration> calls;

    private IrGenerator(MiniC.Analysis analysis) {
        this.variables = analysis.variables();
        this.calls = analysis.types().calls();
    }

    public static IrProgram generate(Ast.Program program, MiniC.Analysis analysis) {
        IrGenerator generator = new IrGenerator(analysis);
        List<IrFunction> functions = new ArrayList<>();
        for (Ast.FunctionDeclaration declaration : program.functions()) {
            functions.add(generator.new FunctionBuilder().build(declaration));
        }
        return new IrProgram(functions);
    }

    private static Callee calleeOf(Ast.FunctionDeclaration f) {
        return new Callee(f.name().lexeme(),
                f.parameters().stream().map(p -> IrType.of(p.type().kind())).toList(),
                IrType.of(f.returnType().kind()));
    }

    /** Stanje prevođenja jedne funkcije. */
    private final class FunctionBuilder {
        private final List<Instr> code = new ArrayList<>();
        private final Map<NameResolver.Variable, Var> locals = new HashMap<>();
        private final Map<String, Integer> nameCounts = new HashMap<>();
        private int temps;
        private int labels;

        IrFunction build(Ast.FunctionDeclaration f) {
            List<Var> params = new ArrayList<>();
            for (Ast.Parameter p : f.parameters()) params.add(declare(p.name()));
            block(f.body());
            // Semantička analiza garantuje return na svim putanjama, ali labela na samom kraju
            // (npr. posle if/else u kome oba ogranka vraćaju) mora imati instrukciju iza sebe.
            if (!(code.getLast() instanceof Instr.Return)) {
                IrType returns = IrType.of(f.returnType().kind());
                code.add(new Instr.Return(new Const(returns, returns == IrType.BOOL ? (Object) false : (Object) 0)));
            }
            return new IrFunction(f.name().lexeme(), IrType.of(f.returnType().kind()), params, code);
        }

        // ---------------------------------------------------- pomoćne metode

        private Var declare(Token name) {
            NameResolver.Variable variable = variables.get(name);
            String base = name.lexeme();
            int count = nameCounts.merge(base, 1, Integer::sum);
            String unique = count == 1 ? base : base + "." + (count - 1);
            Var var = new Var(unique, IrType.of(variable.type()), false);
            locals.put(variable, var);
            return var;
        }

        private Var temp(IrType type) { return new Var("t" + temps++, type, true); }

        private String label() { return "L" + labels++; }

        private void emit(Instr instr) { code.add(instr); }

        // ------------------------------------------------------------ naredbe

        private void block(Ast.Block block) {
            for (Ast.Stmt stmt : block.statements()) statement(stmt);
        }

        private void statement(Ast.Stmt stmt) {
            switch (stmt) {
                case Ast.Block b -> block(b);
                case Ast.VarDeclaration d -> {
                    // inicijalizator se prevodi pre deklaracije: int x = x + 3; koristi spoljašnji x
                    Operand value = expression(d.initializer());
                    emit(new Instr.Copy(declare(d.name()), value));
                }
                case Ast.Assign a -> {
                    Operand value = expression(a.value());
                    emit(new Instr.Copy(locals.get(variables.get(a.name())), value));
                }
                case Ast.CallStatement c -> call(c.call(), false);
                case Ast.Print p -> emit(new Instr.Print(expression(p.value())));
                case Ast.Return r -> emit(new Instr.Return(expression(r.value())));
                case Ast.If i -> {
                    Operand condition = expression(i.condition());
                    String end = label();
                    if (i.elseBranch() == null) {
                        emit(new Instr.IfFalse(condition, end));
                        statement(i.thenBranch());
                    } else {
                        String otherwise = label();
                        emit(new Instr.IfFalse(condition, otherwise));
                        statement(i.thenBranch());
                        emit(new Instr.Jump(end));
                        emit(new Instr.Label(otherwise));
                        statement(i.elseBranch());
                    }
                    emit(new Instr.Label(end));
                }
                case Ast.While w -> {
                    String start = label();
                    String end = label();
                    emit(new Instr.Label(start));
                    Operand condition = expression(w.condition());
                    emit(new Instr.IfFalse(condition, end));
                    block(w.body());
                    emit(new Instr.Jump(start));
                    emit(new Instr.Label(end));
                }
            }
        }

        // -------------------------------------------------------------- izrazi

        private Operand expression(Ast.Expr expr) {
            return switch (expr) {
                case Ast.IntLiteral n -> new Const(IrType.INT, n.value());
                case Ast.BoolLiteral b -> new Const(IrType.BOOL, b.value());
                case Ast.StringLiteral s -> new Const(IrType.STRING, s.value());
                case Ast.VarReference v -> locals.get(variables.get(v.token()));
                case Ast.FunctionCall c -> call(c, true);
                case Ast.Unary u -> {
                    Operand operand = expression(u.right());
                    boolean negation = u.operator().kind() == Token.Kind.MINUS;
                    Var dest = temp(negation ? IrType.INT : IrType.BOOL);
                    emit(new Instr.Unary(dest, negation ? UnOp.NEG : UnOp.NOT, operand));
                    yield dest;
                }
                case Ast.Binary b -> {
                    Operand left = expression(b.left());
                    Operand right = expression(b.right());
                    BinOp op = binaryOp(b.operator());
                    Var dest = temp(op.isComparison() ? IrType.BOOL : IrType.INT);
                    emit(new Instr.Binary(dest, op, left, right));
                    yield dest;
                }
            };
        }

        private Operand call(Ast.FunctionCall call, boolean keepResult) {
            List<Operand> arguments = new ArrayList<>();
            for (Ast.Expr argument : call.arguments()) arguments.add(expression(argument));
            Callee callee = calleeOf(calls.get(call));
            Var dest = keepResult ? temp(callee.returns()) : null;
            emit(new Instr.Call(dest, callee, arguments));
            return dest;
        }

        private BinOp binaryOp(Token operator) {
            return switch (operator.kind()) {
                case PLUS -> BinOp.ADD;
                case MINUS -> BinOp.SUB;
                case STAR -> BinOp.MUL;
                case SLASH -> BinOp.DIV;
                case LESS -> BinOp.LT;
                case LESS_EQUAL -> BinOp.LE;
                case GREATER -> BinOp.GT;
                case GREATER_EQUAL -> BinOp.GE;
                case EQUAL_EQUAL -> BinOp.EQ;
                case BANG_EQUAL -> BinOp.NE;
                default -> throw new IllegalStateException("Neočekivan operator: " + operator.kind());
            };
        }
    }
}
