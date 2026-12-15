package raf.pp.minic.ir;

import java.util.List;
import java.util.stream.Collectors;

import raf.pp.minic.ir.Instr.Callee;
import raf.pp.minic.ir.Operand.Var;

public record IrFunction(String name, IrType returns, List<Var> params, List<Instr> body) {
    public IrFunction {
        params = List.copyOf(params);
        body = List.copyOf(body);
    }

    public Callee callee() {
        return new Callee(name, params.stream().map(Var::type).toList(), returns);
    }

    public String signature() { return callee().signature(); }

    /** Čitljiv ispis: labele uvučene manje od instrukcija. */
    public String format() {
        StringBuilder out = new StringBuilder("func ").append(returns).append(' ').append(name)
                .append(params.stream().map(p -> p.type() + " " + p.name())
                        .collect(Collectors.joining(", ", "(", "):\n")));
        for (Instr instr : body) {
            out.append(instr instanceof Instr.Label ? "  " : "      ").append(instr).append('\n');
        }
        return out.toString();
    }
}
