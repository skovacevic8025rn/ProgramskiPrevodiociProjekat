package raf.pp.minic;

import java.util.List;

import org.junit.jupiter.api.Test;

import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.analysis.NameResolver;
import raf.pp.minic.parser.Ast;

import static org.junit.jupiter.api.Assertions.*;

/** Semantička analiza: imena i opsezi, potpisi funkcija, tipovi (po uzoru na testove sa vežbi). */
final class SemanticTest {

    private static MiniC.Result ok(String source) {
        MiniC.Result result = MiniC.analyze(source);
        assertTrue(result.ok(), () -> "neočekivana greška: " + result.errors());
        assertNotNull(result.analysis());
        return result;
    }

    private static Diagnostic error(String source) {
        MiniC.Result result = MiniC.analyze(source);
        assertTrue(result.syntaxOk(), () -> "leksika i sintaksa moraju da prođu: " + result.errors());
        assertEquals(1, result.errors().size(), source);
        Diagnostic d = result.errors().get(0);
        assertEquals(Phase.SEMANTIC, d.phase(), source);
        return d;
    }

    // ---- imena i opsezi ----

    @Test void promenljivaPostajeVidljivaTekPosleDeklaracije() {
        Diagnostic d = error("int main() { print(x); int x = 1; return x; }");
        assertTrue(d.message().contains("kod 'x': ime nije deklarisano"), d.message());
    }

    @Test void upotrebeSeVezujuZaDeklaracijuUOdgovarajucemOpsegu() {
        MiniC.Result result = ok("""
                int main() {
                    int x = 7;
                    {
                        int x = x + 1;
                        x = x + 2;
                    }
                    return x;
                }
                """);
        var variables = result.analysis().variables();
        var statements = result.program().functions().getFirst().body().statements();
        var outer = (Ast.VarDeclaration) statements.get(0);
        var block = (Ast.Block) statements.get(1);
        var inner = (Ast.VarDeclaration) block.statements().get(0);
        var initializer = (Ast.Binary) inner.initializer();
        var assignment = (Ast.Assign) block.statements().get(1);
        var returned = (Ast.Return) statements.get(2);

        NameResolver.Variable outerVariable = variables.get(outer.name());
        NameResolver.Variable innerVariable = variables.get(inner.name());
        // desni x u inicijalizatoru je spoljašnji, jer novo ime važi tek posle inicijalizatora
        assertSame(outerVariable, variables.get(((Ast.VarReference) initializer.left()).token()));
        assertSame(innerVariable, variables.get(assignment.name()));
        assertSame(outerVariable, variables.get(((Ast.VarReference) returned.value()).token()));
        assertNotSame(outerVariable, innerVariable);
    }

    @Test void parametarINovaPromenljivaUTeluDeleOpseg() {
        Diagnostic d = error("int f(int x) { int x = 1; return x; } int main() { return f(1); }");
        assertTrue(d.message().contains("već deklarisano u ovom bloku"), d.message());
    }

    @Test void promenljivaIFunkcijaMoguImatiIstoIme() {
        ok("int f() { return 1; } int main() { int f = 2; return f + f(); }");
    }

    // ---- potpisi funkcija ----

    @Test void povratniTipNeRazlikujeDvaJednakaPotpisa() {
        Diagnostic d = error("int f(int x) { return x; } bool f(int y) { return true; } int main() { return 0; }");
        assertTrue(d.message().contains("potpis f#I je već definisan"), d.message());
    }

    @Test void istoImeIBrojArgumenataNisuDovoljniBezTacnogPotpisa() {
        Diagnostic d = error("int f(int x, bool y) { return x; } int f(bool x, int y) { return y; } "
                + "int main() { return f(1, 2); }");
        assertTrue(d.message().contains("ne postoji potpis f#II"), d.message());
    }

    @Test void preopterecenPozivBiraPraviPotpis() {
        MiniC.Result result = ok("int f(int x) { return x + 1; } bool f(bool x) { return !x; } "
                + "int main() { print(f(false)); return f(2); }");
        var functions = result.analysis().functions();
        var calls = result.analysis().types().calls();
        var main = result.program().functions().get(2);
        var print = (Ast.Print) main.body().statements().get(0);
        var returned = (Ast.Return) main.body().statements().get(1);
        assertSame(functions.get("f#B"), calls.get((Ast.FunctionCall) print.value()));
        assertSame(functions.get("f#I"), calls.get((Ast.FunctionCall) returned.value()));
    }

    @Test void ugnjezdeniPoziviSeRazresavajuOdUnutrasnjegKaSpoljasnjem() {
        String report = ok("""
                int f(int x, bool uslov) { return x; }
                bool f(bool x, int y) { return x; }
                int main() {
                    bool b = f(true, f(2, false));
                    return 0;
                }
                """).semanticReport();
        int inner = report.indexOf("poziv f#IB → int");
        int outer = report.indexOf("poziv f#BI → bool");
        assertTrue(inner >= 0 && outer > inner, report);
    }

    // ---- tipovi ----

    @Test void tipskeGreskeImajuMestoIOpis() {
        record Case(String source, String place, String detail) {}
        List<Case> cases = List.of(
                new Case("int main() { bool x = true; x = 1; return 0; }", "kod 'x'", "dodela"),
                new Case("int main() { return -true; }", "kod '-'", "unarni operator"),
                new Case("int main() { return !1; }", "kod '!'", "unarni operator"),
                new Case("int main() { return 1 + false; }", "kod '+'", "desni operand"),
                new Case("int main() { if (true < 2) return 1; return 0; }", "kod '<'", "levi operand"),
                new Case("int main() { if (1 == true) return 1; return 0; }", "kod '=='", "jednakosti"),
                new Case("int main() { if (1) return 1; return 0; }", "kod 'if'", "if uslov"),
                new Case("int main() { while (2) { return 1; } return 0; }", "kod 'while'", "while uslov"),
                new Case("int main() { return true; }", "kod 'return'", "povratna vrednost"),
                new Case("int main() { while (true) { return 1; } }", "kod 'main'", "ne vraćaju sve putanje"),
                new Case("int main() { string a = 1; return 0; }", "kod 'a'", "inicijalizator"),
                new Case("int main() { string a = \"a\"; a = true; return 0; }", "kod 'a'", "dodela"),
                new Case("int main() { string a = \"a\"; if (a == \"a\") return 1; return 0; }",
                        "kod '=='", "poređenje stringova"));
        for (Case test : cases) {
            Diagnostic d = error(test.source());
            assertEquals(1, d.line(), test.source());
            assertTrue(d.message().contains(test.place()), d.message());
            assertTrue(d.message().contains(test.detail()), d.message());
        }
    }

    @Test void returnUObeGraneIZaklanjanjeTipaSuDozvoljeni() {
        ok("""
                bool test(bool x) { if (x) return true; else return false; }
                int main() {
                    int x = 1;
                    { bool x = test(true); print(x); }
                    if (x == 1) return x;
                    return 0;
                }
                """);
    }

    @Test void stringoviSeMoguDodeljivatiIIspisivati() {
        String report = ok("""
                int main() {
                    string a = "aaaa";
                    string b = a;
                    b = "bbbb";
                    print(a);
                    print(b);
                    return 0;
                }
                """).semanticReport();
        assertTrue(report.contains("b: string ← izraz: string"), report);
    }

    // ---- izveštaj i redosled faza ----

    @Test void izvestajImaSveTriProlaza() {
        String report = ok("int f(int x) { return x; } int main() { int x = 2; { bool x = true; print(x); } return f(x); }")
                .semanticReport();
        assertTrue(report.contains("1. IMENA I OPSEZI"));
        assertTrue(report.contains("▸ blok"));
        assertTrue(report.contains("upotreba x @"));
        assertTrue(report.contains("2. POTPISI FUNKCIJA"));
        assertTrue(report.contains("f#I → int"));
        assertTrue(report.contains("3. TIPOVI I RETURN"));
        assertTrue(report.contains("poziv f#I → int"));
        assertTrue(report.contains("sve putanje vraćaju vrednost: da"));
    }

    @Test void izvestajOstajeVidljivDoMestaGreske() {
        MiniC.Result result = MiniC.analyze("int main() { int x = 1; print(y); return x; }");
        assertFalse(result.ok());
        assertTrue(result.semanticReport().contains("deklaracija x: int"), result.semanticReport());
        assertFalse(result.semanticReport().contains("2. POTPISI FUNKCIJA"));
    }

    @Test void sintaksnaGreskaPreskaceSemantiku() {
        MiniC.Result result = MiniC.analyze("int main() { int x = 2 return x; }");
        assertFalse(result.syntaxOk());
        assertTrue(result.semanticSkipped());
        assertNull(result.analysis());
        assertEquals("", result.semanticReport());
    }

    @Test void leksickaGreskaPreskaceSemantiku() {
        MiniC.Result result = MiniC.analyze("int main() { int x = 2 @ 3; return y; }");
        assertTrue(result.semanticSkipped());
        assertTrue(result.errors().stream().noneMatch(e -> e.phase() == Phase.SEMANTIC));
    }
}
