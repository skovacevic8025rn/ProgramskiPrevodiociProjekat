# MiniC: leksička i sintaksna analiza (JavaFX)

Jedan projekat koji sadrži prva dva koraka prevodioca za MiniC: **lexer** (tekst -> tokeni) i
**parser** (tokeni -> AST), sa prozorom u kome se oba koraka vide uživo.

## Pokretanje

**IntelliJ:** `File -> Open` pa izaberi `pom.xml` (Open as Project). Sačekaj da Maven preuzme
biblioteke, pa pokreni konfiguraciju **MiniC** (ili zeleni trougao pored `main` u `raf/pp/Main.java`).
Radi sa JDK 21 ili novijim (kod se prevodi sa `release 21`).

**Maven:** `mvn javafx:run` (prozor), `mvn test` (testovi).

**Konzola (bez prozora):** u Program arguments upiši putanju do `.mc` fajla, npr. `primer.mc`
(ispisuje tabelu tokena, greške i AST).

## Šta radi prozor

* Levo je editor. Boji ključne reči, brojeve, stringove i komentare, a greške podvlači crveno.
* Analiza se pokreće sama pri svakoj izmeni teksta.
* Tabovi **Tokeni** (TYPE, LEXEME, LITERAL, LINE:COLUMNS), **AST** (stablo) i **Gramatika**.
  Klik na token označava ga u kodu.
* Dole je lista grešaka. Klik na grešku odvodi na mesto u kodu.
* Statusna traka pokazuje da li je prošla leksička i sintaksna analiza.
* Padajuća lista **Primer** ima 32 primera: 12 ispravnih, 10 leksičkih i 10 sintaksnih grešaka.

## Struktura

| Fajl | Uloga |
|---|---|
| `minic/lexer/Token.java` | token: vrsta, lexeme, literal, linija, kolona, offset |
| `minic/lexer/Lexer.java` | leksička analiza; prijavljuje sve leksičke greške, ne staje na prvoj |
| `minic/parser/Parser.java` | sintaksna analiza, rekurzivni spust, jedna metoda po pravilu |
| `minic/parser/Ast.java` | čvorovi stabla + pretvaranje u stablo za prikaz |
| `minic/MiniC.java` | spaja lexer i parser: `MiniC.analyze(tekst)` |
| `minic/Diagnostic.java` | jedna greška: vrsta, pozicija, poruka |
| `minic/ui/MiniCApp.java` | JavaFX prozor |
| `Main.java`, `Cli.java` | pokretanje (prozor ili konzola) |
| `resources/examples/` | primeri programa, spisak je u `index.txt` |
| `resources/gramatika.txt` | EBNF gramatika koju parser implementira |

## Kako ovo radi (za odbranu)

1. **Lexer** ide znak po znak i odlučuje šta počinje: razmak, komentar `//`, broj, reč, string ili
   simbol. Reč se prvo pročita cela pa se traži u mapi ključnih reči. Ako je nema, to je identifikator.
   `==`, `!=`, `<=`, `>=` se prepoznaju tako što se pogleda sledeći znak (`match`).
2. **Literal** je već pretvorena vrednost tokena (`5` -> broj 5, `"Zdravo"` -> tekst bez navodnika),
   da parser ne mora ponovo da je izvlači iz teksta.
3. Lexer **ne baca izuzetak** na prvoj grešci. Prijavi je, preskoči pogrešan znak i nastavi, pa se
   sve leksičke greške vide odjednom. Ako ih ima, parser se ne pokreće.
4. **Parser** ima po jednu metodu za svako pravilo gramatike. Prioritet operatora dolazi iz redosleda
   metoda: `equality -> comparison -> term -> factor -> unary -> primary`. Što je operator dublje,
   to vezuje jače (`*` jače od `+`).
5. **LL(1) faktorisanje:** naredba koja počinje imenom može biti dodela (`x = 5;`) ili poziv
   (`f(5);`). Parser pročita ime pa na osnovu sledećeg tokena (`=` ili `(`) odluči. Isto važi za
   `IDENT [ callSuffix ]` u izrazima.
6. **Dangling else:** posle `then` grane parser odmah proverava `else`, pa se `else` vezuje za
   najbliži `if`.
7. Parser staje na **prvoj sintaksnoj grešci** i prijavljuje token na kome je stao i šta je očekivao.

## Poznata ograničenja

* `-2147483648` je leksička greška: lexer prvo vidi `-` pa broj `2147483648` koji ne staje u `int`.
* Jedna sintaksna greška se prijavljuje odjednom (nema oporavka od grešaka).
* Jedna nezatvorena navodnica može da izazove i drugu grešku u sledećem redu (kraj prvog stringa
  se čita kao početak novog).
* Nema semantičke analize (tipovi, opsezi, preopterećenje). To je sledeća faza.

## Napomena o korišćenju AI alata

Prema specifikaciji projekta, AI alati se navode u odeljku 10 rada.
