package raf.pp.minic.analysis;

import raf.pp.minic.Diagnostic;
import raf.pp.minic.Diagnostic.Phase;
import raf.pp.minic.lexer.Token;

/** Semantička greška. Analiza staje na prvoj grešci (kao parser). */
public final class SemanticException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final transient Diagnostic diagnostic;

    public SemanticException(Diagnostic diagnostic) {
        super(diagnostic.toString());
        this.diagnostic = diagnostic;
    }

    /** Greška na mestu datog tokena, u istom obliku poruke kao sintaksna greška. */
    public static SemanticException at(Token token, String message) {
        return new SemanticException(new Diagnostic(Phase.SEMANTIC, token.line(), token.column(),
                token.offset(), token.lexeme().length(), "kod '" + token.lexeme() + "': " + message));
    }

    public Diagnostic diagnostic() { return diagnostic; }
}
