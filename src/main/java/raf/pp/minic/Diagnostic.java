package raf.pp.minic;

/** Jedna greška (leksička, sintaksna ili semantička) sa tačnom pozicijom u izvornom kodu. */
public record Diagnostic(Phase phase, int line, int column, int offset, int length, String message) {

    public enum Phase {
        LEXICAL("Leksička greška"),
        SYNTAX("Sintaksna greška"),
        SEMANTIC("Semantička greška");

        private final String title;
        Phase(String title) { this.title = title; }
        public String title() { return title; }
    }

    @Override public String toString() {
        return phase.title() + " " + line + ":" + column + " - " + message;
    }
}
