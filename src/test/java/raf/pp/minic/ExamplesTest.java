package raf.pp.minic;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import raf.pp.minic.Diagnostic.Phase;

import static org.junit.jupiter.api.Assertions.*;

/** Svi primeri iz resources/examples: ispravni prolaze, a svaki primer greške daje tačno očekivanu vrstu greške. */
final class ExamplesTest {

    private record Example(String path, String source) {}

    private static List<Example> load(String folder) throws IOException {
        List<Example> result = new ArrayList<>();
        try (InputStream in = ExamplesTest.class.getResourceAsStream("/examples/index.txt")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                String path = line.split("\\|", 2)[0];
                if (!path.startsWith(folder + "/")) continue;
                try (InputStream file = ExamplesTest.class.getResourceAsStream("/examples/" + path)) {
                    result.add(new Example(path, new String(file.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
        }
        return result;
    }

    @Test void ispravniPrimeriNemajuGresaka() throws IOException {
        List<Example> examples = load("valid");
        assertEquals(12, examples.size());
        for (Example e : examples) {
            MiniC.Result r = MiniC.analyze(e.source());
            assertTrue(r.ok(), e.path() + ": " + r.errors());
        }
    }

    @Test void leksickiPrimeriDajuLeksickeGreske() throws IOException {
        List<Example> examples = load("lex");
        assertEquals(10, examples.size());
        for (Example e : examples) {
            MiniC.Result r = MiniC.analyze(e.source());
            assertFalse(r.errors().isEmpty(), e.path());
            assertTrue(r.errors().stream().allMatch(d -> d.phase() == Phase.LEXICAL), e.path());
        }
    }

    @Test void sintaksniPrimeriDajuTacnoJednuSintaksnuGresku() throws IOException {
        List<Example> examples = load("syntax");
        assertEquals(10, examples.size());
        for (Example e : examples) {
            MiniC.Result r = MiniC.analyze(e.source());
            assertTrue(r.lexicalOk(), e.path() + ": leksika mora da prođe");
            assertEquals(1, r.errors().size(), e.path());
            assertEquals(Phase.SYNTAX, r.errors().get(0).phase(), e.path());
        }
    }

    /** Pozicije koje ste vi zapisali u SintaksneGreske.mc / LeksickeGreske.mc. */
    @Test void pozicijeGreskaOdgovarajuOcekivanim() throws IOException {
        int[][] syntax = {{3, 5}, {2, 15}, {3, 12}, {1, 10}, {4, 6}, {2, 13}, {2, 16}, {2, 12}, {3, 1}, {5, 13}};
        List<Example> s = load("syntax");
        for (int i = 0; i < syntax.length; i++) {
            Diagnostic d = MiniC.analyze(s.get(i).source()).errors().get(0);
            assertEquals(syntax[i][0], d.line(), s.get(i).path());
            assertEquals(syntax[i][1], d.column(), s.get(i).path());
        }
        int[][] lex = {{3, 9}, {2, 15}, {2, 12}, {2, 18}, {2, 32}, {2, 21}, {2, 17}, {2, 32}, {2, 21}, {2, 14}};
        List<Example> l = load("lex");
        for (int i = 0; i < lex.length; i++) {
            Diagnostic d = MiniC.analyze(l.get(i).source()).errors().get(0);
            assertEquals(lex[i][0], d.line(), l.get(i).path());
            assertEquals(lex[i][1], d.column(), l.get(i).path());
        }
    }
}
