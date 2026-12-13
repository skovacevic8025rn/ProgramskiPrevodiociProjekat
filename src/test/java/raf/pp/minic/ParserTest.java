package raf.pp.minic;

import org.junit.jupiter.api.Test;

import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.lexer.Token.Kind;
import raf.pp.minic.parser.Ast;

import static org.junit.jupiter.api.Assertions.*;

final class ParserTest {

    // Ovde se proverava samo sintaksa: kratki programi u testovima namerno nisu semantički potpuni.
    private static Ast.Program parse(String source) {
        MiniC.Result result = MiniC.analyze(source);
        assertTrue(result.syntaxOk(), () -> "neočekivana greška: " + result.errors());
        return result.program();
    }

    private static Diagnostic error(String source) {
        MiniC.Result result = MiniC.analyze(source);
        assertEquals(1, result.errors().size());
        return result.errors().get(0);
    }

    private static Ast.Stmt firstStatement(String body) {
        return parse("int main() { " + body + " }").functions().get(0).body().statements().get(0);
    }

    @Test void prioritetMnozenjaJeVeciOdSabiranja() {
        Ast.Print print = (Ast.Print) firstStatement("print(2 + 3 * 4);");
        Ast.Binary plus = (Ast.Binary) print.value();
        assertEquals(Kind.PLUS, plus.operator().kind());
        assertEquals(Kind.STAR, ((Ast.Binary) plus.right()).operator().kind());
    }

    @Test void oduzimanjeJeLevoAsocijativno() {
        Ast.Print print = (Ast.Print) firstStatement("print(10 - 3 - 2);");
        Ast.Binary outer = (Ast.Binary) print.value();
        assertTrue(outer.left() instanceof Ast.Binary);   // (10 - 3) - 2
        assertTrue(outer.right() instanceof Ast.IntLiteral);
    }

    @Test void unarniMinusINegacija() {
        assertTrue(((Ast.Return) firstStatement("return -1;")).value() instanceof Ast.Unary);
        assertTrue(((Ast.Print) firstStatement("print(!true);")).value() instanceof Ast.Unary);
    }

    @Test void naredbaKojaPocinjeImenomJeDodelaIliPoziv() {
        assertTrue(firstStatement("x = 5;") instanceof Ast.Assign);
        assertTrue(firstStatement("f(1, 2);") instanceof Ast.CallStatement);
    }

    @Test void elsePripadaNajblizemIf() {
        Ast.If outer = (Ast.If) firstStatement("if (a > 0) if (a > 5) print(1); else print(2);");
        assertNull(outer.elseBranch());
        Ast.If inner = (Ast.If) outer.thenBranch();
        assertNotNull(inner.elseBranch());
    }

    @Test void lancanoElseIf() {
        Ast.If first = (Ast.If) firstStatement("if (a) { print(1); } else if (b) { print(2); } else { print(3); }");
        Ast.If second = (Ast.If) first.elseBranch();
        assertTrue(second.elseBranch() instanceof Ast.Block);
    }

    @Test void pozivFunkcijeUIzrazuSaArgumentima() {
        Ast.VarDeclaration decl = (Ast.VarDeclaration) firstStatement("int x = max(1, a + 2);");
        Ast.FunctionCall call = (Ast.FunctionCall) decl.initializer();
        assertEquals("max", call.name().lexeme());
        assertEquals(2, call.arguments().size());
    }

    @Test void programImaViseFunkcija() {
        assertEquals(2, parse("int f(int a, bool b) { return a; } bool g() { return true; }")
                .functions().size());
    }

    @Test void formatPrikazujeStablo() {
        String text = Ast.format(parse("int main() { print(1 + 2); return 0; }"));
        assertTrue(text.startsWith("Program\n  Function int main()\n    Block\n      Print\n        Binary +\n"));
    }

    @Test void sintaksneGreskeImajuTacnuPoziciju() {
        Diagnostic d = error("int main() {\n    int x = 2\n    return x;\n}");
        assertEquals(Phase.SYNTAX, d.phase());
        assertEquals(3, d.line());
        assertEquals(5, d.column());
        assertTrue(d.message().contains("';'"));
    }

    @Test void nezatvorenBlokPrijavljujeKrajDatoteke() {
        Diagnostic d = error("int main() { return 0;");
        assertTrue(d.message().contains("kraj datoteke"));
    }

    @Test void prazanProgramJeGreska() {
        assertEquals(Phase.SYNTAX, error("").phase());
    }

    @Test void leksickaGreskaZaustavljaSintaksnuAnalizu() {
        MiniC.Result result = MiniC.analyze("int main() { int x = 2 @ 3; return x; }");
        assertFalse(result.lexicalOk());
        assertTrue(result.syntaxSkipped());
        assertNull(result.program());
    }
}
