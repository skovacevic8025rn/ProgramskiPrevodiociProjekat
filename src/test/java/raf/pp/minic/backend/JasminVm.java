package raf.pp.minic.backend;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimalni "JVM" za podskup Jasmin instrukcija koje generator emituje (samo za testove).
 * Pravi Jasmin asembler nije dostupan u testovima, pa ova klasa radi dvoje:
 *  1. verify(): statička provera kao kod verifikatora (dubina i tipovi steka, labele,
 *     lokalni slotovi, deklarisani .limit stack/locals, pad sa kraja metode),
 *  2. run(): izvršavanje instrukcija, uključujući pozive metoda i System.exit.
 */
final class JasminVm {

    record Insn(String op, String arg, String text) {}

    static final class Method {
        String key;
        int maxStack = -1;
        int maxLocals = -1;
        final List<Insn> code = new ArrayList<>();
        final Map<String, Integer> labels = new HashMap<>();
        int observedMaxStack;
    }

    private final Map<String, Method> methods = new HashMap<>();
    private final Consumer<String> out;
    private Integer exitCode;

    private static final class Exit extends RuntimeException {
        Exit() { super(null, null, false, false); }
    }

    JasminVm(String jasmin, Consumer<String> out) {
        this.out = out;
        parse(jasmin);
    }

    // ------------------------------------------------------------------ parsiranje

    private void parse(String text) {
        Method current = null;
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith(";")) continue;
            if (line.startsWith(".method")) {
                current = new Method();
                String[] parts = line.split("\\s+");
                current.key = parts[parts.length - 1];
                methods.put(current.key, current);
            } else if (line.startsWith(".end method")) {
                current = null;
            } else if (line.startsWith(".limit stack")) {
                current.maxStack = Integer.parseInt(line.split("\\s+")[2]);
            } else if (line.startsWith(".limit locals")) {
                current.maxLocals = Integer.parseInt(line.split("\\s+")[2]);
            } else if (line.startsWith(".")) {
                // .class, .super
            } else if (line.endsWith(":") && !line.contains(" ")) {
                if (current.labels.put(line.substring(0, line.length() - 1), current.code.size()) != null) {
                    throw new IllegalStateException("labela definisana dvaput: " + line);
                }
            } else {
                if (current == null) throw new IllegalStateException("instrukcija van metode: " + line);
                int space = line.indexOf(' ');
                String op = space < 0 ? line : line.substring(0, space);
                String arg = space < 0 ? "" : line.substring(space + 1).strip();
                current.code.add(new Insn(op, arg, line));
            }
        }
    }

    // ------------------------------------------------------------------ verifikacija

    /** Proverava sve metode; baca IllegalStateException sa opisom prve greške. */
    void verify() {
        for (Method m : methods.values()) verify(m);
    }

    int observedMaxStack(String key) { return methods.get(key).observedMaxStack; }

    int declaredMaxStack(String key) { return methods.get(key).maxStack; }

    private static List<Character> argTypes(String descriptor) {
        List<Character> types = new ArrayList<>();
        String args = descriptor.substring(descriptor.indexOf('(') + 1, descriptor.indexOf(')'));
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c == 'L') { types.add('A'); i = args.indexOf(';', i); }
            else if (c == '[') { types.add('A'); i++; if (args.charAt(i) == 'L') i = args.indexOf(';', i); }
            else types.add('I'); // I, Z
        }
        return types;
    }

    private static char returnType(String descriptor) {
        String r = descriptor.substring(descriptor.indexOf(')') + 1);
        return r.equals("V") ? 'V' : r.startsWith("L") || r.startsWith("[") ? 'A' : 'I';
    }

    /** Deo posle poslednjeg razmaka: "Klasa/ime(args)ret" -> "ime(args)ret". */
    private static String invokeTarget(String arg) {
        String target = arg.split("\\s+")[0];
        return target.substring(target.lastIndexOf('/', target.indexOf('(')) + 1);
    }

    private record State(List<Character> stack, char[] locals) {
        State copy() { return new State(new ArrayList<>(stack), locals.clone()); }
    }

    private void verify(Method m) {
        if (m.maxStack < 0 || m.maxLocals < 0) throw new IllegalStateException(m.key + ": nedostaje .limit");
        State[] states = new State[m.code.size()];
        char[] locals = new char[m.maxLocals];
        if (m.key.startsWith("<init>") || m.key.startsWith("main([")) {
            if (m.maxLocals < 1) throw new IllegalStateException(m.key + ": premalo lokalnih");
            locals[0] = 'A';
        } else {
            List<Character> params = argTypes(m.key);
            if (params.size() > m.maxLocals) throw new IllegalStateException(m.key + ": parametri ne staju u locals");
            for (int i = 0; i < params.size(); i++) locals[i] = params.get(i);
        }
        Deque<Integer> work = new ArrayDeque<>();
        merge(m, states, 0, new State(new ArrayList<>(), locals), work);
        while (!work.isEmpty()) {
            int pc = work.pop();
            State s = states[pc].copy();
            Insn insn = m.code.get(pc);
            List<Integer> next = step(m, insn, s, pc);
            m.observedMaxStack = Math.max(m.observedMaxStack, s.stack().size());
            for (int target : next) merge(m, states, target, s, work);
        }
    }

    private void merge(Method m, State[] states, int pc, State incoming, Deque<Integer> work) {
        if (pc >= m.code.size()) throw new IllegalStateException(m.key + ": pad sa kraja metode");
        if (states[pc] == null) {
            states[pc] = incoming.copy();
            work.push(pc);
            return;
        }
        State existing = states[pc];
        if (!existing.stack().equals(incoming.stack())) {
            throw new IllegalStateException(m.key + ": različit stek na spoju kod '" + m.code.get(pc).text()
                    + "': " + existing.stack() + " vs " + incoming.stack());
        }
        boolean changed = false;
        for (int i = 0; i < existing.locals().length; i++) {
            if (existing.locals()[i] != incoming.locals()[i] && existing.locals()[i] != 0) {
                existing.locals()[i] = 0;
                changed = true;
            }
        }
        if (changed) work.push(pc);
    }

    private static char pop(Method m, State s, char expected, Insn insn) {
        if (s.stack().isEmpty()) throw new IllegalStateException(m.key + ": prazan stek na '" + insn.text() + "'");
        char top = s.stack().removeLast();
        if (top != expected) throw new IllegalStateException(m.key + ": tip " + top + " umesto " + expected + " na '" + insn.text() + "'");
        return top;
    }

    private static void push(Method m, State s, char type, Insn insn) {
        s.stack().add(type);
        if (s.stack().size() > m.maxStack) {
            throw new IllegalStateException(m.key + ": prekoračen .limit stack " + m.maxStack + " na '" + insn.text() + "'");
        }
    }

    /** Primenjuje instrukciju na apstraktno stanje; vraća indekse sledećih instrukcija. */
    private List<Integer> step(Method m, Insn insn, State s, int pc) {
        String op = insn.op();
        List<Integer> fall = List.of(pc + 1);
        switch (op) {
            case "iconst_m1", "iconst_0", "iconst_1", "iconst_2", "iconst_3", "iconst_4", "iconst_5",
                 "bipush", "sipush" -> push(m, s, 'I', insn);
            case "ldc" -> push(m, s, insn.arg().startsWith("\"") ? 'A' : 'I', insn);
            case "iload", "aload" -> {
                int slot = Integer.parseInt(insn.arg());
                char type = op.equals("iload") ? 'I' : 'A';
                if (slot >= m.maxLocals) throw new IllegalStateException(m.key + ": slot " + slot + " >= .limit locals");
                if (s.locals()[slot] != type) {
                    throw new IllegalStateException(m.key + ": slot " + slot + " nije inicijalizovan kao " + type + " na '" + insn.text() + "'");
                }
                push(m, s, type, insn);
            }
            case "istore", "astore" -> {
                int slot = Integer.parseInt(insn.arg());
                char type = op.equals("istore") ? 'I' : 'A';
                if (slot >= m.maxLocals) throw new IllegalStateException(m.key + ": slot " + slot + " >= .limit locals");
                pop(m, s, type, insn);
                s.locals()[slot] = type;
            }
            case "pop" -> { if (s.stack().isEmpty()) throw new IllegalStateException(m.key + ": pop na praznom steku"); s.stack().removeLast(); }
            case "iadd", "isub", "imul", "idiv", "ixor" -> { pop(m, s, 'I', insn); pop(m, s, 'I', insn); push(m, s, 'I', insn); }
            case "ineg" -> { pop(m, s, 'I', insn); push(m, s, 'I', insn); }
            case "if_icmpeq", "if_icmpne", "if_icmplt", "if_icmple", "if_icmpgt", "if_icmpge" -> {
                pop(m, s, 'I', insn); pop(m, s, 'I', insn);
                return List.of(pc + 1, target(m, insn.arg()));
            }
            case "ifeq" -> { pop(m, s, 'I', insn); return List.of(pc + 1, target(m, insn.arg())); }
            case "goto" -> { return List.of(target(m, insn.arg())); }
            case "getstatic", "aload_0" -> {
                if (op.equals("aload_0") && s.locals()[0] != 'A') throw new IllegalStateException(m.key + ": aload_0 bez this");
                push(m, s, 'A', insn);
            }
            case "invokestatic", "invokevirtual", "invokespecial" -> {
                String descriptor = invokeTarget(insn.arg());
                List<Character> args = argTypes(descriptor);
                for (int i = args.size() - 1; i >= 0; i--) pop(m, s, args.get(i), insn);
                if (!op.equals("invokestatic")) pop(m, s, 'A', insn);
                char ret = returnType(descriptor);
                if (ret != 'V') push(m, s, ret, insn);
                if (op.equals("invokestatic") && !insn.arg().startsWith("java/") && !methods.containsKey(descriptor)) {
                    throw new IllegalStateException(m.key + ": poziva nepostojeću metodu " + descriptor);
                }
            }
            case "ireturn" -> { pop(m, s, 'I', insn); return List.of(); }
            case "return" -> { return List.of(); }
            default -> throw new IllegalStateException("nepoznata instrukcija: " + insn.text());
        }
        return fall;
    }

    private static int target(Method m, String label) {
        Integer index = m.labels.get(label);
        if (index == null) throw new IllegalStateException(m.key + ": nepoznata labela " + label);
        return index;
    }

    // ------------------------------------------------------------------ izvršavanje

    /** Pokreće main(String[]); vraća izlazni kod (System.exit) ili 0 ako se metoda završi normalno. */
    int runMain() {
        try {
            execute(methods.get("main([Ljava/lang/String;)V"), new Object[]{"args"});
        } catch (Exit ignored) {
            // System.exit
        }
        return exitCode == null ? 0 : exitCode;
    }

    private static final Pattern UNICODE = Pattern.compile("\\\\u([0-9a-fA-F]{4})");

    private static String unescape(String quoted) {
        String body = quoted.substring(1, quoted.length() - 1);
        Matcher m = UNICODE.matcher(body);
        StringBuilder result = new StringBuilder();
        while (m.find()) m.appendReplacement(result, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        m.appendTail(result);
        return result.toString();
    }

    private Object execute(Method m, Object[] args) {
        Object[] locals = new Object[m.maxLocals];
        System.arraycopy(args, 0, locals, 0, args.length);
        Deque<Object> stack = new ArrayDeque<>();
        int pc = 0;
        while (true) {
            Insn insn = m.code.get(pc++);
            String op = insn.op();
            switch (op) {
                case "iconst_m1" -> stack.push(-1);
                case "iconst_0", "iconst_1", "iconst_2", "iconst_3", "iconst_4", "iconst_5" -> stack.push(op.charAt(7) - '0');
                case "bipush", "sipush" -> stack.push(Integer.parseInt(insn.arg()));
                case "ldc" -> stack.push(insn.arg().startsWith("\"") ? unescape(insn.arg()) : (Object) Integer.parseInt(insn.arg()));
                case "iload", "aload" -> stack.push(locals[Integer.parseInt(insn.arg())]);
                case "istore", "astore" -> locals[Integer.parseInt(insn.arg())] = stack.pop();
                case "pop" -> stack.pop();
                case "iadd" -> { int b = (Integer) stack.pop(); int a = (Integer) stack.pop(); stack.push(a + b); }
                case "isub" -> { int b = (Integer) stack.pop(); int a = (Integer) stack.pop(); stack.push(a - b); }
                case "imul" -> { int b = (Integer) stack.pop(); int a = (Integer) stack.pop(); stack.push(a * b); }
                case "idiv" -> { int b = (Integer) stack.pop(); int a = (Integer) stack.pop(); stack.push(a / b); }
                case "ixor" -> { int b = (Integer) stack.pop(); int a = (Integer) stack.pop(); stack.push(a ^ b); }
                case "ineg" -> stack.push(-(Integer) stack.pop());
                case "if_icmpeq", "if_icmpne", "if_icmplt", "if_icmple", "if_icmpgt", "if_icmpge" -> {
                    int b = (Integer) stack.pop();
                    int a = (Integer) stack.pop();
                    boolean jump = switch (op) {
                        case "if_icmpeq" -> a == b;
                        case "if_icmpne" -> a != b;
                        case "if_icmplt" -> a < b;
                        case "if_icmple" -> a <= b;
                        case "if_icmpgt" -> a > b;
                        default -> a >= b;
                    };
                    if (jump) pc = m.labels.get(insn.arg());
                }
                case "ifeq" -> { if ((Integer) stack.pop() == 0) pc = m.labels.get(insn.arg()); }
                case "goto" -> pc = m.labels.get(insn.arg());
                case "getstatic" -> stack.push("PrintStream");
                case "aload_0" -> stack.push(locals[0]);
                case "invokestatic", "invokevirtual" -> invoke(insn, stack);
                case "ireturn" -> { return stack.pop(); }
                case "return" -> { return null; }
                default -> throw new IllegalStateException("nepoznata instrukcija: " + insn.text());
            }
        }
    }

    private void invoke(Insn insn, Deque<Object> stack) {
        String target = insn.arg().split("\\s+")[0];
        switch (target) {
            case "java/io/PrintStream/println(I)V", "java/io/PrintStream/println(Ljava/lang/String;)V" -> {
                Object value = stack.pop();
                stack.pop();
                out.accept(String.valueOf(value));
            }
            case "java/lang/String/valueOf(Z)Ljava/lang/String;" -> stack.push(String.valueOf((Integer) stack.pop() != 0));
            case "java/lang/System/exit(I)V" -> { exitCode = (Integer) stack.pop(); throw new Exit(); }
            default -> {
                String key = invokeTarget(insn.arg());
                Method callee = methods.get(key);
                int count = argTypes(key).size();
                Object[] args = new Object[count];
                for (int i = count - 1; i >= 0; i--) args[i] = stack.pop();
                Object result = execute(callee, args);
                if (returnType(key) != 'V') stack.push(result);
            }
        }
    }

    @Override public String toString() { return "JasminVm" + Arrays.toString(methods.keySet().toArray()); }
}
