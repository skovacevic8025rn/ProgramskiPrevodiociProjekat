package raf.pp;

import javafx.application.Application;
import raf.pp.minic.ui.MiniCApp;

/*
 * Pokretanje:
 *   bez argumenata  -> otvara prozor
 *   Main fajl.mc    -> ispisuje tokene i AST u konzoli
 *   Main fajl.mc --ir  -> dodatno ispisuje međujezik (troadresni kod)
 *   Main fajl.mc --jasmin -> dodatno ispisuje Jasmin asemblerski kod
 *   Main fajl.mc --out MiniCProgram.j -> upisuje Jasmin kod u fajl
 * (Main ne nasleđuje Application, zato radi i kada se JavaFX nalazi na classpath-u.)
 */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            Application.launch(MiniCApp.class);
            return;
        }
        System.exit(Cli.run(args[0], java.util.Arrays.asList(args).subList(1, args.length)));
    }
}
