package raf.pp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.MiniC;
import raf.pp.minic.codegen.JasminGenerator;
import raf.pp.minic.ir.IrGenerator;
import raf.pp.minic.ir.IrProgram;
import raf.pp.minic.parser.Ast;


final class Cli {
    private Cli() {}

    static int run(String file, List<String> options) throws IOException {
        String source = Files.readString(Path.of(file), StandardCharsets.UTF_8);
        MiniC.Result result = MiniC.analyze(source);

        System.out.println(MiniC.tokenTable(result.tokens()));
        System.out.println();
        for (Diagnostic error : result.errors()) System.out.println(error);
        if (result.syntaxSkipped()) {
            System.out.println("Sintaksna analiza je preskočena zbog leksičkih grešaka.");
        }
        if (result.program() != null) {
            System.out.println("Sintaksno stablo:");
            System.out.print(Ast.format(result.program()));
            System.out.println();
            System.out.println("Semantička analiza:");
            System.out.println(result.semanticReport());
        }
        if (!result.ok()) return 1;
        if (options.contains("--ir") || options.contains("--jasmin") || options.contains("--out")) {
            IrProgram ir = IrGenerator.generate(result.program(), result.analysis());
            if (options.contains("--ir")) {
                System.out.println();
                System.out.println("Međujezik (IR):");
                System.out.println(ir.format());
            }
            String jasmin = JasminGenerator.generate(ir);
            if (options.contains("--jasmin")) {
                System.out.println();
                System.out.println("Jasmin:");
                System.out.println(jasmin);
            }
            int out = options.indexOf("--out");
            if (out >= 0) {
                if (out + 1 >= options.size()) {
                    System.out.println("--out zahteva putanju do .j fajla");
                    return 2;
                }
                Path target = Path.of(options.get(out + 1));
                Files.writeString(target, jasmin, StandardCharsets.US_ASCII);
                System.out.println();
                System.out.println("Jasmin kod upisan u " + target + " (klasa " + JasminGenerator.CLASS_NAME + ")");
            }
        }
        return 0;
    }
}
