package raf.pp.minic.lexer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.Diagnostic.Phase;

import static raf.pp.minic.lexer.Token.Kind.*;

/**
 * Leksička analiza: izvorni tekst -> tokeni.
 * Lexer ne staje na prvoj grešci. Prijavi je, preskoči pogrešan deo i nastavi,
 * pa korisnik odjednom vidi sve leksičke greške.
 */
public final class Lexer {

    /** Deo teksta [start, end). Koristi se za bojenje komentara. */
    public record Span(int start, int end) {}

    public record Result(List<Token> tokens, List<Diagnostic> errors, List<Span> comments) {}

    private static final Map<String, Token.Kind> KEYWORDS = Map.of(
            "int", INT, "bool", BOOL, "string", STRING,
            "true", TRUE, "false", FALSE,
            "if", IF, "else", ELSE, "while", WHILE,
            "print", PRINT, "return", RETURN);

    private static final String SYMBOL_CHARS = "(){},;=!<>+-*/";

    private final String source;
    private final List<Token> tokens = new ArrayList<>();
    private final List<Diagnostic> errors = new ArrayList<>();
    private final List<Span> comments = new ArrayList<>();
    private int pos = 0;
    private int line = 1;
    private int col = 1;

    private Lexer(String source) { this.source = source; }

    public static Result tokenize(String source) {
        return new Lexer(source).scan();
    }

    private Result scan() {
        while (!atEnd()) scanOne();
        tokens.add(new Token(EOF, "", null, line, col, pos));
        return new Result(List.copyOf(tokens), List.copyOf(errors), List.copyOf(comments));
    }

    private void scanOne() {
        int start = pos;
        int startLine = line;
        int startCol = col;
        char c = advance();

        if (c == ' ' || c == '\t' || c == '\r' || c == '\n') return;

        if (c == '/' && match('/')) {
            while (!atEnd() && peek() != '\n' && peek() != '\r') advance();
            comments.add(new Span(start, pos));
            return;
        }

        if (isDigit(c)) {
            while (isDigit(peek())) advance();
            String text = source.substring(start, pos);
            Integer value = parseInt(text);
            if (value == null) {
                error(startLine, startCol, start, text.length(),
                        "ceo broj je van opsega tipa int: " + text);
            }
            tokens.add(new Token(NUMBER, text, value, startLine, startCol, start));
            return;
        }

        if (isIdentStart(c)) {
            while (isIdentPart(peek())) advance();
            String text = source.substring(start, pos);
            Token.Kind kind = KEYWORDS.getOrDefault(text, IDENT);
            Object literal = kind == TRUE ? Boolean.TRUE : kind == FALSE ? Boolean.FALSE : null;
            tokens.add(new Token(kind, text, literal, startLine, startCol, start));
            return;
        }

        if (c == '"') {
            scanString(start, startLine, startCol);
            return;
        }

        Token.Kind kind = switch (c) {
            case '(' -> LPAREN;
            case ')' -> RPAREN;
            case '{' -> LBRACE;
            case '}' -> RBRACE;
            case ',' -> COMMA;
            case ';' -> SEMICOLON;
            case '+' -> PLUS;
            case '-' -> MINUS;
            case '*' -> STAR;
            case '/' -> SLASH;
            case '=' -> match('=') ? EQUAL_EQUAL : ASSIGN;
            case '!' -> match('=') ? BANG_EQUAL : BANG;
            case '<' -> match('=') ? LESS_EQUAL : LESS;
            case '>' -> match('=') ? GREATER_EQUAL : GREATER;
            default -> null;
        };
        if (kind != null) {
            tokens.add(new Token(kind, source.substring(start, pos), null, startLine, startCol, start));
            return;
        }

        // Nepoznat znak. Susedni nepoznati znakovi se prijavljuju zajedno kao jedna greška.
        while (!atEnd() && !isKnownStart(peek())) advance();
        String text = source.substring(start, pos);
        boolean single = text.codePointCount(0, text.length()) == 1;
        error(startLine, startCol, start, text.length(),
                (single ? "neočekivan znak '" : "neočekivani znakovi '") + text + "'");
    }

    /** Poziva se kad je otvarajući navodnik već pročitan. */
    private void scanString(int start, int startLine, int startCol) {
        String badMessage = null;
        int badLine = 0, badCol = 0, badOffset = 0;

        while (!atEnd() && peek() != '"' && peek() != '\n' && peek() != '\r') {
            int cLine = line, cCol = col, cPos = pos;
            char ch = advance();
            if (badMessage != null) continue;
            if (ch == '\\') badMessage = "escape sekvence nisu podržane u string literalu";
            else if (ch < 32 || ch > 126) badMessage = "string literal podržava samo vidljive ASCII znakove";
            if (badMessage != null) { badLine = cLine; badCol = cCol; badOffset = cPos; }
        }

        if (atEnd() || peek() != '"') {
            error(startLine, startCol, start, pos - start,
                    "nezavršen string literal (nedostaje završni navodnik u istom redu)");
            return;
        }
        advance(); // završni navodnik
        String text = source.substring(start, pos);
        tokens.add(new Token(STRING_LITERAL, text, text.substring(1, text.length() - 1),
                startLine, startCol, start));
        if (badMessage != null) error(badLine, badCol, badOffset, 1, badMessage);
    }

    // ---- pomoćne metode ----

    private void error(int l, int c, int offset, int length, String message) {
        errors.add(new Diagnostic(Phase.LEXICAL, l, c, offset, length, message));
    }

    private boolean atEnd() { return pos >= source.length(); }

    private char peek() { return atEnd() ? '\0' : source.charAt(pos); }

    /** Pročita jedan karakter i ažurira liniju i kolonu. CRLF se računa kao jedan novi red. */
    private char advance() {
        char c = source.charAt(pos++);
        if (c == '\n') {
            line++;
            col = 1;
        } else if (c == '\r') {
            if (peek() != '\n') { line++; col = 1; } // samo CR je novi red; kod CRLF broji '\n'
        } else {
            col++;
        }
        return c;
    }

    private boolean match(char expected) {
        if (atEnd() || source.charAt(pos) != expected) return false;
        advance();
        return true;
    }

    private static Integer parseInt(String text) {
        try { return Integer.parseInt(text); }
        catch (NumberFormatException ex) { return null; }
    }

    private static boolean isDigit(char c) { return c >= '0' && c <= '9'; }

    private static boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    private static boolean isIdentPart(char c) { return isIdentStart(c) || isDigit(c); }

    /** Da li karakter može da započne neki ispravan token (ili je razmak)? */
    private static boolean isKnownStart(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == '"'
                || isDigit(c) || isIdentStart(c) || SYMBOL_CHARS.indexOf(c) >= 0;
    }
}
