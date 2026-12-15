package raf.pp.minic.codegen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import raf.pp.minic.ir.Instr;
import raf.pp.minic.ir.Instr.BinOp;
import raf.pp.minic.ir.IrFunction;
import raf.pp.minic.ir.IrProgram;
import raf.pp.minic.ir.IrType;
import raf.pp.minic.ir.Operand;
import raf.pp.minic.ir.Operand.Const;
import raf.pp.minic.ir.Operand.Var;

/**
 * Prevodi IR u Jasmin asemblerski kod za JVM.
 *
 * - svaka MiniC funkcija postaje public static metoda klase MiniCProgram (preopterećenje
 *   funkcija radi samo od sebe jer se JVM metode razlikuju po deskriptoru),
 * - int i bool su JVM int (bool je 0/1, u deskriptoru Z), string je referenca,
 * - svakoj IR promenljivoj se dodeljuje jedan lokalni slot,
 * - veličina steka se računa praćenjem dubine steka dok se instrukcije emituju.
 */
public final class JasminGenerator {

    public static final String CLASS_NAME = "MiniCProgram";

    private JasminGenerator() {}

    public static String generate(IrProgram program) {
        StringBuilder out = new StringBuilder();
        out.append(".class public ").append(CLASS_NAME).append('\n');
        out.append(".super java/lang/Object\n\n");
        out.append("""
                .method public <init>()V
                    .limit stack 1
                    .limit locals 1
                    aload_0
                    invokespecial java/lang/Object/<init>()V
                    return
                .end method

                ; ulazna tacka za JVM: poziva MiniC main, a njegova povratna vrednost je izlazni kod procesa
                .method public static main([Ljava/lang/String;)V
                    .limit stack 1
                    .limit locals 1
                    invokestatic MiniCProgram/main()I
                    invokestatic java/lang/System/exit(I)V
                    return
                .end method
                """);
        for (IrFunction function : program.functions()) {
            out.append('\n').append(new MethodEmitter(function).emit());
        }
        return out.toString();
    }

    /** Deskriptor metode, npr. (IZ)I. */
    static String descriptor(IrFunction f) {
        return f.params().stream().map(p -> p.type().descriptor()).collect(Collectors.joining("", "(", ")"))
                + f.returns().descriptor();
    }

    private static String descriptor(Instr.Callee callee) {
        return callee.params().stream().map(IrType::descriptor).collect(Collectors.joining("", "(", ")"))
                + callee.returns().descriptor();
    }

    private static final class MethodEmitter {
        private final IrFunction function;
        private final Map<String, Integer> slots = new LinkedHashMap<>();
        private final List<String> lines = new ArrayList<>();
        private int depth;
        private int maxDepth;
        private int condLabels;

        MethodEmitter(IrFunction function) {
            this.function = function;
        }

        String emit() {
            List<Instr> body = function.body();
            for (Var param : function.params()) slot(param);
            for (int i = 0; i < body.size(); i++) {
                if (isFusedComparison(body, i)) {
                    useOperand(((Instr.Binary) body.get(i)).left());
                    useOperand(((Instr.Binary) body.get(i)).right());
                    i++; // IfFalse koristi samo privremenu promenljivu koja se ne materijalizuje
                } else {
                    collectSlots(body.get(i));
                }
            }

            for (int i = 0; i < body.size(); i++) {
                Instr instr = body.get(i);
                if (!(instr instanceof Instr.Label)) lines.add("    ; " + instr);
                // optimizacija: poređenje čiji se rezultat odmah koristi u skoku postaje jedan uslovni skok
                if (isFusedComparison(body, i)) {
                    Instr.Binary b = (Instr.Binary) instr;
                    Instr.IfFalse jump = (Instr.IfFalse) body.get(i + 1);
                    load(b.left());
                    load(b.right());
                    op(negatedBranch(b.op()) + " " + jump.target(), -2);
                    i++;
                    continue;
                }
                instruction(instr);
            }

            StringBuilder out = new StringBuilder();
            out.append(".method public static ").append(function.name()).append(descriptor(function)).append('\n');
            out.append("    .limit stack ").append(Math.max(maxDepth, 1)).append('\n');
            out.append("    .limit locals ").append(Math.max(slots.size(), 1)).append('\n');
            slots.forEach((name, slot) -> out.append("    ; ").append(name).append(" -> lokalna ").append(slot).append('\n'));
            for (String line : lines) out.append(line).append('\n');
            out.append(".end method\n");
            return out.toString();
        }

        /**
         * Poređenje u privremenu promenljivu iza koga odmah sledi if_false nad njom.
         * Privremene promenljive se koriste tačno jednom, pa se rezultat ne mora čuvati.
         */
        private static boolean isFusedComparison(List<Instr> body, int i) {
            return body.get(i) instanceof Instr.Binary b && b.op().isComparison() && b.dest().temp()
                    && i + 1 < body.size() && body.get(i + 1) instanceof Instr.IfFalse jump
                    && jump.cond().equals(b.dest());
        }

        // ------------------------------------------------------------ slotovi

        private void slot(Var var) { slots.putIfAbsent(var.name(), slots.size()); }

        private void collectSlots(Instr instr) {
            switch (instr) {
                case Instr.Copy c -> { slot(c.dest()); useOperand(c.src()); }
                case Instr.Binary b -> { slot(b.dest()); useOperand(b.left()); useOperand(b.right()); }
                case Instr.Unary u -> { slot(u.dest()); useOperand(u.src()); }
                case Instr.IfFalse f -> useOperand(f.cond());
                case Instr.Call c -> {
                    if (c.dest() != null) slot(c.dest());
                    c.args().forEach(this::useOperand);
                }
                case Instr.Print p -> useOperand(p.value());
                case Instr.Return r -> useOperand(r.value());
                case Instr.Label ignored -> { }
                case Instr.Jump ignored -> { }
            }
        }

        private void useOperand(Operand operand) {
            if (operand instanceof Var var) slot(var);
        }

        // -------------------------------------------------------- emitovanje

        /** Emituje jednu JVM instrukciju i prati dubinu steka. */
        private void op(String text, int delta) {
            lines.add("    " + text);
            depth += delta;
            maxDepth = Math.max(maxDepth, depth);
        }

        private void load(Operand operand) {
            switch (operand) {
                case Var var -> op((var.type().isReference() ? "aload " : "iload ") + slots.get(var.name()), 1);
                case Const c -> constant(c);
            }
        }

        private void store(Var var) {
            op((var.type().isReference() ? "astore " : "istore ") + slots.get(var.name()), -1);
        }

        private void constant(Const c) {
            switch (c.type()) {
                case BOOL -> op((Boolean) c.value() ? "iconst_1" : "iconst_0", 1);
                case STRING -> op("ldc \"" + escape((String) c.value()) + "\"", 1);
                case INT -> {
                    int v = (Integer) c.value();
                    if (v == -1) op("iconst_m1", 1);
                    else if (v >= 0 && v <= 5) op("iconst_" + v, 1);
                    else if (v >= -128 && v <= 127) op("bipush " + v, 1);
                    else if (v >= -32768 && v <= 32767) op("sipush " + v, 1);
                    else op("ldc " + v, 1);
                }
            }
        }

        /** Jasmin string literal: ne-ASCII znaci idu kao \\uXXXX. */
        private static String escape(String text) {
            StringBuilder out = new StringBuilder();
            for (char ch : text.toCharArray()) {
                if (ch >= 32 && ch < 127 && ch != '"' && ch != '\\') out.append(ch);
                else out.append(String.format("\\u%04x", (int) ch));
            }
            return out.toString();
        }

        private void instruction(Instr instr) {
            switch (instr) {
                case Instr.Copy c -> { load(c.src()); store(c.dest()); }
                case Instr.Binary b -> binary(b);
                case Instr.Unary u -> {
                    load(u.src());
                    if (u.op() == Instr.UnOp.NEG) {
                        op("ineg", 0);
                    } else {
                        op("iconst_1", 1);
                        op("ixor", -1);
                    }
                    store(u.dest());
                }
                case Instr.Label l -> lines.add(l.name() + ":");
                case Instr.Jump j -> op("goto " + j.target(), 0);
                case Instr.IfFalse f -> { load(f.cond()); op("ifeq " + f.target(), -1); }
                case Instr.Call c -> {
                    c.args().forEach(this::load);
                    op("invokestatic " + CLASS_NAME + "/" + c.callee().name() + descriptor(c.callee()),
                            1 - c.args().size());
                    if (c.dest() != null) store(c.dest());
                    else op("pop", -1);
                }
                case Instr.Print p -> print(p.value());
                case Instr.Return r -> { load(r.value()); op("ireturn", -1); }
            }
        }

        private void print(Operand value) {
            op("getstatic java/lang/System/out Ljava/io/PrintStream;", 1);
            load(value);
            switch (value.type()) {
                case INT -> op("invokevirtual java/io/PrintStream/println(I)V", -2);
                case BOOL -> {
                    op("invokestatic java/lang/String/valueOf(Z)Ljava/lang/String;", 0);
                    op("invokevirtual java/io/PrintStream/println(Ljava/lang/String;)V", -2);
                }
                case STRING -> op("invokevirtual java/io/PrintStream/println(Ljava/lang/String;)V", -2);
            }
        }

        private void binary(Instr.Binary b) {
            load(b.left());
            load(b.right());
            if (!b.op().isComparison()) {
                String opcode = switch (b.op()) {
                    case ADD -> "iadd";
                    case SUB -> "isub";
                    case MUL -> "imul";
                    case DIV -> "idiv";
                    default -> throw new IllegalStateException();
                };
                op(opcode, -1);
                store(b.dest());
                return;
            }
            // rezultat poređenja kao vrednost 0/1: if_icmpXX true; 0; goto end; true: 1; end:
            int id = condLabels++;
            String whenTrue = "C" + id + "T";
            String end = "C" + id + "E";
            op(branch(b.op()) + " " + whenTrue, -2);
            op("iconst_0", 1);
            op("goto " + end, 0);
            lines.add(whenTrue + ":");
            depth -= 1; // na labeli whenTrue stek je ponovo bez 0 sa vrha
            op("iconst_1", 1);
            lines.add(end + ":");
            store(b.dest());
        }

        private static String branch(BinOp op) {
            return switch (op) {
                case LT -> "if_icmplt";
                case LE -> "if_icmple";
                case GT -> "if_icmpgt";
                case GE -> "if_icmpge";
                case EQ -> "if_icmpeq";
                case NE -> "if_icmpne";
                default -> throw new IllegalStateException();
            };
        }

        private static String negatedBranch(BinOp op) {
            return switch (op) {
                case LT -> "if_icmpge";
                case LE -> "if_icmpgt";
                case GT -> "if_icmple";
                case GE -> "if_icmplt";
                case EQ -> "if_icmpne";
                case NE -> "if_icmpeq";
                default -> throw new IllegalStateException();
            };
        }
    }
}
