package raf.pp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.MiniC;
import raf.pp.minic.parser.Ast;

/** Isti prednji deo prevodioca iz konzole: tabela tokena, greške i AST. Bez prozora. */
final class Cli {
    private Cli() {}

    static int run(String file) throws IOException {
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
        return result.ok() ? 0 : 1;
    }
}
