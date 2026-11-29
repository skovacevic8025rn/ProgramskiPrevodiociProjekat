package raf.pp.minic.lexer;

/**
 * Token: vrsta, tekst (lexeme), vrednost (literal), pozicija.
 * line i column počinju od 1, offset je indeks prvog karaktera u izvornom tekstu.
 * literal je Integer za NUMBER, String (bez navodnika) za STRING_LITERAL,
 * Boolean za TRUE/FALSE, a za sve ostale tokene null.
 */
public record Token(Kind kind, String lexeme, Object literal, int line, int column, int offset) {

    public enum Kind {
        INT, BOOL, STRING, TRUE, FALSE, IF, ELSE, WHILE, PRINT, RETURN,
        IDENT, NUMBER, STRING_LITERAL,
        LPAREN, RPAREN, LBRACE, RBRACE, COMMA, SEMICOLON,
        ASSIGN, EQUAL_EQUAL, BANG, BANG_EQUAL,
        LESS, LESS_EQUAL, GREATER, GREATER_EQUAL,
        PLUS, MINUS, STAR, SLASH,
        EOF
    }

    /** Poslednja kolona tokena (svi tokeni su u jednom redu). */
    public int endColumn() { return column + Math.max(lexeme.length(), 1) - 1; }
}
