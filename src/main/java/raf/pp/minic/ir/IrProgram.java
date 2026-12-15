package raf.pp.minic.ir;

import java.util.List;
import java.util.stream.Collectors;

public record IrProgram(List<IrFunction> functions) {
    public IrProgram { functions = List.copyOf(functions); }

    public String format() {
        return functions.stream().map(IrFunction::format).collect(Collectors.joining("\n")).stripTrailing();
    }
}
