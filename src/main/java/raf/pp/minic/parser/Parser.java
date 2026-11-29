package raf.pp.minic.parser;

import java.util.ArrayList;
import java.util.List;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.lexer.Token;

import static raf.pp.minic.lexer.Token.Kind.*;

/**
 * Sintaksna analiza: tokeni -> AST. Rekurzivni spust, jedna metoda po pravilu gramatike
 * (vidi resources/gramatika.txt). Gramatika je faktorisana tako da se svaki izbor
 * odlučuje na osnovu samo jednog sledećeg tokena (LL(1)).
 */
public final class Parser {
    private final List<Token> tokens;
    private int current;

    public Parser(List<Token> tokens) {
        if (tokens.isEmpty() || tokens.getLast().kind() != EOF) {
            throw new IllegalArgumentException("Parser očekuje listu tokena koja se završava sa EOF");
        }
        this.tokens = tokens;
    }

    // program = functionDecl { functionDecl } EOF ;
    public Ast.Program parse() {
        if (check(EOF)) throw error(peek(), "program mora da sadrži bar jednu funkciju");
        List<Ast.FunctionDeclaration> functions = new ArrayList<>();
        while (!check(EOF)) functions.add(functionDecl());
        return new Ast.Program(functions);
    }

    // functionDecl = ("int" | "bool") IDENT "(" [ parameter { "," parameter } ] ")" block ;
    private Ast.FunctionDeclaration functionDecl() {
        if (!match(INT, BOOL)) throw error(peek(), "očekuje se povratni tip funkcije (int ili bool)");
        Token type = previous();
        Token name = consume(IDENT, "očekuje se ime funkcije");
        consume(LPAREN, "očekuje se '(' posle imena funkcije");
        List<Ast.Parameter> parameters = new ArrayList<>();
        if (!check(RPAREN)) {
            do { parameters.add(parameter()); } while (match(COMMA));
        }
        consume(RPAREN, "očekuje se ')' posle parametara");
        return new Ast.FunctionDeclaration(type, name, parameters, block());
    }

    // parameter = ("int" | "bool") IDENT ;
    private Ast.Parameter parameter() {
        if (!match(INT, BOOL)) throw error(peek(), "očekuje se tip parametra");
        Token type = previous();
        Token name = consume(IDENT, "očekuje se ime parametra");
        return new Ast.Parameter(type, name);
    }

    // statement = declaration | IDENT namedStatementTail | printStmt | returnStmt | ifStmt | whileStmt | block ;
    private Ast.Stmt statement() {
        if (check(INT) || check(BOOL) || check(STRING)) return declaration();
        if (check(IDENT)) return namedStatement();
        if (check(PRINT)) return printStmt();
        if (check(RETURN)) return returnStmt();
        if (check(IF)) return ifStmt();
        if (check(WHILE)) return whileStmt();
        if (check(LBRACE)) return block();
        throw error(peek(), "očekuje se naredba");
    }

    // declaration = ("int" | "bool" | "string") IDENT "=" expression ";" ;
    private Ast.VarDeclaration declaration() {
        Token type = advance();
        Token name = consume(IDENT, "očekuje se ime promenljive");
        consume(ASSIGN, "deklaracija mora da ima početnu vrednost ('=')");
        Ast.Expr initializer = expression();
        consume(SEMICOLON, "očekuje se ';' posle deklaracije");
        return new Ast.VarDeclaration(type, name, initializer);
    }

    // namedStatementTail = "=" expression ";" | callSuffix ";" ;
    // Naredba koja počinje imenom je dodela ili poziv. Odlučuje sledeći token: '=' ili '('.
    private Ast.Stmt namedStatement() {
        Token name = consume(IDENT, "očekuje se ime");
        if (match(ASSIGN)) {
            Ast.Expr value = expression();
            consume(SEMICOLON, "očekuje se ';' posle dodele");
            return new Ast.Assign(name, value);
        }
        if (check(LPAREN)) {
            Ast.FunctionCall call = callSuffix(name);
            consume(SEMICOLON, "očekuje se ';' posle poziva funkcije");
            return new Ast.CallStatement(call);
        }
        throw error(peek(), "očekuje se '=' ili '(' posle imena '" + name.lexeme() + "'");
    }

    // printStmt = "print" "(" expression ")" ";" ;
    private Ast.Print printStmt() {
        consume(PRINT, "očekuje se 'print'");
        consume(LPAREN, "očekuje se '(' posle print");
        Ast.Expr value = expression();
        consume(RPAREN, "očekuje se ')' posle print izraza");
        consume(SEMICOLON, "očekuje se ';' posle print naredbe");
        return new Ast.Print(value);
    }

    // returnStmt = "return" expression ";" ;
    private Ast.Return returnStmt() {
        Token keyword = consume(RETURN, "očekuje se 'return'");
        Ast.Expr value = expression();
        consume(SEMICOLON, "očekuje se ';' posle return izraza");
        return new Ast.Return(keyword, value);
    }

    // ifStmt = "if" "(" expression ")" statement [ "else" statement ] ;
    // else se vezuje za najbliži if koji još nema else: match(ELSE) se poziva odmah posle then-grane.
    private Ast.If ifStmt() {
        Token keyword = consume(IF, "očekuje se 'if'");
        consume(LPAREN, "očekuje se '(' posle if");
        Ast.Expr condition = expression();
        consume(RPAREN, "očekuje se ')' posle if uslova");
        Ast.Stmt thenBranch = statement();
        Ast.Stmt elseBranch = match(ELSE) ? statement() : null;
        return new Ast.If(keyword, condition, thenBranch, elseBranch);
    }

    // whileStmt = "while" "(" expression ")" block ;
    private Ast.While whileStmt() {
        Token keyword = consume(WHILE, "očekuje se 'while'");
        consume(LPAREN, "očekuje se '(' posle while");
        Ast.Expr condition = expression();
        consume(RPAREN, "očekuje se ')' posle while uslova");
        return new Ast.While(keyword, condition, block());
    }

    // block = "{" { statement } "}" ;
    private Ast.Block block() {
        consume(LBRACE, "očekuje se '{' na početku bloka");
        List<Ast.Stmt> statements = new ArrayList<>();
        while (!check(RBRACE) && !check(EOF)) statements.add(statement());
        consume(RBRACE, "očekuje se '}' na kraju bloka");
        return new Ast.Block(statements);
    }

    // ---- izrazi: svaki nivo prioriteta je jedna metoda, niži prioritet je viši u pozivima ----

    // expression = equality ;
    private Ast.Expr expression() { return equality(); }

    // equality = comparison { ("==" | "!=") comparison } ;
    private Ast.Expr equality() {
        Ast.Expr expr = comparison();
        while (match(EQUAL_EQUAL, BANG_EQUAL)) {
            Token op = previous();
            expr = new Ast.Binary(expr, op, comparison());
        }
        return expr;
    }

    // comparison = term { ("<" | "<=" | ">" | ">=") term } ;
    private Ast.Expr comparison() {
        Ast.Expr expr = term();
        while (match(LESS, LESS_EQUAL, GREATER, GREATER_EQUAL)) {
            Token op = previous();
            expr = new Ast.Binary(expr, op, term());
        }
        return expr;
    }

    // term = factor { ("+" | "-") factor } ;
    private Ast.Expr term() {
        Ast.Expr expr = factor();
        while (match(PLUS, MINUS)) {
            Token op = previous();
            expr = new Ast.Binary(expr, op, factor());
        }
        return expr;
    }

    // factor = unary { ("*" | "/") unary } ;
    private Ast.Expr factor() {
        Ast.Expr expr = unary();
        while (match(STAR, SLASH)) {
            Token op = previous();
            expr = new Ast.Binary(expr, op, unary());
        }
        return expr;
    }

    // unary = ("-" | "!") unary | primary ;
    private Ast.Expr unary() {
        if (match(MINUS, BANG)) {
            Token op = previous();
            return new Ast.Unary(op, unary());
        }
        return primary();
    }

    // primary = NUMBER | STRING_LITERAL | "true" | "false" | IDENT [ callSuffix ] | "(" expression ")" ;
    private Ast.Expr primary() {
        if (match(NUMBER)) return new Ast.IntLiteral(Integer.parseInt(previous().lexeme()));
        if (match(STRING_LITERAL)) return new Ast.StringLiteral((String) previous().literal());
        if (match(TRUE)) return new Ast.BoolLiteral(true);
        if (match(FALSE)) return new Ast.BoolLiteral(false);
        if (match(IDENT)) {
            Token name = previous();
            return check(LPAREN) ? callSuffix(name) : new Ast.VarReference(name);
        }
        if (match(LPAREN)) {
            Ast.Expr expr = expression();
            consume(RPAREN, "očekuje se ')' posle izraza");
            return expr;
        }
        throw error(peek(), "očekuje se izraz");
    }

    // callSuffix = "(" [ expression { "," expression } ] ")" ;   (ime je već pročitano)
    private Ast.FunctionCall callSuffix(Token name) {
        consume(LPAREN, "očekuje se '(' posle imena funkcije");
        List<Ast.Expr> arguments = new ArrayList<>();
        if (!check(RPAREN)) {
            do { arguments.add(expression()); } while (match(COMMA));
        }
        consume(RPAREN, "očekuje se ')' posle argumenata");
        return new Ast.FunctionCall(name, arguments);
    }

    // ---- pomoćne metode ----

    private boolean match(Token.Kind... kinds) {
        for (Token.Kind kind : kinds) {
            if (check(kind)) { current++; return true; }
        }
        return false;
    }

    private Token consume(Token.Kind kind, String message) {
        if (check(kind)) return tokens.get(current++);
        throw error(peek(), message);
    }

    private Token advance() { return tokens.get(current++); }
    private boolean check(Token.Kind kind) { return peek().kind() == kind; }
    private Token peek() { return tokens.get(current); }
    private Token previous() { return tokens.get(current - 1); }

    private ParseException error(Token token, String message) {
        String near = token.kind() == EOF ? "kraj datoteke" : "'" + token.lexeme() + "'";
        return new ParseException(new Diagnostic(Phase.SYNTAX, token.line(), token.column(),
                token.offset(), token.lexeme().length(), "kod " + near + ": " + message));
    }
}
