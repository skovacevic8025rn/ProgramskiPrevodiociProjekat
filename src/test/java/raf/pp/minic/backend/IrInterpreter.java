package raf.pp.minic.backend;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import raf.pp.minic.ir.Instr;
import raf.pp.minic.ir.IrFunction;
import raf.pp.minic.ir.IrProgram;
import raf.pp.minic.ir.Operand;

/** Pomoćni interpreter međujezika, samo za testove: poredi izlaz IR-a sa izlazom izvornog programa. */
final class IrInterpreter {

    private final Map<String, IrFunction> functions = new HashMap<>();
    private final Consumer<String> out;

    private IrInterpreter(IrProgram program, Consumer<String> out) {
        for (IrFunction f : program.functions()) functions.put(f.signature(), f);
        this.out = out;
    }

    static int run(IrProgram program, Consumer<String> out) {
        IrInterpreter interpreter = new IrInterpreter(program, out);
        return (Integer) interpreter.call(interpreter.functions.get("main()"), List.of());
    }

    private Object call(IrFunction function, List<Object> args) {
        Map<String, Object> frame = new HashMap<>();
        for (int i = 0; i < args.size(); i++) frame.put(function.params().get(i).name(), args.get(i));
        Map<String, Integer> labels = new HashMap<>();
        List<Instr> body = function.body();
        for (int i = 0; i < body.size(); i++) {
            if (body.get(i) instanceof Instr.Label l) labels.put(l.name(), i);
        }
        int pc = 0;
        while (true) {
            Instr instr = body.get(pc++);
            switch (instr) {
                case Instr.Copy c -> frame.put(c.dest().name(), value(c.src(), frame));
                case Instr.Binary b -> frame.put(b.dest().name(), binary(b, frame));
                case Instr.Unary u -> {
                    Object v = value(u.src(), frame);
                    frame.put(u.dest().name(), u.op() == Instr.UnOp.NEG ? (Object) (-(Integer) v) : (Object) !(Boolean) v);
                }
                case Instr.Label ignored -> { }
                case Instr.Jump j -> pc = labels.get(j.target());
                case Instr.IfFalse f -> { if (!(Boolean) value(f.cond(), frame)) pc = labels.get(f.target()); }
                case Instr.Call c -> {
                    List<Object> arguments = new ArrayList<>();
                    for (Operand a : c.args()) arguments.add(value(a, frame));
                    Object result = call(functions.get(c.callee().signature()), arguments);
                    if (c.dest() != null) frame.put(c.dest().name(), result);
                }
                case Instr.Print p -> out.accept(String.valueOf(value(p.value(), frame)));
                case Instr.Return r -> { return value(r.value(), frame); }
            }
        }
    }

    private static Object value(Operand operand, Map<String, Object> frame) {
        return switch (operand) {
            case Operand.Const c -> c.value();
            case Operand.Var v -> {
                Object value = frame.get(v.name());
                if (value == null) throw new IllegalStateException("promenljiva bez vrednosti: " + v.name());
                yield value;
            }
        };
    }

    private static Object binary(Instr.Binary b, Map<String, Object> frame) {
        Object l = value(b.left(), frame);
        Object r = value(b.right(), frame);
        return switch (b.op()) {
            case ADD -> (Integer) l + (Integer) r;
            case SUB -> (Integer) l - (Integer) r;
            case MUL -> (Integer) l * (Integer) r;
            case DIV -> (Integer) l / (Integer) r;
            case LT -> (Integer) l < (Integer) r;
            case LE -> (Integer) l <= (Integer) r;
            case GT -> (Integer) l > (Integer) r;
            case GE -> (Integer) l >= (Integer) r;
            case EQ -> l.equals(r);
            case NE -> !l.equals(r);
        };
    }
}
