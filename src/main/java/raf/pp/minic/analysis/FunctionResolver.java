package raf.pp.minic.analysis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import raf.pp.minic.lexer.Token;
import raf.pp.minic.parser.Ast;

/**
 * Drugi prolaz semantičke analize: tabela potpisa funkcija i provera main-a.
 * Tabela se pravi pre obilaska tela, pa radi poziv funkcije koja je definisana kasnije.
 */
public final class FunctionResolver {
    private static final Map<Token.Kind, String> TYPE_CODES = Map.of(
            Token.Kind.BOOL, "B", Token.Kind.INT, "I", Token.Kind.STRING, "S");

    private final Map<String, Ast.FunctionDeclaration> functions = new HashMap<>();
    private final Consumer<String> report;

    public FunctionResolver() { this(line -> {}); }
    public FunctionResolver(Consumer<String> report) { this.report = report; }

    /** f(int x) → f#I; f(int x, bool y) → f#IB; fI() → fI#. */
    public static String signature(String name, List<Token.Kind> parameterTypes) {
        StringBuilder result = new StringBuilder(name).append('#');
        for (Token.Kind type : parameterTypes) result.append(TYPE_CODES.get(type));
        return result.toString();
    }

    public static String signature(Ast.FunctionDeclaration function) {
        List<Token.Kind> types = new ArrayList<>();
        for (Ast.Parameter parameter : function.parameters()) types.add(parameter.type().kind());
        return signature(function.name().lexeme(), types);
    }

    public Map<String, Ast.FunctionDeclaration> analyze(Ast.Program program) {
        functions.clear();
        report.accept("  Tabela potpisa:");
        for (Ast.FunctionDeclaration function : program.functions()) {
            String signature = signature(function);
            Ast.FunctionDeclaration previous = functions.putIfAbsent(signature, function);
            if (previous != null) {
                throw error(function.name(), "potpis " + signature + " je već definisan (prvi put "
                        + previous.name().line() + ":" + previous.name().column() + ")");
            }
            report.accept("    " + signature + " → " + function.returnType().lexeme()
                    + " @" + function.name().line() + ":" + function.name().column());
        }

        Ast.FunctionDeclaration main = functions.get("main#");
        if (main == null) {
            for (Ast.FunctionDeclaration function : program.functions()) {
                if (function.name().lexeme().equals("main")) {
                    throw error(function.name(), "main mora imati potpis int main()");
                }
            }
            // Gramatika traži bar jednu funkciju, pa prva funkcija uvek postoji.
            throw error(program.functions().getFirst().name(), "nedostaje int main() bez parametara");
        }
        if (main.returnType().kind() != Token.Kind.INT) {
            throw error(main.name(), "main mora imati potpis int main()");
        }

        return Map.copyOf(functions);
    }

    private SemanticException error(Token token, String message) {
        return SemanticException.at(token, message);
    }
}
