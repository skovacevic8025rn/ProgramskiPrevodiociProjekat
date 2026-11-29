package raf.pp.minic.parser;

import raf.pp.minic.Diagnostic;

/** Sintaksna greška. Parser staje na prvoj grešci. */
public final class ParseException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final transient Diagnostic diagnostic;

    public ParseException(Diagnostic diagnostic) {
        super(diagnostic.toString());
        this.diagnostic = diagnostic;
    }

    public Diagnostic diagnostic() { return diagnostic; }
}
