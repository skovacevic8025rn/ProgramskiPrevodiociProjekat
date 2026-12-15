package raf.pp.minic.ir;

/** Operand troadresne instrukcije: konstanta ili promenljiva (deklarisana ili privremena). */
public sealed interface Operand permits Operand.Const, Operand.Var {

    IrType type();

    /** Konstanta; vrednost je Integer, Boolean ili String zavisno od tipa. */
    record Const(IrType type, Object value) implements Operand {
        @Override public String toString() {
            return type == IrType.STRING ? "\"" + value + "\"" : String.valueOf(value);
        }
    }

    /** Promenljiva. Deklarisane imaju ime iz programa (x, x.1 kod senčenja), privremene t0, t1... */
    record Var(String name, IrType type, boolean temp) implements Operand {
        @Override public String toString() { return name; }
    }
}
