package raf.pp.minic.backend;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import raf.pp.minic.MiniC;
import raf.pp.minic.codegen.JasminGenerator;
import raf.pp.minic.ir.IrGenerator;
import raf.pp.minic.ir.IrProgram;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dva izvršavanja istog programa moraju dati isti izlaz:
 * (1) interpreter međujezika, (2) generisani Jasmin kod (verifikovan i izvršen u JasminVm).
 * Očekivani izlazi se proveravaju i ručno upisanim vrednostima.
 */
final class CodegenTest {

    private record Outcome(List<String> output, int exit) {}

    /** Proverava oba izvršavanja i vraća izlaz interpretera međujezika. */
    private static Outcome checkAll(String source) {
        MiniC.Result result = MiniC.analyze(source);
        assertTrue(result.ok(), result.errors().toString());

        IrProgram ir = IrGenerator.generate(result.program(), result.analysis());
        List<String> irOutput = new ArrayList<>();
        int irExit = IrInterpreter.run(ir, irOutput::add);
        Outcome expected = new Outcome(irOutput, irExit);

        String jasmin = JasminGenerator.generate(ir);
        List<String> vmOutput = new ArrayList<>();
        JasminVm vm = new JasminVm(jasmin, vmOutput::add);
        vm.verify();
        int vmExit = vm.runMain();
        assertEquals(expected.output(), vmOutput);
        assertEquals(expected.exit(), vmExit);
        return expected;
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = CodegenTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static final Map<String, List<String>> EXAMPLE_OUTPUT = Map.ofEntries(
            Map.entry("valid/primer-01.mc", List.of("120")),
            Map.entry("valid/primer-02.mc", List.of("12")),
            Map.entry("valid/primer-03.mc", List.of("55")),
            Map.entry("valid/primer-04.mc", List.of("30")),
            Map.entry("valid/primer-05.mc", List.of("Zdravo", "true", "false")),
            Map.entry("valid/primer-06.mc", List.of("5", "2")),
            Map.entry("valid/primer-07.mc", List.of("42", "1")),
            Map.entry("valid/primer-08.mc", List.of("2")),
            Map.entry("valid/primer-09.mc", List.of("true", "false")),
            Map.entry("valid/primer-10.mc", List.of("5", "2")),
            Map.entry("valid/primer-11.mc", List.of("1", "0", "-1")),
            Map.entry("valid/primer-12.mc", List.of("0", "0", "1")));

    @Test void sviIspravniPrimeriDajuOcekivaniIzlaz() throws IOException {
        int count = 0;
        for (String line : resource("/examples/index.txt").split("\\R")) {
            String path = line.split("\\|")[0];
            if (!path.startsWith("valid/")) continue;
            Outcome o = checkAll(resource("/examples/" + path));
            assertEquals(EXAMPLE_OUTPUT.get(path), o.output());
            assertEquals(0, o.exit());
            count++;
        }
        assertEquals(EXAMPLE_OUTPUT.size(), count);
    }

    @Test void velicinaStekaJeTacnoIzracunata() {
        MiniC.Result result = MiniC.analyze("""
                int f(int a, int b) { return a * (b + 1) - (a - b) / 2; }
                int main() { print(f(3, 4)); print(true); return 0; }
                """);
        String jasmin = JasminGenerator.generate(IrGenerator.generate(result.program(), result.analysis()));
        JasminVm vm = new JasminVm(jasmin, s -> { });
        vm.verify();
        for (String key : List.of("f(II)I", "main()I")) {
            assertEquals(vm.observedMaxStack(key), vm.declaredMaxStack(key), key);
        }
    }

    @Test void konstanteSvihVelicina() {
        Outcome o = checkAll("""
                int main() {
                    print(-1); print(0); print(5); print(6); print(127); print(128);
                    print(-128); print(-129); print(32767); print(32768); print(-32768); print(-32769);
                    print(2147483647); print(0 - 2147483647 - 1);
                    return 0;
                }
                """);
        assertEquals(List.of("-1", "0", "5", "6", "127", "128", "-128", "-129",
                "32767", "32768", "-32768", "-32769", "2147483647", "-2147483648"), o.output());
    }

    @Test void senčenjePreopterećenjeIRekurzija() {
        Outcome o = checkAll("""
                int f(int x) { return x + 1; }
                int f(bool b) { if (b) { return 10; } return 20; }
                int fact(int n) { if (n <= 1) { return 1; } return n * fact(n - 1); }
                int main() {
                    int x = 2;
                    { int x = x + 3; print(x); }
                    print(x);
                    print(f(41)); print(f(false)); print(fact(5));
                    return x;
                }
                """);
        assertEquals(List.of("5", "2", "42", "20", "120"), o.output());
        assertEquals(2, o.exit());
    }

    @Test void logickeVrednostiStringoviIKontrolaToka() {
        Outcome o = checkAll("""
                bool even(int n) { return n - n / 2 * 2 == 0; }
                int main() {
                    string s = "Zdravo, svete";
                    print(s);
                    bool b = 3 < 4;
                    print(b); print(!b); print(1 == 2); print(true != false);
                    int i = 0;
                    while (i < 6) {
                        if (even(i)) { print(i); } else { print(0 - i); }
                        i = i + 1;
                    }
                    return 0;
                }
                """);
        assertEquals(List.of("Zdravo, svete", "true", "false", "false", "true",
                "0", "-1", "2", "-3", "4", "-5"), o.output());
    }

    @Test void ifElseGdeObaOgrankaVracajuIMetodaZavrsavaLabelom() {
        Outcome o = checkAll("""
                int sign(int n) {
                    if (n < 0) { return -1; } else { if (n == 0) { return 0; } else { return 1; } }
                }
                int main() { print(sign(-9)); print(sign(0)); print(sign(9)); return 0; }
                """);
        assertEquals(List.of("-1", "0", "1"), o.output());
    }

    @Test void nestedPetljeIPoziviKaoNaredba() {
        Outcome o = checkAll("""
                int show(int n) { print(n); return n; }
                int main() {
                    int i = 0; int sum = 0;
                    while (i < 3) {
                        int j = 0;
                        while (j < 2) { sum = sum + i * j; j = j + 1; }
                        show(i);
                        i = i + 1;
                    }
                    print(sum);
                    return 0;
                }
                """);
        assertEquals(List.of("0", "1", "2", "3"), o.output());
    }

    @Test void stringSaSpecijalnimZnacima() {
        Outcome o = checkAll("int main() { string s = \"a; b: c (d)\"; print(s); return 0; }");
        assertEquals(List.of("a; b: c (d)"), o.output());
    }

    @Test void deljenjeNulomPucaIUGenerisanomKodu() {
        MiniC.Result result = MiniC.analyze("int main() { int a = 0; print(10 / a); return 0; }");
        String jasmin = JasminGenerator.generate(IrGenerator.generate(result.program(), result.analysis()));
        JasminVm vm = new JasminVm(jasmin, s -> { });
        vm.verify();
        assertThrows(ArithmeticException.class, vm::runMain);
    }
}
