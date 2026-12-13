# MiniC: leksička, sintaksna i semantička analiza (JavaFX)

Jedan projekat koji sadrži prva tri koraka prevodioca za MiniC: **lexer** (tekst -> tokeni),
**parser** (tokeni -> AST) i **semantičku analizu** (imena, potpisi funkcija, tipovi), sa prozorom
u kome se sva tri koraka vide uživo.

## Pokretanje

**IntelliJ:** `File -> Open` pa izaberi `pom.xml` (Open as Project). Sačekaj da Maven preuzme
biblioteke, pa pokreni konfiguraciju **MiniC** (ili zeleni trougao pored `main` u `raf/pp/Main.java`).
Radi sa JDK 21 ili novijim (kod se prevodi sa `release 21`).

**Maven:** `mvn javafx:run` (prozor), `mvn test` (testovi).

**Konzola (bez prozora):** u Program arguments upiši putanju do `.mc` fajla, npr. `primer.mc`
(ispisuje tabelu tokena, greške, AST i izveštaj semantičke analize).

## Šta radi prozor

* Levo je editor. Boji ključne reči, brojeve, stringove i komentare, a greške podvlači crveno.
* Analiza se pokreće sama pri svakoj izmeni teksta.
* Tabovi **Tokeni** (TYPE, LEXEME, LITERAL, LINE:COLUMNS), **AST** (stablo), **Semantika**
  (izveštaj semantičke analize) i **Gramatika**. Klik na token označava ga u kodu.
* Dole je lista grešaka. Klik na grešku odvodi na mesto u kodu.
* Statusna traka pokazuje da li je prošla leksička, sintaksna i semantička analiza.
* Padajuća lista **Primer** ima 48 primera: 12 ispravnih, 10 leksičkih, 10 sintaksnih i
  16 semantičkih grešaka.

## Struktura

| Fajl | Uloga |
|---|---|
| `minic/lexer/Token.java` | token: vrsta, lexeme, literal, linija, kolona, offset |
| `minic/lexer/Lexer.java` | leksička analiza; prijavljuje sve leksičke greške, ne staje na prvoj |
| `minic/parser/Parser.java` | sintaksna analiza, rekurzivni spust, jedna metoda po pravilu |
| `minic/parser/Ast.java` | čvorovi stabla + pretvaranje u stablo za prikaz |
| `minic/analysis/NameResolver.java` | semantika, 1. prolaz: imena i opsezi |
| `minic/analysis/FunctionResolver.java` | semantika, 2. prolaz: tabela potpisa funkcija i `int main()` |
| `minic/analysis/TypeResolver.java` | semantika, 3. prolaz: tipovi, izbor preopterećene funkcije, `return` |
| `minic/analysis/SemanticException.java` | semantička greška (staje se na prvoj) |
| `minic/MiniC.java` | spaja sve faze: `MiniC.analyze(tekst)` |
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
8. **Semantička analiza** se pokreće samo ako je sintaksa prošla i ima tri prolaza kroz stablo
   (kao na vežbama). Staje na **prvoj semantičkoj grešci**.
   * **Imena i opsezi:** stek opsega (mapa po bloku). Blok, telo `while`-a i grana `if`/`else`
     otvaraju novi opseg; parametri i telo funkcije dele opseg. Senčenje je dozvoljeno, a nova
     promenljiva je vidljiva tek posle svog inicijalizatora (`int x = x + 3;` koristi spoljašnji `x`).
   * **Potpisi funkcija:** potpis je ime + tipovi parametara (`f#IB`), pa je preopterećenje moguće,
     a povratni tip ne razlikuje funkcije. Tabela se pravi pre obilaska tela, pa radi poziv funkcije
     definisane kasnije. Mora postojati `int main()`.
   * **Tipovi:** bez implicitnih konverzija. Aritmetika nad `int`, poređenja daju `bool`, uslov u
     `if`/`while` je `bool`, stringovi se ne porede. Poziv bira funkciju po tačnim tipovima
     argumenata. Sve putanje moraju da vrate vrednost (`while` se ne računa).
   * Rezultat (promenljiva za svaku upotrebu imena, tabela potpisa, tip svakog izraza, izabrana
     funkcija za svaki poziv) čuva se u tabelama pored stabla, za sledeće faze prevodioca.

## Poznata ograničenja

* `-2147483648` je leksička greška: lexer prvo vidi `-` pa broj `2147483648` koji ne staje u `int`.
* Jedna sintaksna greška se prijavljuje odjednom (nema oporavka od grešaka). Isto važi za semantičku.
* Jedna nezatvorena navodnica može da izazove i drugu grešku u sledećem redu (kraj prvog stringa
  se čita kao početak novog).

## Napomena o korišćenju AI alata

Prema specifikaciji projekta, AI alati se navode u odeljku 10 rada.
