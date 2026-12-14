package raf.pp.minic.lexer;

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

    public int endColumn() { return column + Math.max(lexeme.length(), 1) - 1; }
}
