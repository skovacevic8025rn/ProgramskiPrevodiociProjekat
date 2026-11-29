package raf.pp;

import javafx.application.Application;
import raf.pp.minic.ui.MiniCApp;

/**
 * Pokretanje:
 *   bez argumenata  -> otvara prozor
 *   Main fajl.mc    -> ispisuje tokene i AST u konzoli
 * (Main ne nasleđuje Application, zato radi i kada se JavaFX nalazi na classpath-u.)
 */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            Application.launch(MiniCApp.class);
            return;
        }
        System.exit(Cli.run(args[0]));
    }
}
