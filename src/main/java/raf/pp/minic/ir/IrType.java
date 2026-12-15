package raf.pp.minic.ir;

import raf.pp.minic.lexer.Token;

/** Tipovi međujezika. bool se na JVM-u predstavlja kao int (0/1), ali ostaje poseban tip u IR-u. */
public enum IrType {
    INT("int", "I"),
    BOOL("bool", "Z"),
    STRING("string", "Ljava/lang/String;");

    private final String text;
    private final String descriptor;

    IrType(String text, String descriptor) {
        this.text = text;
        this.descriptor = descriptor;
    }

    /** JVM deskriptor tipa (koristi se u potpisima metoda). */
    public String descriptor() { return descriptor; }

    public boolean isReference() { return this == STRING; }

    public static IrType of(Token.Kind kind) {
        return switch (kind) {
            case INT -> INT;
            case BOOL -> BOOL;
            case STRING -> STRING;
            default -> throw new IllegalArgumentException("Nije tip: " + kind);
        };
    }

    @Override public String toString() { return text; }
}
