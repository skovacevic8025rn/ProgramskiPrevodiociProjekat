package raf.pp.minic.ir;

import java.util.List;
import java.util.stream.Collectors;

import raf.pp.minic.ir.Operand.Var;

/** Instrukcije troadresnog međujezika. */
public sealed interface Instr {

    enum BinOp {
        ADD("+"), SUB("-"), MUL("*"), DIV("/"),
        LT("<"), LE("<="), GT(">"), GE(">="), EQ("=="), NE("!=");

        private final String symbol;
        BinOp(String symbol) { this.symbol = symbol; }
        public boolean isComparison() { return ordinal() >= LT.ordinal(); }
        @Override public String toString() { return symbol; }
    }

    enum UnOp {
        NEG("-"), NOT("!");

        private final String symbol;
        UnOp(String symbol) { this.symbol = symbol; }
        @Override public String toString() { return symbol; }
    }

    /** Pozivalac funkcije: ime i potpis (preopterećene funkcije se razlikuju po tipovima parametara). */
    record Callee(String name, List<IrType> params, IrType returns) {
        public String signature() {
            return name + params.stream().map(IrType::toString).collect(Collectors.joining(",", "(", ")"));
        }
        @Override public String toString() { return signature(); }
    }

    record Copy(Var dest, Operand src) implements Instr {
        @Override public String toString() { return dest + " = " + src; }
    }

    record Binary(Var dest, BinOp op, Operand left, Operand right) implements Instr {
        @Override public String toString() { return dest + " = " + left + " " + op + " " + right; }
    }

    record Unary(Var dest, UnOp op, Operand src) implements Instr {
        @Override public String toString() { return dest + " = " + op + src; }
    }

    record Label(String name) implements Instr {
        @Override public String toString() { return name + ":"; }
    }

    record Jump(String target) implements Instr {
        @Override public String toString() { return "goto " + target; }
    }

    record IfFalse(Operand cond, String target) implements Instr {
        @Override public String toString() { return "if_false " + cond + " goto " + target; }
    }

    /** Poziv; dest je null kada se povratna vrednost odbacuje (poziv kao naredba). */
    record Call(Var dest, Callee callee, List<Operand> args) implements Instr {
        public Call { args = List.copyOf(args); }
        @Override public String toString() {
            String arguments = args.stream().map(Operand::toString).collect(Collectors.joining(", "));
            return (dest == null ? "" : dest + " = ") + "call " + callee
                    + (arguments.isEmpty() ? "" : " " + arguments);
        }
    }

    record Print(Operand value) implements Instr {
        @Override public String toString() { return "print " + value; }
    }

    record Return(Operand value) implements Instr {
        @Override public String toString() { return "return " + value; }
    }
}
