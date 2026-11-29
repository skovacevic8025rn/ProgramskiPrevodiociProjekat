package raf.pp.minic;

import java.util.List;

import org.junit.jupiter.api.Test;

import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.lexer.Lexer;
import raf.pp.minic.lexer.Token;
import raf.pp.minic.lexer.Token.Kind;

import static org.junit.jupiter.api.Assertions.*;

final class LexerTest {

    private static List<Kind> kinds(String source) {
        return Lexer.tokenize(source).tokens().stream().map(Token::kind).toList();
    }

    @Test void prepoznajeKljucneReciIdentifikatoreIBrojeve() {
        assertEquals(List.of(Kind.INT, Kind.IDENT, Kind.ASSIGN, Kind.NUMBER, Kind.SEMICOLON, Kind.EOF),
                kinds("int x = 5;"));
        assertEquals(List.of(Kind.PRINT, Kind.IDENT, Kind.TRUE, Kind.FALSE, Kind.EOF),
                kinds("print integer true false"));
    }

    @Test void razlikujeDugeIKratkeOperatore() {
        assertEquals(List.of(Kind.EQUAL_EQUAL, Kind.BANG_EQUAL, Kind.LESS_EQUAL, Kind.GREATER_EQUAL,
                        Kind.ASSIGN, Kind.BANG, Kind.LESS, Kind.GREATER, Kind.EOF),
                kinds("== != <= >= = ! < >"));
    }

    @Test void tokenImaLiteralILiniju() {
        List<Token> tokens = Lexer.tokenize("int n = 12;\nprint(\"Zdravo\");").tokens();
        Token number = tokens.get(3);
        assertEquals(Kind.NUMBER, number.kind());
        assertEquals(12, number.literal());
        assertEquals(1, number.line());
        assertEquals(9, number.column());
        assertEquals(10, number.endColumn());
        Token text = tokens.get(7);
        assertEquals(Kind.STRING_LITERAL, text.kind());
        assertEquals("\"Zdravo\"", text.lexeme());
        assertEquals("Zdravo", text.literal());
        assertEquals(2, text.line());
        assertEquals(Boolean.TRUE, Lexer.tokenize("true").tokens().get(0).literal());
    }

    @Test void komentarSePreskaceAliSePamti() {
        Lexer.Result result = Lexer.tokenize("int x; // komentar\nint y;");
        assertEquals(1, result.comments().size());
        assertEquals(6, result.tokens().stream().filter(t -> t.kind() != Kind.EOF).count());
    }

    @Test void stringSaKomentaromUnutarNijeKomentar() {
        Lexer.Result result = Lexer.tokenize("print(\"tekst // nije komentar\");");
        assertTrue(result.errors().isEmpty());
        assertEquals(0, result.comments().size());
    }

    @Test void crlfJeJedanNoviRed() {
        List<Token> tokens = Lexer.tokenize("int main() {\r\n// k\r\nreturn 0;\r\n}").tokens();
        Token ret = tokens.stream().filter(t -> t.kind() == Kind.RETURN).findFirst().orElseThrow();
        assertEquals(3, ret.line());
        assertEquals(1, ret.column());
    }

    @Test void nepoznatZnakSePrijavljujeIAnalizaNastavlja() {
        Lexer.Result result = Lexer.tokenize("int x = 2 @ 3;");
        assertEquals(1, result.errors().size());
        Diagnostic error = result.errors().get(0);
        assertEquals(Phase.LEXICAL, error.phase());
        assertEquals(1, error.line());
        assertEquals(11, error.column());
        assertTrue(result.tokens().stream().anyMatch(t -> t.kind() == Kind.SEMICOLON));
    }

    @Test void susedniNepoznatiZnakoviSuJednaGreska() {
        assertEquals(1, Lexer.tokenize("a || b").errors().size());
        assertEquals(1, Lexer.tokenize("int \u0431\u0440\u043e\u0458 = 1;").errors().size());
    }

    @Test void prevelikBrojJeLeksickaGreska() {
        assertTrue(Lexer.tokenize("2147483647").errors().isEmpty());
        assertEquals(1, Lexer.tokenize("2147483648").errors().size());
    }

    @Test void decimalniBrojSeRazbijaNaBrojTackuIBroj() {
        Lexer.Result result = Lexer.tokenize("14.5");
        assertEquals(1, result.errors().size());
        assertEquals(3, result.errors().get(0).column()); // tačka je na koloni 3
    }

    @Test void greskeUStringuLiteralu() {
        assertEquals(1, Lexer.tokenize("\"abc").errors().size());           // nezavrsen
        assertEquals(1, Lexer.tokenize("\"a\\nb\"").errors().size());      // escape
        assertEquals(1, Lexer.tokenize("\"a\tb\"").errors().size());       // tab
        assertEquals(2, Lexer.tokenize("\"abc\nabc\"").errors().size()); // novi red prekida string, pa i drugi red ima nezavrsen string
        assertTrue(Lexer.tokenize("\"Zdravo svete\"").errors().isEmpty());
    }
}
