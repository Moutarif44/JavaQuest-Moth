import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ============================================================
 *  CODE QUEST  -  The Ultimate Java Challenge
 * ============================================================
 *  A modern, animated Java quiz game built with pure Java (Swing + Java2D).
 *  No images, no libraries: everything is drawn with code.
 *
 *  - 3 levels : BEGINNER, INTERMEDIATE, MODERATE (23 questions each, incl. code-output puzzles)
 *  - Lives, countdown timer, score, speed bonus and streak bonus
 *  - Wrong answer? You see the correct answer and WHY (2-3 lines) before moving on
 *  - Code-snippet questions ("What does this code print?") with syntax colours
 *  - 12 achievements with pop-up banners, saved between games
 *  - REVIEW screen after every game: all your mistakes with explanations
 *  - Animated background, particles, screen shake, glow effects
 *  - WIN screen : trophy, rotating rays, confetti, fireworks, star rating
 *  - LOSE screen: broken heart, glitch "GAME OVER", red rain
 *  - Built-in sound effects (generated with javax.sound, no files needed)
 *
 *  HOW TO RUN (VS Code):
 *    1. Save this file as  CodeQuest.java   (name must match the class)
 *    2. Press the "Run" button above main(), or in terminal:
 *           javac CodeQuest.java
 *           java CodeQuest
 *
 *  CONTROLS:
 *    Mouse click, or keys 1-4 / A-D to answer, BACK button or ESC = menu, M = sound on/off
 *    P = pause   5 / 6 / 7 = lifelines (50/50, skip, +10s)   N = change name   L = leaderboard
 *    A = achievements (menu)   R = review your mistakes (after a game; LEFT / RIGHT = next / previous)
 *    After a WRONG answer the game shows the correct answer and a short explanation.
 *    Click anywhere, or press SPACE / ENTER, to continue.
 *
 *  SAVED FILES (created next to the game, in the folder you run it from):
 *    codequest_scores.txt       player name + best score for each level
 *    codequest_leaderboard.txt  top 5 scores (with names) for each level
 *    codequest_achievements.txt unlocked achievements
 */
public class CodeQuest extends JPanel implements ActionListener, MouseListener, MouseMotionListener, KeyListener {

    // =====================================================================
    //  CONSTANTS
    // =====================================================================
    static final int W = 1000, H = 680;

    enum State { NAME, MENU, LEADERBOARD, ACHIEVEMENTS, REVIEW, PLAYING, FEEDBACK, WIN, LOSE }

    static final String[] LEVEL_NAMES = {"BEGINNER", "INTERMEDIATE", "MODERATE"};
    static final String[] LEVEL_TAGS = {"Java Basics", "OOP & Collections", "Deep Java Knowledge"};
    static final String[] LEVEL_ICONS = {"</>", "{ }", "<T>"};
    static final Color[] LEVEL_COLORS = {new Color(46, 213, 115), new Color(0, 190, 255), new Color(255, 85, 200)};
    static final int[] LEVEL_LIVES = {5, 4, 3};
    static final int[] LEVEL_TIME = {25, 20, 15};
    static final Color GOLD = new Color(255, 205, 60);

    static final String[] SNIPPETS = {"{ }", "</>", "int x;", "class", "void", "new", "public", "static", "if()",
            "for", "[ ]", "=>", "++", "null", "@Override", "import", "try", "String", "return", "while"};

    static final String UI_FONT = pickFont(new String[]{"Segoe UI", "Helvetica Neue", "Arial"}, "SansSerif");
    static final String CODE_FONT = pickFont(new String[]{"JetBrains Mono", "Consolas", "Menlo", "Courier New"}, "Monospaced");

    static String pickFont(String[] wanted, String fallback) {
        String[] have = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String w : wanted) {
            for (String h : have) {
                if (h.equalsIgnoreCase(w)) return h;
            }
        }
        return fallback;
    }

    static Font ui(int style, int size) { return new Font(UI_FONT, style, size); }
    static Font code(int style, int size) { return new Font(CODE_FONT, style, size); }

    // =====================================================================
    //  SMALL DATA CLASSES
    // =====================================================================
    static class Question {
        final String text;
        final String[] opts; // opts[0] is ALWAYS the correct answer (shuffled when shown)
        final String why;    // short explanation shown after a wrong answer
        final String code;   // optional code snippet shown under the question (null = none)

        Question(String text, String correct, String w1, String w2, String w3, String why, String code) {
            this.text = text;
            this.opts = new String[]{correct, w1, w2, w3};
            this.why = why;
            this.code = code;
        }
    }

    /** one line of the leaderboard */
    static class Entry {
        final String name;
        final int score;

        Entry(String name, int score) {
            this.name = name;
            this.score = score;
        }
    }

    static class Particle {
        double x, y, vx, vy, g, life, max, size, rot, vr;
        Color c;
        int kind; // 0 = spark, 1 = confetti, 2 = rain
    }

    static class FloatText {
        String text;
        double x, y, life;
        Color color;
        int size;
    }

    static Question q(String text, String correct, String w1, String w2, String w3, String why) {
        return new Question(text, correct, w1, w2, w3, why, null);
    }

    /** a question that shows a code snippet (lines separated by \n) */
    static Question qc(String code, String text, String correct, String w1, String w2, String w3, String why) {
        return new Question(text, correct, w1, w2, w3, why, code);
    }

    static final List<String> KEYWORDS = Arrays.asList("int", "double", "boolean", "char", "long", "float", "byte",
            "short", "void", "new", "for", "while", "do", "if", "else", "return", "try", "catch", "finally", "class",
            "public", "private", "static", "final", "null", "true", "false", "break", "continue", "throw", "this");
    static final Pattern TOKEN = Pattern.compile("\"[^\"]*\"|//.*|\\w+|.");

    // =====================================================================
    //  QUESTION BANK  (20 per level)
    // =====================================================================
    static Question[] beginner() {
        return new Question[]{
                q("Which keyword is used to create a new object in Java?", "new", "create", "make", "build", "The new keyword allocates memory for an object and calls its constructor. Words like create, make or build are not Java keywords, so they cannot be used for this."),
                q("What is the entry point of every Java application?", "main()", "start()", "run()", "init()", "The JVM starts every program at public static void main(String[] args). start(), run() and init() are ordinary method names that the JVM never calls first."),
                q("Which data type is used to store whole numbers?", "int", "String", "boolean", "double", "int stores whole numbers. String holds text, boolean holds true or false, and double holds decimal numbers, so none of them is meant for plain whole numbers."),
                q("Which file extension does compiled Java bytecode use?", ".class", ".java", ".exe", ".js", "The compiler (javac) turns .java source files into .class bytecode files that the JVM runs. .java is the source, .exe is a Windows program and .js is JavaScript."),
                q("Which symbol is used to end a statement in Java?", ";", ":", ".", ",", "Every Java statement ends with a semicolon. A colon is used in switch labels and the ternary operator, a dot accesses members, and a comma only separates items."),
                q("Which one is a single-line comment in Java?", "// comment", "# comment", "-- comment", "<!-- comment -->", "Java uses // for a single-line comment. # belongs to Python, -- to SQL and <!-- --> to HTML, and none of them are valid comments in Java."),
                q("How many bits does an int occupy in Java?", "32 bits", "16 bits", "64 bits", "8 bits", "In Java an int is always 32 bits (4 bytes) on every platform. 16 bits is a short, 64 bits is a long and 8 bits is a byte."),
                q("Which package must you import to use the Scanner class?", "java.util", "java.lang", "java.awt", "java.net", "Scanner lives in java.util, so you write import java.util.Scanner. java.lang is imported automatically and has no Scanner; java.awt is for GUIs and java.net for networking."),
                q("Which keyword makes a variable constant (value cannot change)?", "final", "static", "const", "fixed", "A final variable can be assigned only once, which makes it a constant. static only means shared by the class, and const and fixed cannot be used as Java modifiers."),
                q("Which loop is guaranteed to run at least once?", "do-while", "for", "while", "for-each", "A do-while checks its condition after running the body, so it always runs at least once. for, while and for-each check first and may never run at all."),
                q("What is the default value of a boolean instance variable?", "false", "true", "null", "0", "Instance boolean variables default to false. null is only for object references, 0 is the default for numeric types, and true is never a default value."),
                q("Which type is used to store text in Java?", "String", "char", "int", "Text", "String is the class used for text. char holds only a single character, int holds numbers, and there is no type called Text in Java."),
                q("Which statement prints a line of text to the console?", "System.out.println()", "echo()", "console.log()", "printf.line()", "System.out.println() prints a line to the console. echo() comes from PHP or shell, console.log() is JavaScript, and printf.line() does not exist."),
                q("In Java, the first index of an array is?", "0", "1", "-1", "10", "Java arrays are zero-indexed, so the first element is at index 0 and the last is at length - 1. Index 1 is the second element and -1 throws an exception."),
                q("Which operator compares two primitive values for equality?", "==", "=", "===", ":=", "== compares two primitive values for equality. A single = is assignment, and === and := do not exist in Java."),
                q("Which of these is NOT a primitive data type?", "String", "int", "char", "boolean", "String is a class (a reference type), not a primitive. The eight primitives are byte, short, int, long, float, double, char and boolean."),
                q("What does JVM stand for?", "Java Virtual Machine", "Java Variable Method", "Joint Visual Machine", "Java Verified Module", "JVM stands for Java Virtual Machine. It runs compiled bytecode, which is why Java programs work on any operating system. The other options are made-up expansions."),
                q("Which keyword is used to inherit from a class?", "extends", "inherits", "derives", "imports", "A class inherits from another using extends, for example class Dog extends Animal. inherits and derives are not Java keywords, and import only brings in classes from packages."),
                q("What is the result of 5 / 2 when both are int?", "2", "2.5", "3", "2.0", "With two ints Java does integer division and drops the decimal part, so 5 / 2 is 2. You would need a double operand to get 2.5, and Java never rounds up to 3 here."),
                q("Which keyword immediately exits the nearest loop?", "break", "continue", "stop", "pause", "break leaves the nearest loop immediately. continue only skips the rest of the current iteration, and stop and pause are not Java keywords."),
                qc("int a = 7;\nint b = 3;\nSystem.out.println(a % b);", "What does this code print?", "1", "2", "0", "3", "The % operator gives the remainder of a division. 7 divided by 3 is 2 with a remainder of 1, so it prints 1. The answer 2 is what 7 / 3 would give."),
                qc("String s = \"Hi\";\ns = s + 5;\nSystem.out.println(s);", "What does this code print?", "Hi5", "5Hi", "Hi 5", "Compile error", "When one side of + is a String, Java joins both sides as text, so \"Hi\" + 5 becomes Hi5. The number goes after the text, no space is added, and there is no error."),
                qc("for (int i = 0; i < 3; i++) {\n    System.out.print(i);\n}", "What does this loop print?", "012", "123", "0123", "3", "i starts at 0 and the loop runs while i < 3, so it prints 0, 1 and 2. The value 3 is never printed because the condition i < 3 is false at that point.")
        };
    }

    static Question[] intermediate() {
        return new Question[]{
                q("Making fields private and using getters/setters is called?", "Encapsulation", "Inheritance", "Polymorphism", "Overloading", "Encapsulation hides data by making fields private and exposing them through getters and setters. Inheritance reuses a parent class, polymorphism means many forms, and overloading is about methods."),
                q("Which collection does NOT allow duplicate elements?", "HashSet", "ArrayList", "LinkedList", "Vector", "A Set such as HashSet does not allow duplicates. ArrayList, LinkedList and Vector are Lists, which happily store the same value many times."),
                q("Method overloading means?", "Same name, different parameters", "Same name, same parameters in a subclass", "Different name, same parameters", "Hiding a parent field", "Overloading is the same method name with different parameter lists in one class. The same signature in a subclass is overriding, and hiding a parent field is field hiding."),
                q("Which keyword refers to the parent class?", "super", "this", "parent", "base", "super refers to the parent class, for example super.method() or super(...). this refers to the current object, and parent and base are not Java keywords."),
                q("ArrayList implements which interface?", "List", "Map", "Set", "Stack", "ArrayList implements the List interface. Map is implemented by HashMap, Set by HashSet, and Stack is a separate class, not an interface."),
                q("Which exception is thrown by 10 / 0 with integers?", "ArithmeticException", "NullPointerException", "IOException", "NumberFormatException", "Dividing an integer by zero throws ArithmeticException. NullPointerException is for null references, IOException for I/O problems and NumberFormatException for bad number text."),
                q("How do you declare a constant shared by every object of a class?", "static final", "volatile", "abstract", "transient", "static gives one copy shared by every object and final makes it unchangeable, so together they make a class constant. volatile, abstract and transient do not create constants."),
                q("Which block always executes after try-catch (normally)?", "finally", "catch", "throw", "throws", "finally runs after try and catch whether or not an exception occurred. catch only runs when an exception is thrown, and throw and throws are used to raise or declare exceptions."),
                q("What does \"Java\".length() return?", "4", "5", "3", "6", "\"Java\".length() is 4 because the text has four characters: J, a, v and a. length() counts characters only, with nothing extra added."),
                q("Which class is the parent of all classes in Java?", "Object", "Class", "Main", "System", "Every class in Java extends java.lang.Object, directly or indirectly. Class describes a type at runtime, and Main and System are just ordinary classes."),
                q("An abstract class can contain?", "Both abstract and concrete methods", "Only abstract methods", "Only concrete methods", "Only static methods", "An abstract class can mix abstract methods (no body) with concrete methods (with body), and can also have fields and constructors. That flexibility is what separates it from a plain interface."),
                q("Which of these is a checked exception?", "IOException", "NullPointerException", "ArithmeticException", "ArrayIndexOutOfBoundsException", "IOException is a checked exception, so the compiler forces you to catch or declare it. The other three are unchecked exceptions (subclasses of RuntimeException)."),
                q("HashMap stores data as?", "Key-value pairs", "Index-value pairs", "Sorted lists only", "Stack frames", "HashMap stores key-value pairs, where each key maps to one value. Index-value pairs describe arrays and lists, and a HashMap is neither sorted nor a stack."),
                q("In an instance method, 'this' refers to?", "The current object", "The parent class", "The main thread", "The static context", "Inside an instance method, this refers to the object the method was called on. The parent class is reached with super, and static methods have no this at all."),
                q("Which method compares the CONTENT of two Strings?", "equals()", "==", "compareRef()", "same()", "equals() compares the content of two Strings. == compares references (whether both variables point to the same object), and compareRef() and same() do not exist."),
                q("Methods in an interface (without a modifier) are implicitly?", "public abstract", "private", "protected final", "static", "Interface methods with no modifier are implicitly public and abstract. They are never private or protected by default, and static must be written explicitly."),
                q("Which keyword lets only one thread run a block at a time?", "synchronized", "volatile", "transient", "native", "synchronized lets only one thread enter a block or method at a time. volatile only guarantees visibility, transient skips serialization and native marks code written in another language."),
                q("What is the wrapper class of the primitive int?", "Integer", "Int", "Number", "Long", "Integer is the wrapper class of int. Int does not exist, Number is the abstract parent of the numeric wrapper classes, and Long wraps the primitive long."),
                q("What does ArrayList.size() return?", "Number of elements", "Capacity of the list", "Last index", "Memory used in bytes", "size() returns how many elements are currently in the list. It is not the capacity (the internal array size), not the last index (size - 1) and not memory in bytes."),
                q("Which loop is best to iterate a collection without an index?", "for-each loop", "do-while loop", "while(true) loop", "goto loop", "The for-each loop walks a collection without an index, like for (String s : list). do-while and while(true) need manual control, and goto does not exist in Java."),
                qc("String a = \"hi\";\nString b = \"hi\";\nSystem.out.println(a == b);", "What does this code print?", "true", "false", "Compile error", "null", "String literals with the same text share one object in the String pool, so both variables point to it and == is true. new String(\"hi\") would create a separate object."),
                qc("int[] arr = {1, 2, 3};\nSystem.out.println(arr.length);", "What does this code print?", "3", "2", "4", "Compile error", "For arrays, length is a field (no brackets) that holds the number of elements, which is 3. The last index is 2, and arr.length() with brackets would not compile."),
                qc("try { int x = 5 / 0; }\ncatch (ArithmeticException e) { System.out.print(\"A\"); }\nfinally { System.out.print(\"B\"); }", "What does this code print?", "AB", "A", "B", "Compile error", "5 / 0 throws an ArithmeticException, so the catch block prints A. The finally block always runs afterwards and prints B, so the output is AB.")
        };
    }

    static Question[] moderate() {
        return new Question[]{
                q("Which statement about Java Strings is true?", "They are immutable", "They are mutable", "They are primitive types", "They are always null-safe", "A String's content cannot change after it is created; methods like concat() return a new String. Strings are objects, not primitives, and they can be null."),
                q("Average time complexity of HashMap.get()?", "O(1)", "O(n)", "O(log n)", "O(n^2)", "HashMap.get() uses the hash of the key to jump straight to a bucket, so it is O(1) on average. O(n) is only the worst case when many keys collide."),
                q("Which method did the garbage collector historically call before reclaiming an object?", "finalize()", "destroy()", "dispose()", "release()", "finalize() was the method the garbage collector called before reclaiming an object (it is now deprecated). destroy(), dispose() and release() are not part of that mechanism."),
                q("What does new String(\"hi\") == new String(\"hi\") evaluate to?", "false", "true", "Compile error", "null", "The new keyword always creates separate objects, and == compares references, not content. So the result is false; use equals() to compare the text."),
                q("Which modifier on a class prevents it from being subclassed?", "final", "abstract", "protected", "volatile", "A final class cannot be extended. An abstract class is meant to be subclassed, protected only controls visibility, and volatile applies to fields, not classes."),
                q("An interface with exactly one abstract method is called?", "Functional interface", "Marker interface", "Sealed class", "Abstract class", "An interface with exactly one abstract method is a functional interface and can be used with lambdas. A marker interface has no methods at all."),
                q("Which Stream operation is a terminal operation?", "collect()", "filter()", "map()", "sorted()", "collect() is terminal: it triggers the processing and produces a result. filter, map and sorted are intermediate operations that return another stream and run lazily."),
                q("What is printed? int x = 5; System.out.println(x++ + ++x);", "12", "11", "10", "13", "x++ gives 5 and then x becomes 6; ++x makes x 7 and gives 7. So 5 + 7 = 12. Post-increment uses the old value, pre-increment uses the new one."),
                q("In the JVM, where are objects allocated?", "Heap", "Stack", "CPU register", "Class file", "Objects are allocated on the heap, which is shared and cleaned by the garbage collector. The stack holds local variables and method calls, and a CPU register or class file never stores objects."),
                q("Which of these is NOT a Java access modifier?", "friend", "protected", "private", "public", "friend is a C++ keyword. Java's access levels are public, protected, private and the default (package-private) when no modifier is written."),
                q("Which design pattern guarantees only one instance of a class?", "Singleton", "Factory", "Observer", "Decorator", "Singleton ensures a class has only one instance and gives global access to it. Factory creates objects, Observer notifies listeners and Decorator adds behavior."),
                q("What can go wrong if you override equals() but not hashCode()?", "HashMap and HashSet may misbehave", "Compile-time error", "Nothing, it is optional", "equals() stops working", "Equal objects must return equal hash codes. If you override only equals(), HashMap and HashSet may fail to find objects or store duplicates. It still compiles and equals() itself works."),
                q("Which of these collections is thread-safe?", "ConcurrentHashMap", "HashMap", "ArrayList", "HashSet", "ConcurrentHashMap is built to be used safely by many threads. HashMap, ArrayList and HashSet are not synchronized and can break under concurrent modification."),
                q("What does the generic wildcard <? extends Number> accept?", "Number or any subclass of it", "Only Number", "Any superclass of Number", "Any type at all", "? extends Number is an upper bound: it accepts Number and any subclass such as Integer or Double. Any superclass would be ? super Number, and any type at all is plain ?."),
                q("try-with-resources requires the resource to implement?", "AutoCloseable", "Serializable", "Cloneable", "Comparable", "try-with-resources calls close() automatically, so the resource must implement AutoCloseable (or Closeable). Serializable, Cloneable and Comparable have nothing to do with closing."),
                q("Which Java 8 class helps avoid NullPointerException?", "Optional", "Nullable", "Maybe", "Option", "Optional (Java 8) wraps a value that may be absent and forces the caller to handle the empty case. Nullable, Maybe and Option are not part of the standard library."),
                q("What does 0.1 + 0.2 == 0.3 evaluate to in Java?", "false", "true", "Compile error", "Throws an exception", "0.1 and 0.2 cannot be stored exactly in binary floating point, so the sum is 0.30000000000000004, which is not equal to 0.3. Compare doubles with a small tolerance instead."),
                q("Which method actually starts a new thread of execution?", "start()", "run()", "execute()", "begin()", "start() creates a new thread and then calls run() on it. Calling run() directly just executes the code in the current thread, and execute() and begin() are not Thread methods."),
                q("Can a Java interface extend multiple interfaces?", "Yes", "No", "Only two", "Only if abstract", "An interface can extend any number of interfaces, like interface C extends A, B. Java forbids multiple inheritance of classes, but not of interfaces."),
                q("What is the direct superclass of both Error and Exception?", "Throwable", "RuntimeException", "Object", "Catchable", "Throwable is the root of both Error and Exception. RuntimeException is a subclass of Exception, Object is higher up, and Catchable does not exist."),
                qc("int i = 0;\ni = i++ + i++;\nSystem.out.println(i);", "What does this code print?", "1", "0", "2", "3", "The first i++ gives 0 and makes i equal 1, the second i++ gives 1. The sum 0 + 1 = 1 is then assigned to i, overwriting the incremented value, so it prints 1."),
                qc("Integer a = 127, b = 127;\nInteger c = 128, d = 128;\nSystem.out.println((a == b) + \" \" + (c == d));", "What does this code print?", "true false", "true true", "false false", "false true", "Integer objects from -128 to 127 are cached, so a and b are the same object (true). 128 is outside the cache, so c and d are different objects (false). Use equals() to compare wrapper values."),
                qc("List<Integer> list = new ArrayList<>();\nlist.add(1); list.add(2); list.add(3);\nlist.remove(1);\nSystem.out.println(list);", "What does this code print?", "[1, 3]", "[2, 3]", "[1, 2]", "[1, 2, 3]", "remove(1) with an int argument removes the element at index 1 (the value 2), not the value 1, so the list becomes [1, 3]. To remove by value you would use remove(Integer.valueOf(1)).")
        };
    }

    static final Question[][] BANK = {beginner(), intermediate(), moderate()};

    // =====================================================================
    //  GAME STATE
    // =====================================================================
    final Random rnd = new Random();
    State state = State.MENU;

    int level = 0, qIndex = 0, score = 0, lives = 0, maxLives = 0;
    int streak = 0, bestStreak = 0, correctCount = 0;
    int correctIdx = 0, selected = -1, result = 0, lastGain = 0;
    double timeLeft = 0, timeMax = 1, stateTime = 0, cardT = 0, scoreShown = 0, shake = 0;
    float flashA = 0, fade = 0;
    Color flashC = Color.WHITE;
    long frame = 0;
    String[] shown = new String[4];
    String loseMsg = "";
    boolean muted = false;

    // review of mistakes, achievements and pop-up toasts
    final List<String[]> missed = new ArrayList<>();   // {question, code, your answer, correct answer, why}
    int reviewPage = 0, snippetCorrect = 0;
    State reviewFrom = State.MENU;                     // screen to return to after the review
    final Set<String> unlocked = new LinkedHashSet<>();
    final List<String> toastQueue = new ArrayList<>();
    String toastTitle = "";
    double toastT = -1;                                // -1 = no toast on screen

    static final String[][] ACH = {
            {"first", "First Blood", "Answer your first question correctly"},
            {"streak5", "Hot Streak", "Get 5 correct answers in a row"},
            {"streak10", "Unstoppable", "Get 10 correct answers in a row"},
            {"speed", "Speed Demon", "Answer correctly with over 80% of the time left"},
            {"reader", "Code Reader", "Answer 3 code-snippet questions in one game"},
            {"win0", "Beginner Cleared", "Finish the BEGINNER level"},
            {"win1", "Intermediate Cleared", "Finish the INTERMEDIATE level"},
            {"win2", "Moderate Cleared", "Finish the MODERATE level"},
            {"perfect", "Flawless", "Finish a level without losing a life"},
            {"survivor", "Close Call", "Finish a level with only 1 life left"},
            {"pure", "Pure Skill", "Finish a level without using a lifeline"},
            {"champion", "Code Master", "Clear all three levels"}
    };

    // player, pause, lifelines, saved scores
    static final int BOARD_SIZE = 5;
    static final File SCORE_FILE = new File("codequest_scores.txt");
    static final File BOARD_FILE = new File("codequest_leaderboard.txt");
    static final File ACH_FILE = new File("codequest_achievements.txt");
    String playerName = "";
    final StringBuilder nameBuf = new StringBuilder();
    boolean paused = false;
    boolean skipTyped = false; // ignore the key-typed event of the N key that opened the name box
    boolean newBest = false;
    int boardRank = -1;
    final int[] best = new int[3];                      // best score of each level
    final boolean[] lifeUsed = new boolean[3];          // 0 = 50/50, 1 = skip, 2 = +10 seconds
    final boolean[] hidden = new boolean[4];            // answers removed by 50/50
    final List<List<Entry>> boards = new ArrayList<>(); // top 5 of each level
    static final String[] LIFE_LABELS = {"50/50", "SKIP", "+10s"};
    static final Color LIFE_COLOR = new Color(120, 200, 255);

    List<Question> questions = new ArrayList<>();
    final List<Particle> particles = new ArrayList<>();
    final List<FloatText> floats = new ArrayList<>();

    // clickable areas
    final Rectangle[] cards = new Rectangle[3];
    final Rectangle[] ans = new Rectangle[4];
    final Rectangle retryBtn = new Rectangle(100, 594, 240, 62);
    final Rectangle reviewBtn = new Rectangle(380, 594, 240, 62);
    final Rectangle menuBtn = new Rectangle(660, 594, 240, 62);
    final Rectangle achBtn = new Rectangle(570, 16, 210, 38);   // menu: achievements button
    final Rectangle prevBtn = new Rectangle(270, 598, 200, 50); // review: previous mistake
    final Rectangle nextBtn = new Rectangle(530, 598, 200, 50); // review: next mistake
    final Rectangle backBtn = new Rectangle(14, 24, 52, 40);
    final Rectangle lbBtn = new Rectangle(790, 16, 190, 38);   // menu: leaderboard button
    final Rectangle nameBtn = new Rectangle(20, 16, 330, 38);  // menu: change name
    final Rectangle[] lifeBtn = new Rectangle[3];
    // hover: 0-2 cards, 3-6 answers, 7 retry, 8 menu, 9 back, 10 leaderboard, 11 name, 12-14 lifelines,
    //        15 achievements, 16 review, 17 previous, 18 next
    final float[] hover = new float[20];
    int hoverIdx = -1;

    // background
    final double[] sx = new double[140], sy = new double[140], sv = new double[140], sr = new double[140];
    final double[] bx = new double[20], by = new double[20], bv = new double[20];
    final int[] bt = new int[20];
    final Font[] bf = new Font[20];

    // =====================================================================
    //  SETUP
    // =====================================================================
    public CodeQuest() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        addMouseListener(this);
        addMouseMotionListener(this);

        for (int i = 0; i < sx.length; i++) {
            sx[i] = rnd.nextDouble() * W;
            sy[i] = rnd.nextDouble() * H;
            sv[i] = 0.1 + rnd.nextDouble() * 0.6;
            sr[i] = 1 + rnd.nextDouble() * 2;
        }
        for (int i = 0; i < bx.length; i++) {
            bx[i] = rnd.nextDouble() * W;
            by[i] = rnd.nextDouble() * H;
            bv[i] = 0.15 + rnd.nextDouble() * 0.4;
            bt[i] = rnd.nextInt(SNIPPETS.length);
            bf[i] = code(Font.BOLD, 16 + rnd.nextInt(20));
        }
        for (int i = 0; i < 3; i++) cards[i] = new Rectangle(55 + i * 310, 225, 270, 360);
        for (int i = 0; i < 3; i++) lifeBtn[i] = new Rectangle(340 + i * 110, 636, 100, 30);
        for (int i = 0; i < 4; i++) ans[i] = new Rectangle(68 + (i % 2) * 444, 405 + (i / 2) * 100, 420, 80);

        for (int i = 0; i < 3; i++) boards.add(new ArrayList<>());
        loadData();
        loadAch();
        if (playerName.isEmpty()) state = State.NAME; // first time: ask for a name

        new Timer(16, this).start(); // ~60 frames per second
    }

    // =====================================================================
    //  GAME FLOW
    // =====================================================================
    void changeState(State s) {
        state = s;
        stateTime = 0;
        fade = 1f;
        hoverIdx = -1;
    }

    void startGame(int lvl) {
        level = lvl;
        questions = new ArrayList<>(Arrays.asList(BANK[lvl]));
        Collections.shuffle(questions, rnd);
        qIndex = 0;
        score = 0;
        scoreShown = 0;
        streak = 0;
        bestStreak = 0;
        correctCount = 0;
        paused = false;
        newBest = false;
        boardRank = -1;
        Arrays.fill(lifeUsed, false);
        missed.clear();
        snippetCorrect = 0;
        reviewPage = 0;
        maxLives = LEVEL_LIVES[lvl];
        lives = maxLives;
        particles.clear();
        floats.clear();
        loadQuestion();
        changeState(State.PLAYING);
        tones(new int[]{440, 660}, new int[]{70, 110});
    }

    void toMenu() {
        paused = false;
        particles.clear();
        floats.clear();
        changeState(State.MENU);
    }

    void loadQuestion() {
        Question qu = questions.get(qIndex);
        List<Integer> order = new ArrayList<>(Arrays.asList(0, 1, 2, 3));
        Collections.shuffle(order, rnd);
        for (int i = 0; i < 4; i++) {
            shown[i] = qu.opts[order.get(i)];
            if (order.get(i) == 0) correctIdx = i;
        }
        timeMax = LEVEL_TIME[level];
        timeLeft = timeMax;
        selected = -1;
        cardT = 0;
        Arrays.fill(hidden, false);
    }

    void answer(int idx) { // idx = 0..3, or -2 when time runs out
        if (state != State.PLAYING || paused) return;
        if (idx >= 0 && hidden[idx]) return; // removed by 50/50
        selected = idx;
        Rectangle r = idx >= 0 ? ans[idx] : new Rectangle(W / 2 - 100, 400, 200, 80);
        if (idx == correctIdx) {
            streak++;
            bestStreak = Math.max(bestStreak, streak);
            correctCount++;
            lastGain = 100 + (int) (timeLeft / timeMax * 100) + Math.min(streak - 1, 5) * 20;
            score += lastGain;
            result = 1;
            unlock("first");
            if (streak >= 5) unlock("streak5");
            if (streak >= 10) unlock("streak10");
            if (timeLeft / timeMax > 0.8) unlock("speed");
            if (questions.get(qIndex).code != null && ++snippetCorrect >= 3) unlock("reader");
            burst(r.getCenterX(), r.getCenterY(), new Color(70, 255, 150), 45, 6.5);
            floatText("+" + lastGain, r.getCenterX(), r.y, new Color(70, 255, 150), 36);
            flash(new Color(70, 255, 150), 0.16f);
            tones(new int[]{660, 880}, new int[]{90, 150});
        } else {
            lives--;
            streak = 0;
            result = (idx == -2) ? 2 : 0;
            Question cq = questions.get(qIndex);
            missed.add(new String[]{cq.text, cq.code == null ? "" : cq.code,
                    idx >= 0 ? shown[idx] : "(time ran out)", shown[correctIdx], cq.why});
            shake = 18;
            flash(new Color(255, 40, 70), 0.28f);
            floatText("-1 LIFE", 880, 92, new Color(255, 90, 110), 24);
            if (idx >= 0) burst(r.getCenterX(), r.getCenterY(), new Color(255, 80, 100), 25, 4);
            tones(new int[]{220, 150}, new int[]{150, 260});
        }
        state = State.FEEDBACK;
        stateTime = 0;
    }

    void afterFeedback() {
        if (lives <= 0) {
            enterLose();
        } else if (qIndex >= questions.size() - 1) {
            enterWin();
        } else {
            qIndex++;
            loadQuestion();
            state = State.PLAYING;
            stateTime = 0;
        }
    }

    // =====================================================================
    //  ACHIEVEMENTS + REVIEW
    // =====================================================================
    void unlock(String id) {
        if (!unlocked.add(id)) return;
        saveAch();
        for (String[] a : ACH) if (a[0].equals(id)) toastQueue.add(a[1]);
    }

    void loadAch() {
        try (BufferedReader br = new BufferedReader(new FileReader(ACH_FILE))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                for (String[] a : ACH) if (a[0].equals(line)) unlocked.add(line);
            }
        } catch (IOException | RuntimeException ex) {
            // file missing: nothing unlocked yet
        }
    }

    void saveAch() {
        try (PrintWriter out = new PrintWriter(new FileWriter(ACH_FILE))) {
            for (String id : unlocked) out.println(id);
        } catch (IOException ex) {
            System.err.println("Could not save achievements: " + ex.getMessage());
        }
    }

    void openReview() {
        reviewFrom = state;
        reviewPage = 0;
        floats.clear();
        particles.clear();
        changeState(State.REVIEW);
    }

    void leaveReview() {
        changeState(reviewFrom == State.WIN || reviewFrom == State.LOSE ? reviewFrom : State.MENU);
    }

    void reviewMove(int d) {
        if (missed.isEmpty()) return;
        reviewPage = (reviewPage + d + missed.size()) % missed.size();
    }

    /** wrong answer / time-up: the player moves on with a click, ENTER or SPACE */
    void continueFromFeedback() {
        if (state == State.FEEDBACK && result != 1 && stateTime > 0.5) afterFeedback();
    }

    void enterWin() {
        changeState(State.WIN);
        recordResult();
        scoreShown = 0;
        particles.clear();
        unlock("win" + level);
        if (lives == maxLives) unlock("perfect");
        if (lives == 1) unlock("survivor");
        if (!lifeUsed[0] && !lifeUsed[1] && !lifeUsed[2]) unlock("pure");
        if (unlocked.contains("win0") && unlocked.contains("win1") && unlocked.contains("win2")) unlock("champion");
        for (int i = 0; i < 4; i++) firework();
        confetti(W / 2.0, 150, 120);
        tones(new int[]{523, 659, 784, 1047, 784, 1047}, new int[]{120, 120, 120, 220, 100, 400});
    }

    void enterLose() {
        changeState(State.LOSE);
        recordResult();
        scoreShown = 0;
        particles.clear();
        shake = 26;
        String[] msgs = {"Every bug is a lesson. Try again!", "Great programmers fail fast and learn faster.",
                "Compile, crash, repeat. You've got this!", "Almost there. Debug your knowledge!", "Even legends get NullPointerExceptions."};
        loseMsg = msgs[rnd.nextInt(msgs.length)];
        tones(new int[]{392, 330, 262, 196}, new int[]{180, 180, 180, 500});
    }

    // =====================================================================
    //  LIFELINES
    // =====================================================================
    void useLifeline(int i) {
        if (state != State.PLAYING || paused || lifeUsed[i]) return;
        switch (i) {
            case 0: { // 50/50 : hide two wrong answers
                List<Integer> wrong = new ArrayList<>();
                for (int k = 0; k < 4; k++) if (k != correctIdx) wrong.add(k);
                Collections.shuffle(wrong, rnd);
                hidden[wrong.get(0)] = true;
                hidden[wrong.get(1)] = true;
                floatText("50 / 50", W / 2.0, 395, LIFE_COLOR, 34);
                break;
            }
            case 1: // skip : move on, no points and no life lost
                if (qIndex >= questions.size() - 1) {
                    floatText("Can't skip the last question", W / 2.0, 395, new Color(255, 190, 60), 26);
                    return;
                }
                qIndex++;
                loadQuestion();
                floatText("SKIPPED", W / 2.0, 395, LIFE_COLOR, 34);
                break;
            default: // +10 seconds
                timeMax += 10;
                timeLeft += 10;
                floatText("+10 SECONDS", W / 2.0, 395, LIFE_COLOR, 34);
                break;
        }
        lifeUsed[i] = true;
        flash(LIFE_COLOR, 0.12f);
        tones(new int[]{523, 784}, new int[]{70, 110});
    }

    // =====================================================================
    //  SAVING AND LOADING (file handling)
    // =====================================================================
    /** keeps only letters, digits, space, _ and -, max 12 characters */
    static String cleanName(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '_' || c == '-') sb.append(c);
        }
        String r = sb.toString().trim();
        return r.length() > 12 ? r.substring(0, 12).trim() : r;
    }

    void loadData() {
        // scores file:  name=Alex   best0=1200   best1=900   best2=0
        try (BufferedReader br = new BufferedReader(new FileReader(SCORE_FILE))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("=", 2);
                if (p.length < 2) continue;
                if (p[0].equals("name")) playerName = cleanName(p[1]);
                else if (p[0].startsWith("best")) best[Integer.parseInt(p[0].substring(4))] = Integer.parseInt(p[1].trim());
            }
        } catch (IOException | RuntimeException ex) {
            // file missing or damaged: just start fresh
        }
        // leaderboard file:  level|score|name
        try (BufferedReader br = new BufferedReader(new FileReader(BOARD_FILE))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\\|", 3);
                if (p.length < 3) continue;
                int lv = Integer.parseInt(p[0].trim());
                boards.get(lv).add(new Entry(cleanName(p[2]), Integer.parseInt(p[1].trim())));
            }
        } catch (IOException | RuntimeException ex) {
            // file missing or damaged: just start fresh
        }
        for (List<Entry> b : boards) {
            Collections.sort(b, (x, y) -> y.score - x.score);
            while (b.size() > BOARD_SIZE) b.remove(b.size() - 1);
        }
    }

    void saveData() {
        try (PrintWriter out = new PrintWriter(new FileWriter(SCORE_FILE))) {
            out.println("name=" + playerName);
            for (int i = 0; i < 3; i++) out.println("best" + i + "=" + best[i]);
        } catch (IOException ex) {
            System.err.println("Could not save scores: " + ex.getMessage());
        }
    }

    void saveBoards() {
        try (PrintWriter out = new PrintWriter(new FileWriter(BOARD_FILE))) {
            for (int lv = 0; lv < 3; lv++) {
                for (Entry e : boards.get(lv)) out.println(lv + "|" + e.score + "|" + e.name);
            }
        } catch (IOException ex) {
            System.err.println("Could not save leaderboard: " + ex.getMessage());
        }
    }

    /** called once when a level ends (win or lose): updates best score + leaderboard */
    void recordResult() {
        newBest = false;
        boardRank = -1;
        if (score <= 0) return;
        if (score > best[level]) {
            best[level] = score;
            newBest = true;
            saveData();
        }
        List<Entry> b = boards.get(level);
        Entry mine = new Entry(playerName, score);
        b.add(mine);
        Collections.sort(b, (x, y) -> y.score - x.score); // highest first (earlier score wins a tie)
        int pos = b.indexOf(mine);
        while (b.size() > BOARD_SIZE) b.remove(b.size() - 1);
        if (pos < BOARD_SIZE) {
            boardRank = pos;
            saveBoards();
        }
    }

    void editName() {
        nameBuf.setLength(0);
        nameBuf.append(playerName);
        changeState(State.NAME);
    }

    void confirmName() {
        String n = cleanName(nameBuf.toString());
        playerName = n.isEmpty() ? "PLAYER" : n;
        saveData();
        toMenu();
    }

    // =====================================================================
    //  EFFECTS HELPERS
    // =====================================================================
    void flash(Color c, float a) { flashC = c; flashA = a; }

    void floatText(String t, double x, double y, Color c, int size) {
        FloatText f = new FloatText();
        f.text = t; f.x = x; f.y = y; f.color = c; f.size = size; f.life = 70;
        floats.add(f);
    }

    void burst(double x, double y, Color c, int n, double speed) {
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, s = speed * (0.3 + rnd.nextDouble());
            Particle p = new Particle();
            p.x = x; p.y = y; p.vx = Math.cos(a) * s; p.vy = Math.sin(a) * s; p.g = 0.13;
            p.life = p.max = 40 + rnd.nextInt(35);
            p.size = 2 + rnd.nextDouble() * 4;
            p.c = c; p.kind = 0;
            particles.add(p);
        }
    }

    void confetti(double x, double y, int n) {
        for (int i = 0; i < n; i++) {
            Particle p = new Particle();
            p.x = x + (rnd.nextDouble() - 0.5) * 300; p.y = y;
            p.vx = (rnd.nextDouble() - 0.5) * 7; p.vy = (rnd.nextDouble() - 0.3) * 4;
            p.g = 0.05;
            p.life = p.max = 240 + rnd.nextInt(80);
            p.size = 7 + rnd.nextDouble() * 7;
            p.rot = rnd.nextDouble() * 6.28; p.vr = (rnd.nextDouble() - 0.5) * 0.35;
            p.c = Color.getHSBColor(rnd.nextFloat(), 0.7f, 1f);
            p.kind = 1;
            particles.add(p);
        }
    }

    void firework() {
        double x = 150 + rnd.nextDouble() * 700, y = 80 + rnd.nextDouble() * 220;
        Color c = Color.getHSBColor(rnd.nextFloat(), 0.7f, 1f);
        burst(x, y, c, 70, 7.5);
        burst(x, y, Color.WHITE, 20, 4);
        tones(new int[]{300 + rnd.nextInt(500)}, new int[]{60});
    }

    void rain() {
        Particle p = new Particle();
        p.x = rnd.nextDouble() * W; p.y = -20;
        p.vx = -0.6; p.vy = 5 + rnd.nextDouble() * 5; p.g = 0;
        p.life = p.max = 150;
        p.size = 12 + rnd.nextDouble() * 22;
        p.c = new Color(255, 40 + rnd.nextInt(50), 60);
        p.kind = 2;
        particles.add(p);
    }

    // =====================================================================
    //  SOUND (generated, no files needed)
    // =====================================================================
    void tones(final int[] freq, final int[] ms) {
        if (muted) return;
        Thread t = new Thread(() -> {
            try {
                AudioFormat af = new AudioFormat(44100f, 16, 1, true, false);
                SourceDataLine line = AudioSystem.getSourceDataLine(af);
                line.open(af, 44100);
                line.start();
                for (int k = 0; k < freq.length; k++) {
                    int n = (int) (44100 * ms[k] / 1000.0);
                    byte[] buf = new byte[n * 2];
                    for (int i = 0; i < n; i++) {
                        double env = Math.min(1.0, Math.min(i / 400.0, (n - i) / 1500.0));
                        short v = (short) (Math.sin(2 * Math.PI * freq[k] * i / 44100.0) * 0.22 * 32767 * env);
                        buf[2 * i] = (byte) (v & 0xFF);
                        buf[2 * i + 1] = (byte) ((v >> 8) & 0xFF);
                    }
                    line.write(buf, 0, buf.length);
                }
                line.drain();
                line.close();
            } catch (Exception ex) {
                // sound is optional - ignore any audio problem
            }
        });
        t.setDaemon(true);
        t.start();
    }

    // =====================================================================
    //  UPDATE LOOP
    // =====================================================================
    @Override
    public void actionPerformed(ActionEvent e) {
        update();
        repaint();
    }

    void update() {
        frame++;
        stateTime += 1 / 60.0;

        if (toastT >= 0) {                      // achievement pop-up timing
            toastT += 1 / 60.0;
            if (toastT > 3.4) toastT = -1;
        } else if (!toastQueue.isEmpty()) {
            toastTitle = toastQueue.remove(0);
            toastT = 0;
            tones(new int[]{784, 1047, 1319}, new int[]{80, 80, 180});
        }

        for (int i = 0; i < sx.length; i++) {
            sy[i] += sv[i];
            if (sy[i] > H) { sy[i] = 0; sx[i] = rnd.nextDouble() * W; }
        }
        for (int i = 0; i < bx.length; i++) {
            by[i] -= bv[i];
            if (by[i] < -40) { by[i] = H + 40; bx[i] = rnd.nextDouble() * W; }
        }
        for (int i = 0; i < hover.length; i++) {
            float target = (i == hoverIdx) ? 1f : 0f;
            hover[i] += (target - hover[i]) * 0.2f;
        }
        shake *= 0.88;
        if (shake < 0.3) shake = 0;
        flashA *= 0.9f;
        if (flashA < 0.01f) flashA = 0;
        fade = Math.max(0f, fade - 0.04f);

        double chase = (state == State.WIN || state == State.LOSE) ? 0.04 : 0.15;
        scoreShown += (score - scoreShown) * chase;
        if (Math.abs(score - scoreShown) < 1) scoreShown = score;

        switch (state) {
            case PLAYING:
                cardT = Math.min(2.0, cardT + 0.045);
                if (!paused) {
                    timeLeft -= 1 / 60.0;
                    if (timeLeft <= 0) { timeLeft = 0; answer(-2); }
                }
                break;
            case FEEDBACK:
                cardT = 2.0;
                // correct answer: move on by itself; wrong / time-up: wait so the player can read the explanation
                if (result == 1 && stateTime > 0.95) afterFeedback();
                break;
            case WIN:
                if (stateTime < 8 && frame % 4 == 0) confetti(rnd.nextDouble() * W, -10, 3);
                if (stateTime < 10 && frame % 50 == 0) firework();
                break;
            case LOSE:
                if (frame % 2 == 0) rain();
                break;
            default:
                break;
        }

        for (Particle p : particles) {
            p.x += p.vx; p.y += p.vy; p.vy += p.g; p.rot += p.vr; p.life--;
            if (p.kind == 1) p.x += Math.sin(p.life * 0.08 + p.rot) * 0.7;
        }
        particles.removeIf(p -> p.life <= 0);
        for (FloatText f : floats) { f.y -= 1.1; f.life--; }
        floats.removeIf(f -> f.life <= 0);
    }

    // =====================================================================
    //  DRAWING HELPERS
    // =====================================================================
    static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    static Color mix(Color a, Color b, float t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double easeOutBack(double t) {
        double c1 = 1.70158, c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
    }

    static double easeOut(double t) { return 1 - Math.pow(1 - t, 3); }

    static void setAlpha(Graphics2D g, float a) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, a))));
    }

    /** align: 0 = left, 1 = center, 2 = right. cy is the vertical middle of the text. */
    void textAt(Graphics2D g, String s, double x, double cy, Font f, Color c, int align) {
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        double w = fm.stringWidth(s);
        double px = align == 0 ? x : (align == 1 ? x - w / 2.0 : x - w);
        g.setColor(c);
        g.drawString(s, (float) px, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    List<String> wrap(String s, FontMetrics fm, int maxW) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : s.split(" ")) {
            String t = cur.length() == 0 ? w : cur + " " + w;
            if (fm.stringWidth(t) > maxW && cur.length() > 0) {
                lines.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(t);
            }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }

    void drawWaveText(Graphics2D g, String s, double cx, double cy, int size, double amp, boolean rainbow, Color solid) {
        Font f = ui(Font.BOLD, size);
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        double x = cx - fm.stringWidth(s) / 2.0;
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            double yy = cy + Math.sin(frame * 0.08 + i * 0.6) * amp + (fm.getAscent() - fm.getDescent()) / 2.0;
            Color col = rainbow ? Color.getHSBColor((float) ((frame * 0.004 + i * 0.07) % 1.0), 0.55f, 1f) : solid;
            g.setFont(f);
            g.setColor(alpha(col, 40));
            for (int d = 1; d <= 3; d++) {
                g.drawString(ch, (float) (x - d), (float) yy);
                g.drawString(ch, (float) (x + d), (float) yy);
                g.drawString(ch, (float) x, (float) (yy - d));
                g.drawString(ch, (float) x, (float) (yy + d));
            }
            g.setColor(col);
            g.drawString(ch, (float) x, (float) yy);
            x += fm.stringWidth(ch);
        }
    }

    Path2D heartPath(double s) {
        Path2D p = new Path2D.Double();
        p.moveTo(0, s);
        p.curveTo(-1.6 * s, -0.2 * s, -0.7 * s, -1.1 * s, 0, -0.4 * s);
        p.curveTo(0.7 * s, -1.1 * s, 1.6 * s, -0.2 * s, 0, s);
        p.closePath();
        return p;
    }

    Shape heartAt(double cx, double cy, double s) {
        return AffineTransform.getTranslateInstance(cx, cy).createTransformedShape(heartPath(s));
    }

    Shape starShape(double cx, double cy, double ro, double ri) {
        Path2D p = new Path2D.Double();
        for (int k = 0; k < 10; k++) {
            double a = -Math.PI / 2 + k * Math.PI / 5;
            double r = (k % 2 == 0) ? ro : ri;
            double px = cx + Math.cos(a) * r, py = cy + Math.sin(a) * r;
            if (k == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    void drawButton(Graphics2D g, Rectangle r, String label, Color c, float h) {
        Graphics2D gg = (Graphics2D) g.create();
        double sc = 1 + 0.06 * h;
        gg.translate(r.getCenterX(), r.getCenterY());
        gg.scale(sc, sc);
        RoundRectangle2D rr = new RoundRectangle2D.Double(-r.width / 2.0, -r.height / 2.0, r.width, r.height, 32, 32);
        gg.setColor(alpha(c, (int) (45 + 90 * h)));
        gg.setStroke(new BasicStroke(12f));
        gg.draw(rr);
        gg.setPaint(new GradientPaint(0, (float) (-r.height / 2.0), mix(c, Color.WHITE, 0.25f), 0, (float) (r.height / 2.0), c.darker()));
        gg.fill(rr);
        gg.setColor(new Color(255, 255, 255, 200));
        gg.setStroke(new BasicStroke(2f));
        gg.draw(rr);
        textAt(gg, label, 0, 0, ui(Font.BOLD, 24), Color.WHITE, 1);
        gg.dispose();
    }

    // =====================================================================
    //  PAINT
    // =====================================================================
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        if (shake > 0) g.translate((rnd.nextDouble() - 0.5) * shake, (rnd.nextDouble() - 0.5) * shake);

        drawBackground(g);
        switch (state) {
            case NAME: drawNameScreen(g); break;
            case MENU: drawMenu(g); break;
            case LEADERBOARD: drawLeaderboard(g); break;
            case ACHIEVEMENTS: drawAchievements(g); break;
            case REVIEW: drawReview(g); break;
            case PLAYING:
            case FEEDBACK: drawGame(g); break;
            case WIN: drawWin(g); break;
            case LOSE: drawLose(g); break;
        }
        drawParticles(g);
        drawToast(g);

        if (flashA > 0) {
            g.setColor(alpha(flashC, (int) (flashA * 255)));
            g.fillRect(-60, -60, W + 120, H + 120);
        }
        if (fade > 0) {
            g.setColor(new Color(0, 0, 0, (int) (fade * 255)));
            g.fillRect(-60, -60, W + 120, H + 120);
        }
        g.dispose();
    }

    Color accent() {
        switch (state) {
            case NAME:
            case LEADERBOARD:
            case ACHIEVEMENTS:
            case MENU: return Color.getHSBColor((float) ((frame * 0.002) % 1.0), 0.7f, 1f);
            case PLAYING:
            case FEEDBACK: return LEVEL_COLORS[level];
            case WIN: return GOLD;
            default: return new Color(255, 50, 70);
        }
    }

    void blob(Graphics2D g, double x, double y, double r, Color c) {
        RadialGradientPaint p = new RadialGradientPaint(new Point2D.Double(x, y), (float) r,
                new float[]{0f, 1f}, new Color[]{alpha(c, 65), alpha(c, 0)});
        g.setPaint(p);
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    void drawBackground(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(6, 8, 26), W, H, new Color(32, 10, 56)));
        g.fillRect(-60, -60, W + 120, H + 120);

        Color ac = accent();
        blob(g, W * 0.18 + Math.sin(frame * 0.008) * 90, H * 0.28 + Math.cos(frame * 0.011) * 60, 420, ac);
        blob(g, W * 0.85 + Math.cos(frame * 0.009) * 80, H * 0.75 + Math.sin(frame * 0.012) * 70, 460,
                mix(ac, new Color(140, 80, 255), 0.6f));

        for (int i = 0; i < sx.length; i++) {
            int a = 60 + (int) (120 * (0.5 + 0.5 * Math.sin(frame * 0.05 + i)));
            g.setColor(new Color(255, 255, 255, a));
            g.fill(new Ellipse2D.Double(sx[i], sy[i], sr[i], sr[i]));
        }
        g.setColor(new Color(255, 255, 255, 22));
        for (int i = 0; i < bx.length; i++) {
            g.setFont(bf[i]);
            g.drawString(SNIPPETS[bt[i]], (float) bx[i], (float) by[i]);
        }
    }

    void drawParticles(Graphics2D g) {
        for (Particle p : particles) {
            float a = (float) clamp(p.life / (p.max * 0.5), 0, 1);
            g.setColor(alpha(p.c, (int) (255 * a)));
            if (p.kind == 0) {
                g.fill(new Ellipse2D.Double(p.x - p.size / 2, p.y - p.size / 2, p.size, p.size));
            } else if (p.kind == 1) {
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                g.fill(new Rectangle2D.Double(-p.size / 2, -p.size / 4, p.size, p.size / 2));
                g.setTransform(old);
            } else {
                g.setStroke(new BasicStroke(2f));
                g.draw(new Line2D.Double(p.x, p.y, p.x - p.vx * 2, p.y - p.size));
            }
        }
        for (FloatText f : floats) {
            int a = (int) (255 * clamp(f.life / 35.0, 0, 1));
            textAt(g, f.text, f.x, f.y, ui(Font.BOLD, f.size), alpha(f.color, a), 1);
        }
    }

    // =====================================================================
    //  MENU SCREEN
    // =====================================================================
    void drawMenu(Graphics2D g) {
        drawWaveText(g, "CODE QUEST", W / 2.0, 120, 90, 9, true, null);
        double pulse = 0.6 + 0.4 * Math.sin(frame * 0.05);
        textAt(g, "T H E   U L T I M A T E   J A V A   C H A L L E N G E", W / 2.0, 188,
                code(Font.BOLD, 17), alpha(Color.WHITE, (int) (120 + 100 * pulse)), 1);

        for (int i = 0; i < 3; i++) {
            Rectangle r = cards[i];
            float h = hover[i];
            double lift = -12 * h + Math.sin(frame * 0.04 + i * 1.3) * 3;
            Graphics2D gg = (Graphics2D) g.create();
            gg.translate(r.getCenterX(), r.getCenterY() + lift);
            double sc = 1 + 0.05 * h;
            gg.scale(sc, sc);
            gg.translate(-r.width / 2.0, -r.height / 2.0);
            drawMenuCard(gg, i, h);
            gg.dispose();
        }

        drawPill(g, nameBtn, "PLAYER: " + playerName + "   [N]", new Color(110, 120, 255), hover[11], 0);
        drawPill(g, lbBtn, "LEADERBOARD  [L]", GOLD, hover[10], 1);
        drawPill(g, achBtn, "ACHIEVEMENTS " + unlocked.size() + "/" + ACH.length + " [A]", new Color(255, 140, 90), hover[15], 1);

        textAt(g, "Click a level  or  press 1 / 2 / 3 to start", W / 2.0, 622, ui(Font.PLAIN, 18), alpha(Color.WHITE, 175), 1);
        textAt(g, "Answer every question before your lives run out!     M = sound     N = name     L = leaderboard     A = achievements", W / 2.0, 652,
                ui(Font.PLAIN, 14), alpha(Color.WHITE, 110), 1);
    }

    void drawMenuCard(Graphics2D g, int i, float h) {
        Color c = LEVEL_COLORS[i];
        double w = 270, hh = 360;
        RoundRectangle2D rr = new RoundRectangle2D.Double(0, 0, w, hh, 28, 28);
        g.setColor(alpha(c, (int) (25 + 70 * h)));
        g.setStroke(new BasicStroke(14f));
        g.draw(rr);
        g.setPaint(new GradientPaint(0, 0, new Color(38, 42, 88, 240), 0, (float) hh, new Color(16, 18, 44, 240)));
        g.fill(rr);
        g.setColor(alpha(c, (int) (140 + 115 * h)));
        g.setStroke(new BasicStroke(2.5f));
        g.draw(rr);

        g.setColor(alpha(c, 40));
        g.fill(new Ellipse2D.Double(w / 2 - 44, 18, 88, 88));
        g.setColor(alpha(c, 200));
        g.setStroke(new BasicStroke(2f));
        g.draw(new Ellipse2D.Double(w / 2 - 44, 18, 88, 88));
        textAt(g, LEVEL_ICONS[i], w / 2, 62, code(Font.BOLD, 30), c, 1);

        textAt(g, LEVEL_NAMES[i], w / 2, 138, ui(Font.BOLD, 27), Color.WHITE, 1);
        textAt(g, LEVEL_TAGS[i], w / 2, 164, ui(Font.PLAIN, 16), alpha(Color.WHITE, 160), 1);
        g.setColor(alpha(c, 90));
        g.fill(new Rectangle2D.Double(30, 183, w - 60, 2));

        textAt(g, BANK[i].length + " QUESTIONS", w / 2, 208, ui(Font.BOLD, 18), c, 1);

        int n = LEVEL_LIVES[i];
        double startX = w / 2 - (n * 24) / 2.0 + 12;
        for (int k = 0; k < n; k++) {
            g.setColor(new Color(255, 75, 100));
            g.fill(heartAt(startX + k * 24, 238, 8));
        }
        textAt(g, LEVEL_TIME[i] + " seconds per question", w / 2, 266, ui(Font.PLAIN, 15), alpha(Color.WHITE, 170), 1);

        RoundRectangle2D pill = new RoundRectangle2D.Double(40, 286, w - 80, 38, 38, 38);
        g.setColor(alpha(c, 70 + (int) (150 * h)));
        g.fill(pill);
        g.setColor(alpha(c, 220));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(pill);
        textAt(g, "START  [" + (i + 1) + "]", w / 2, 305, ui(Font.BOLD, 16), Color.WHITE, 1);
        textAt(g, best[i] > 0 ? "BEST SCORE:  " + best[i] : "NO SCORE YET", w / 2, 347, ui(Font.BOLD, 16),
                best[i] > 0 ? GOLD : alpha(Color.WHITE, 110), 1);
    }

    // =====================================================================
    //  GAME SCREEN
    // =====================================================================
    void drawGame(Graphics2D g) {
        Color lc = LEVEL_COLORS[level];
        drawHud(g, lc);
        drawTimer(g, lc);

        // question card (slides down + fades in)
        double e = easeOutBack(Math.min(1, cardT));
        double yOff = (1 - e) * -50;
        float a = (float) Math.min(1, cardT * 2.5);
        Graphics2D gc = (Graphics2D) g.create();
        setAlpha(gc, a);
        gc.translate(0, yOff);
        RoundRectangle2D card = new RoundRectangle2D.Double(68, 124, 864, 255, 30, 30);
        gc.setColor(alpha(lc, 35));
        gc.setStroke(new BasicStroke(12f));
        gc.draw(card);
        gc.setPaint(new GradientPaint(0, 124, new Color(36, 40, 84, 235), 0, 379, new Color(18, 20, 48, 235)));
        gc.fill(card);
        gc.setColor(alpha(lc, 200));
        gc.setStroke(new BasicStroke(2f));
        gc.draw(card);
        textAt(gc, "// QUESTION " + (qIndex + 1), 100, 152, code(Font.BOLD, 16), lc, 0);

        if (state == State.FEEDBACK && result != 1) {
            drawExplanation(gc, questions.get(qIndex)); // wrong answer: show the correct answer + why
        } else if (questions.get(qIndex).code != null) {
            drawCodeQuestion(gc, questions.get(qIndex), lc);
        } else {
            Font qf = ui(Font.BOLD, 30);
            gc.setFont(qf);
            List<String> lines = wrap(questions.get(qIndex).text, gc.getFontMetrics(), 780);
            double lh = 42;
            double startY = 124 + 255 / 2.0 + 12 - (lines.size() - 1) * lh / 2.0;
            for (int i = 0; i < lines.size(); i++) {
                textAt(gc, lines.get(i), W / 2.0, startY + i * lh, qf, Color.WHITE, 1);
            }
        }
        gc.dispose();

        for (int i = 0; i < 4; i++) drawAnswer(g, i, lc);

        // bottom message
        if (state == State.FEEDBACK) {
            String msg;
            Color mc;
            if (result == 1) {
                msg = "CORRECT!   +" + lastGain;
                mc = new Color(70, 255, 150);
            } else if (result == 2) {
                msg = "TIME'S UP!   Answer: " + shown[correctIdx];
                mc = new Color(255, 190, 60);
            } else {
                msg = "WRONG!   Answer: " + shown[correctIdx];
                mc = new Color(255, 100, 120);
            }
            double s = 1 + Math.max(0, 0.25 - stateTime * 1.2);
            textAt(g, msg, W / 2.0, 612, ui(Font.BOLD, (int) (24 * s)), mc, 1);
            if (result != 1 && stateTime > 0.5) {
                textAt(g, "Click or press SPACE to continue", 932, 660, ui(Font.BOLD, 16),
                        alpha(Color.WHITE, (int) (170 + 80 * Math.sin(frame * 0.12))), 2);
            }
        } else if (streak >= 2) {
            double pl = 0.5 + 0.5 * Math.sin(frame * 0.2);
            textAt(g, "STREAK x" + streak + "  - bonus points!", W / 2.0, 612, ui(Font.BOLD, 22),
                    mix(new Color(255, 150, 40), new Color(255, 230, 90), (float) pl), 1);
        } else {
            textAt(g, "Click an answer or press 1-4   |   lifelines: 5 / 6 / 7", W / 2.0, 612, ui(Font.PLAIN, 17), alpha(Color.WHITE, 120), 1);
        }
        textAt(g, "ESC = menu     M = sound     P = pause", 68, 660, ui(Font.PLAIN, 13), alpha(Color.WHITE, 90), 0);
        drawLifelines(g);

        if (paused) {
            g.setColor(new Color(10, 12, 30, 248));
            g.fillRect(0, 112, W, H);
            textAt(g, "PAUSED", W / 2.0, 330, ui(Font.BOLD, 80), Color.WHITE, 1);
            textAt(g, "Press P to resume", W / 2.0, 400, ui(Font.PLAIN, 22),
                    alpha(Color.WHITE, (int) (150 + 80 * Math.sin(frame * 0.1))), 1);
        }
    }

    /** question text + a code box (for the "what does this print?" questions) */
    void drawCodeQuestion(Graphics2D g, Question qu, Color lc) {
        Font qf = ui(Font.BOLD, 22);
        g.setFont(qf);
        List<String> ql = wrap(qu.text, g.getFontMetrics(), 780);
        double y = 186;
        for (int i = 0; i < ql.size() && i < 2; i++) {
            textAt(g, ql.get(i), 100, y, qf, Color.WHITE, 0);
            y += 28;
        }
        drawCodeBox(g, qu.code, 100, y - 6, 800, lc);
    }

    /** dark "editor" box with line numbers and simple syntax colours; returns its height */
    double drawCodeBox(Graphics2D g, String codeText, double x, double top, double w, Color accent) {
        String[] lines = codeText.split("\n");
        double lh = 24, h = lines.length * lh + 16;
        RoundRectangle2D box = new RoundRectangle2D.Double(x, top, w, h, 14, 14);
        g.setColor(new Color(8, 10, 24, 240));
        g.fill(box);
        g.setColor(alpha(accent, 130));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(box);
        Font cf = code(Font.PLAIN, 18);
        for (int i = 0; i < lines.length; i++) {
            double cy = top + 8 + lh / 2 + i * lh;
            textAt(g, String.valueOf(i + 1), x + 30, cy, code(Font.PLAIN, 14), alpha(Color.WHITE, 70), 2);
            drawCodeLine(g, lines[i], x + 46, cy, cf);
        }
        return h;
    }

    void drawCodeLine(Graphics2D g, String line, double x, double cy, Font f) {
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        Matcher m = TOKEN.matcher(line);
        double px = x;
        while (m.find()) {
            String t = m.group();
            Color c;
            if (t.startsWith("\"")) c = new Color(120, 230, 150);              // strings
            else if (t.startsWith("//")) c = new Color(110, 120, 150);         // comments
            else if (KEYWORDS.contains(t)) c = new Color(255, 120, 200);       // keywords
            else if (Character.isDigit(t.charAt(0))) c = new Color(255, 170, 80); // numbers
            else if (Character.isUpperCase(t.charAt(0))) c = new Color(110, 200, 255); // class names
            else c = new Color(225, 230, 245);
            textAt(g, t, px, cy, f, c, 0);
            px += fm.stringWidth(t);
        }
    }

    Shape star(double cx, double cy, double r) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5, rr = (i % 2 == 0) ? r : r * 0.45;
            double px = cx + Math.cos(a) * rr, py = cy + Math.sin(a) * rr;
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    /** "ACHIEVEMENT UNLOCKED" banner that slides in from the top */
    void drawToast(Graphics2D g) {
        if (toastT < 0) return;
        double in = easeOut(clamp(toastT / 0.4, 0, 1));
        double out = clamp((3.4 - toastT) / 0.4, 0, 1);
        double y = -74 + 86 * Math.min(in, out);
        RoundRectangle2D r = new RoundRectangle2D.Double(W / 2.0 - 210, y, 420, 62, 22, 22);
        g.setColor(alpha(GOLD, 60));
        g.setStroke(new BasicStroke(10f));
        g.draw(r);
        g.setColor(new Color(14, 16, 38, 248));
        g.fill(r);
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(2f));
        g.draw(r);
        g.fill(star(W / 2.0 - 172, y + 31, 17 + 2 * Math.sin(toastT * 8)));
        textAt(g, "ACHIEVEMENT UNLOCKED", W / 2.0 - 138, y + 20, code(Font.BOLD, 12), GOLD, 0);
        textAt(g, toastTitle, W / 2.0 - 138, y + 42, ui(Font.BOLD, 21), Color.WHITE, 0);
    }

    // =====================================================================
    //  ACHIEVEMENTS SCREEN
    // =====================================================================
    void drawAchievements(Graphics2D g) {
        drawBackButton(g);
        drawWaveText(g, "ACHIEVEMENTS", W / 2.0, 72, 58, 6, true, null);
        textAt(g, unlocked.size() + " / " + ACH.length + " unlocked", W / 2.0, 122, ui(Font.BOLD, 18), GOLD, 1);
        for (int i = 0; i < ACH.length; i++) {
            boolean on = unlocked.contains(ACH[i][0]);
            double x = 60 + (i % 2) * 450, y = 150 + (i / 2) * 74;
            RoundRectangle2D rr = new RoundRectangle2D.Double(x, y, 430, 64, 20, 20);
            if (on) {
                g.setColor(alpha(GOLD, 40));
                g.setStroke(new BasicStroke(8f));
                g.draw(rr);
            }
            g.setPaint(new GradientPaint(0, (float) y, new Color(38, 42, 88, 235), 0, (float) (y + 64), new Color(18, 20, 48, 235)));
            g.fill(rr);
            g.setColor(on ? alpha(GOLD, 220) : new Color(255, 255, 255, 45));
            g.setStroke(new BasicStroke(2f));
            g.draw(rr);

            g.setColor(on ? alpha(GOLD, 60) : new Color(255, 255, 255, 18));
            g.fill(new Ellipse2D.Double(x + 12, y + 12, 40, 40));
            if (on) {
                g.setColor(GOLD);
                g.fill(star(x + 32, y + 32, 15));
            } else {
                textAt(g, "?", x + 32, y + 32, ui(Font.BOLD, 24), new Color(255, 255, 255, 80), 1);
            }
            textAt(g, ACH[i][1], x + 66, y + 24, ui(Font.BOLD, 19), on ? Color.WHITE : new Color(255, 255, 255, 120), 0);
            textAt(g, ACH[i][2], x + 66, y + 46, ui(Font.PLAIN, 14), alpha(Color.WHITE, on ? 170 : 90), 0);
        }
        textAt(g, "ESC = back", W / 2.0, 640, ui(Font.PLAIN, 14), alpha(Color.WHITE, 100), 1);
    }

    // =====================================================================
    //  REVIEW SCREEN  (the questions you got wrong)
    // =====================================================================
    void drawReview(Graphics2D g) {
        drawBackButton(g);
        drawWaveText(g, "REVIEW", W / 2.0, 62, 46, 5, false, new Color(255, 170, 60));
        if (missed.isEmpty()) {
            drawWaveText(g, "NO MISTAKES!", W / 2.0, 300, 64, 8, true, null);
            textAt(g, "You did not miss a single question in this game.", W / 2.0, 370, ui(Font.PLAIN, 22), alpha(Color.WHITE, 190), 1);
            textAt(g, "ESC = back", W / 2.0, 640, ui(Font.PLAIN, 14), alpha(Color.WHITE, 100), 1);
            return;
        }
        String[] m = missed.get(reviewPage);
        Color lc = LEVEL_COLORS[level], red = new Color(255, 105, 125), green = new Color(70, 255, 150);

        RoundRectangle2D card = new RoundRectangle2D.Double(68, 108, 864, 474, 30, 30);
        g.setColor(alpha(lc, 35));
        g.setStroke(new BasicStroke(12f));
        g.draw(card);
        g.setPaint(new GradientPaint(0, 108, new Color(36, 40, 84, 238), 0, 582, new Color(18, 20, 48, 238)));
        g.fill(card);
        g.setColor(alpha(lc, 200));
        g.setStroke(new BasicStroke(2f));
        g.draw(card);

        textAt(g, "// MISTAKE " + (reviewPage + 1) + " OF " + missed.size() + "   (" + LEVEL_NAMES[level] + ")", 100, 138, code(Font.BOLD, 16), lc, 0);

        Font qf = ui(Font.BOLD, 23);
        g.setFont(qf);
        List<String> ql = wrap(m[0], g.getFontMetrics(), 780);
        double y = 176;
        for (int i = 0; i < ql.size() && i < 2; i++) {
            textAt(g, ql.get(i), 100, y, qf, Color.WHITE, 0);
            y += 31;
        }
        y += 8;
        if (!m[1].isEmpty()) {
            y += drawCodeBox(g, m[1], 100, y - 12, 800, lc) + 8;
        }

        Font lab = code(Font.BOLD, 15), val = ui(Font.BOLD, 19);
        g.setFont(val);
        FontMetrics vm = g.getFontMetrics();
        textAt(g, "YOUR ANSWER", 100, y + 14, lab, red, 0);
        textAt(g, fit(m[2], vm, 640), 250, y + 14, val, red, 0);
        textAt(g, "CORRECT ANSWER", 100, y + 42, lab, green, 0);
        textAt(g, fit(m[3], vm, 640), 250, y + 42, val, green, 0);
        g.setColor(alpha(GOLD, 70));
        g.fillRect(100, (int) y + 58, 800, 1);
        textAt(g, "WHY?", 100, y + 78, lab, GOLD, 0);
        Font ef = ui(Font.PLAIN, 17);
        g.setFont(ef);
        List<String> el = wrap(m[4], g.getFontMetrics(), 800);
        for (int i = 0; i < el.size() && i < 3; i++) {
            textAt(g, el.get(i), 100, y + 100 + i * 23, ef, Color.WHITE, 0);
        }

        if (missed.size() > 1) {
            drawButton(g, prevBtn, "<  PREVIOUS", new Color(110, 120, 255), hover[17]);
            drawButton(g, nextBtn, "NEXT  >", new Color(110, 120, 255), hover[18]);
        }
        textAt(g, (reviewPage + 1) + " / " + missed.size(), W / 2.0, 623, ui(Font.BOLD, 16), alpha(Color.WHITE, 170), 1);
    }

    /** cuts a text with "..." so it fits into maxW pixels */
    String fit(String s, FontMetrics fm, int maxW) {
        if (fm.stringWidth(s) <= maxW) return s;
        while (s.length() > 1 && fm.stringWidth(s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    /** wrong answer / time-up panel: your answer, the correct answer and a short reason */
    void drawExplanation(Graphics2D g, Question qu) {
        Graphics2D gx = (Graphics2D) g.create();
        setAlpha(gx, (float) Math.min(1, stateTime * 4));

        // the question again, small, so the player remembers what was asked
        Font qf = ui(Font.BOLD, 18);
        gx.setFont(qf);
        List<String> ql = wrap(qu.text, gx.getFontMetrics(), 800);
        double y = 178;
        for (int i = 0; i < ql.size() && i < 2; i++) {
            textAt(gx, ql.get(i), 100, y, qf, alpha(Color.WHITE, 210), 0);
            y += 24;
        }

        Color red = new Color(255, 105, 125), green = new Color(70, 255, 150);
        Font lab = code(Font.BOLD, 15), val = ui(Font.BOLD, 19);
        gx.setFont(val);
        FontMetrics vm = gx.getFontMetrics();

        String mine = (result == 2 || selected < 0) ? "(time ran out)" : shown[selected];
        textAt(gx, "YOUR ANSWER", 100, 232, lab, red, 0);
        textAt(gx, fit(mine, vm, 640), 250, 232, val, red, 0);
        textAt(gx, "CORRECT ANSWER", 100, 258, lab, green, 0);
        textAt(gx, fit(shown[correctIdx], vm, 640), 250, 258, val, green, 0);

        gx.setColor(alpha(GOLD, 70));
        gx.fillRect(100, 273, 800, 1);
        textAt(gx, "WHY?", 100, 292, lab, GOLD, 0);

        Font ef = ui(Font.PLAIN, 17);
        gx.setFont(ef);
        List<String> el = wrap(qu.why, gx.getFontMetrics(), 800);
        for (int i = 0; i < el.size() && i < 3; i++) {
            textAt(gx, el.get(i), 100, 314 + i * 23, ef, Color.WHITE, 0);
        }
        gx.dispose();
    }

    void drawLifelines(Graphics2D g) {
        for (int i = 0; i < 3; i++) {
            Rectangle r = lifeBtn[i];
            boolean used = lifeUsed[i];
            float h = used ? 0f : hover[12 + i];
            float a = used ? 0.3f : (state == State.FEEDBACK ? 0.55f : 1f);
            Graphics2D gg = (Graphics2D) g.create();
            setAlpha(gg, a);
            RoundRectangle2D pill = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 30, 30);
            gg.setColor(alpha(LIFE_COLOR, 35 + (int) (70 * h)));
            gg.fill(pill);
            gg.setColor(alpha(LIFE_COLOR, 170 + (int) (85 * h)));
            gg.setStroke(new BasicStroke(1.8f));
            gg.draw(pill);
            String label = "[" + (5 + i) + "] " + LIFE_LABELS[i];
            textAt(gg, label, r.getCenterX(), r.getCenterY(), ui(Font.BOLD, 14), Color.WHITE, 1);
            if (used) {
                gg.setColor(Color.WHITE);
                gg.setStroke(new BasicStroke(1.5f));
                gg.draw(new java.awt.geom.Line2D.Double(r.x + 14, r.getCenterY(), r.x + r.width - 14, r.getCenterY()));
            }
            gg.dispose();
        }
    }

    // ---- small rounded button used on the menu (align: 0 = left text, 1 = centered) ----
    void drawPill(Graphics2D g, Rectangle r, String label, Color c, float h, int align) {
        RoundRectangle2D pill = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 38, 38);
        g.setColor(alpha(c, 30 + (int) (60 * h)));
        g.fill(pill);
        g.setColor(alpha(c, 150 + (int) (100 * h)));
        g.setStroke(new BasicStroke(2f));
        g.draw(pill);
        textAt(g, label, align == 0 ? r.x + 18 : r.getCenterX(), r.getCenterY(), ui(Font.BOLD, 16), Color.WHITE, align == 0 ? 0 : 1);
    }

    // =====================================================================
    //  NAME SCREEN
    // =====================================================================
    void drawNameScreen(Graphics2D g) {
        drawWaveText(g, "CODE QUEST", W / 2.0, 120, 90, 9, true, null);
        textAt(g, "ENTER YOUR NAME", W / 2.0, 280, ui(Font.BOLD, 32), Color.WHITE, 1);
        Color ac = accent();
        RoundRectangle2D box = new RoundRectangle2D.Double(W / 2.0 - 250, 320, 500, 76, 26, 26);
        g.setColor(alpha(ac, 45));
        g.setStroke(new BasicStroke(12f));
        g.draw(box);
        g.setColor(new Color(22, 25, 58, 240));
        g.fill(box);
        g.setColor(alpha(ac, 220));
        g.setStroke(new BasicStroke(2.5f));
        g.draw(box);
        String shownName = nameBuf.toString() + ((frame / 30) % 2 == 0 ? "_" : " ");
        textAt(g, shownName, W / 2.0 - 250 + 28, 358, code(Font.BOLD, 34), Color.WHITE, 0);
        textAt(g, nameBuf.length() + " / 12", W / 2.0 + 250 - 22, 358, code(Font.PLAIN, 14), alpha(Color.WHITE, 100), 2);
        double pulse = 0.5 + 0.5 * Math.sin(frame * 0.07);
        textAt(g, "Type your name and press ENTER", W / 2.0, 450, ui(Font.PLAIN, 20), alpha(Color.WHITE, (int) (130 + 100 * pulse)), 1);
        textAt(g, "Your name is shown on the leaderboard", W / 2.0, 484, ui(Font.PLAIN, 15), alpha(Color.WHITE, 110), 1);
        if (!playerName.isEmpty()) {
            textAt(g, "ESC = keep \"" + playerName + "\"", W / 2.0, 530, ui(Font.PLAIN, 15), alpha(Color.WHITE, 110), 1);
        }
    }

    // =====================================================================
    //  LEADERBOARD SCREEN
    // =====================================================================
    void drawLeaderboard(Graphics2D g) {
        drawBackButton(g);
        drawWaveText(g, "LEADERBOARD", W / 2.0, 100, 66, 7, true, null);
        textAt(g, "T O P   5   P E R   L E V E L", W / 2.0, 158, code(Font.BOLD, 16), alpha(Color.WHITE, 150), 1);
        for (int i = 0; i < 3; i++) {
            Color c = LEVEL_COLORS[i];
            double x = 55 + i * 310, y = 200, w = 270, h = 380;
            RoundRectangle2D rr = new RoundRectangle2D.Double(x, y, w, h, 28, 28);
            g.setColor(alpha(c, 40));
            g.setStroke(new BasicStroke(12f));
            g.draw(rr);
            g.setPaint(new GradientPaint(0, (float) y, new Color(38, 42, 88, 240), 0, (float) (y + h), new Color(16, 18, 44, 240)));
            g.fill(rr);
            g.setColor(alpha(c, 200));
            g.setStroke(new BasicStroke(2.5f));
            g.draw(rr);
            textAt(g, LEVEL_NAMES[i], x + w / 2, y + 36, ui(Font.BOLD, 24), c, 1);
            g.setColor(alpha(c, 90));
            g.fill(new Rectangle2D.Double(x + 24, y + 62, w - 48, 2));

            List<Entry> b = boards.get(i);
            for (int k = 0; k < BOARD_SIZE; k++) {
                double ry = y + 106 + k * 52;
                Color rc = k == 0 ? GOLD : (k == 1 ? new Color(200, 208, 225) : (k == 2 ? new Color(220, 150, 90) : alpha(Color.WHITE, 150)));
                textAt(g, "#" + (k + 1), x + 24, ry, ui(Font.BOLD, 20), rc, 0);
                if (k < b.size()) {
                    textAt(g, b.get(k).name, x + 70, ry, ui(Font.BOLD, 18), Color.WHITE, 0);
                    textAt(g, String.valueOf(b.get(k).score), x + w - 24, ry, code(Font.BOLD, 18), GOLD, 2);
                } else {
                    textAt(g, "---", x + 70, ry, ui(Font.PLAIN, 18), alpha(Color.WHITE, 70), 0);
                }
            }
        }
        textAt(g, "ESC = back to menu", W / 2.0, 628, ui(Font.PLAIN, 16), alpha(Color.WHITE, 130), 1);
    }

    // ---- name / best score / leaderboard position, shown on WIN and LOSE screens ----
    void drawResultInfo(Graphics2D g) {
        String s = playerName + "   \u2022   BEST: " + best[level];
        if (boardRank >= 0) s += "   \u2022   LEADERBOARD  #" + (boardRank + 1);
        textAt(g, s, W / 2.0, 576, ui(Font.BOLD, 18), alpha(Color.WHITE, 210), 1);
        if (newBest && stateTime > 0.8) {
            double pl = 0.5 + 0.5 * Math.sin(frame * 0.15);
            double cy = state == State.WIN ? 450 : 445;
            textAt(g, "\u2605 NEW HIGH SCORE!", W / 2.0 + 190, cy, ui(Font.BOLD, 20),
                    mix(new Color(255, 170, 40), new Color(255, 240, 120), (float) pl), 0);
        }
    }

    // ---- BACK button (top-left while playing) ----
    void drawBackButton(Graphics2D g) {
        float h = hover[9];
        RoundRectangle2D pill = new RoundRectangle2D.Double(backBtn.x, backBtn.y, backBtn.width, backBtn.height, 20, 20);
        g.setColor(new Color(255, 255, 255, 25 + (int) (50 * h)));
        g.fill(pill);
        g.setColor(new Color(255, 255, 255, 130 + (int) (125 * h)));
        g.setStroke(new BasicStroke(2f));
        g.draw(pill);
        double cx = backBtn.x + backBtn.width / 2.0 + 3 * h, cy = backBtn.y + backBtn.height / 2.0;
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(cx + 10, cy);
        arrow.lineTo(cx - 10, cy);
        arrow.moveTo(cx - 10, cy);
        arrow.lineTo(cx - 2, cy - 8);
        arrow.moveTo(cx - 10, cy);
        arrow.lineTo(cx - 2, cy + 8);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(arrow);
        textAt(g, "BACK", backBtn.x + backBtn.width / 2.0, backBtn.y + backBtn.height + 11, ui(Font.BOLD, 11),
                alpha(Color.WHITE, 150), 1);
    }

    // ---- RANK system ----
    static final Color[] RANK_COLORS = {new Color(180, 190, 210), new Color(120, 220, 160), new Color(90, 200, 255),
            new Color(190, 130, 255), new Color(255, 120, 200), new Color(255, 205, 60)};

    /** returns rank index 0..5 from the number of correct answers */
    int rankIndex(boolean won) {
        if (won) {
            if (correctCount >= 20) return 5;
            if (correctCount >= 18) return 4;
            if (correctCount >= 16) return 3;
            if (correctCount >= 14) return 2;
            return 1;
        }
        if (correctCount >= 12) return 2;
        if (correctCount >= 6) return 1;
        return 0;
    }

    String rankName(int idx) {
        return new String[]{"ROOKIE", "CODER", "PRO CODER", "EXPERT", "MASTER", "LEGEND"}[idx];
    }

    void drawRankPill(Graphics2D g, String prefix, boolean won, double cy, double delay) {
        double t = clamp((stateTime - delay) / 0.5, 0, 1);
        if (t <= 0) return;
        int idx = rankIndex(won);
        Color c = RANK_COLORS[idx];
        String label = prefix + "RANK:  " + rankName(idx);
        Font f = ui(Font.BOLD, 22);
        g.setFont(f);
        double w = g.getFontMetrics().stringWidth(label) + 60;
        double s = easeOutBack(t);
        Graphics2D gp = (Graphics2D) g.create();
        gp.translate(W / 2.0, cy);
        gp.scale(s, s);
        RoundRectangle2D pill = new RoundRectangle2D.Double(-w / 2, -19, w, 38, 38, 38);
        gp.setColor(alpha(c, 45 + (int) (20 * Math.sin(stateTime * 4))));
        gp.fill(pill);
        gp.setColor(c);
        gp.setStroke(new BasicStroke(2.5f));
        gp.draw(pill);
        textAt(gp, label, 0, 0, f, c, 1);
        gp.dispose();
    }

    void drawHud(Graphics2D g, Color lc) {
        drawBackButton(g);
        RoundRectangle2D badge = new RoundRectangle2D.Double(76, 24, 190, 40, 20, 20);
        g.setColor(alpha(lc, 40));
        g.fill(badge);
        g.setColor(lc);
        g.setStroke(new BasicStroke(2f));
        g.draw(badge);
        textAt(g, LEVEL_NAMES[level], 171, 44, ui(Font.BOLD, 18), lc, 1);

        int total = questions.size();
        textAt(g, "QUESTION " + (qIndex + 1) + " / " + total, W / 2.0, 34, ui(Font.BOLD, 19), Color.WHITE, 1);
        double segW = 300.0 / total;
        for (int i = 0; i < total; i++) {
            RoundRectangle2D seg = new RoundRectangle2D.Double(350 + i * segW, 52, segW - 4, 8, 4, 4);
            if (i < qIndex) g.setColor(lc);
            else if (i == qIndex) g.setColor(new Color(255, 255, 255, 150 + (int) (100 * Math.sin(frame * 0.15))));
            else g.setColor(new Color(255, 255, 255, 40));
            g.fill(seg);
        }

        textAt(g, "SCORE", 932, 18, ui(Font.BOLD, 12), alpha(Color.WHITE, 140), 2);
        textAt(g, String.valueOf((int) Math.round(scoreShown)), 932, 42, ui(Font.BOLD, 30), GOLD, 2);
        for (int i = 0; i < maxLives; i++) {
            double hx = 922 - (maxLives - 1 - i) * 26;
            boolean on = i < lives;
            Shape hs = heartAt(hx, 68, on ? 8 * (1 + 0.08 * Math.sin(frame * 0.12 + i)) : 8);
            if (on) {
                g.setColor(new Color(255, 75, 100));
                g.fill(hs);
            } else {
                g.setColor(new Color(255, 255, 255, 60));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(hs);
            }
        }
    }

    void drawTimer(Graphics2D g, Color lc) {
        double ratio = timeLeft / timeMax;
        Color tc = ratio > 0.5 ? lc : (ratio > 0.25 ? new Color(255, 200, 50) : new Color(255, 70, 80));
        RoundRectangle2D bg = new RoundRectangle2D.Double(68, 90, 864, 12, 12, 12);
        g.setColor(new Color(255, 255, 255, 30));
        g.fill(bg);
        Shape old = g.getClip();
        g.clip(bg);
        g.setPaint(new GradientPaint(68, 0, tc, 932, 0, mix(tc, Color.WHITE, 0.35f)));
        g.fill(new Rectangle2D.Double(68, 90, 864 * ratio, 12));
        g.setClip(old);
        if (ratio < 0.25 && state == State.PLAYING) {
            g.setColor(alpha(tc, (int) (40 + 40 * Math.sin(frame * 0.4))));
            g.setStroke(new BasicStroke(8f));
            g.draw(bg);
        }
        textAt(g, (int) Math.ceil(timeLeft) + "s", 932, 114, code(Font.BOLD, 13), tc, 2);
    }

    void drawAnswer(Graphics2D g, int i, Color lc) {
        double p = clamp((cardT - 0.3 - i * 0.12) / 0.5, 0, 1);
        if (p <= 0) return;
        double e = easeOutBack(p);
        Rectangle r = ans[i];
        boolean fb = state == State.FEEDBACK;
        Color base = new Color(30, 34, 72), border = lc;
        boolean glow = false;
        float dim = 1f;
        double pulse = 1;
        if (fb) {
            if (i == correctIdx) {
                base = new Color(18, 105, 62);
                border = new Color(70, 255, 150);
                glow = true;
                pulse = 1 + 0.03 * Math.sin(stateTime * 16);
            } else if (i == selected) {
                base = new Color(125, 28, 50);
                border = new Color(255, 80, 100);
                glow = true;
            } else {
                dim = 0.35f;
            }
        }
        if (hidden[i] && !fb) dim = 0.12f;
        float h = fb ? 0f : hover[3 + i];

        Graphics2D gg = (Graphics2D) g.create();
        setAlpha(gg, (float) p * dim);
        double slide = (1 - e) * (i % 2 == 0 ? -140 : 140);
        gg.translate(r.getCenterX() + slide, r.getCenterY());
        double sc = (1 + 0.04 * h) * pulse;
        gg.scale(sc, sc);
        double w = r.width, hh = r.height;
        RoundRectangle2D rr = new RoundRectangle2D.Double(-w / 2, -hh / 2, w, hh, 24, 24);
        if (glow || h > 0.05) {
            gg.setColor(alpha(border, glow ? 90 : (int) (70 * h)));
            gg.setStroke(new BasicStroke(10f));
            gg.draw(rr);
        }
        gg.setPaint(new GradientPaint(0, (float) (-hh / 2), mix(base, Color.WHITE, 0.08f + 0.1f * h), 0, (float) (hh / 2), base));
        gg.fill(rr);
        gg.setColor(alpha(border, 150 + (int) (100 * h)));
        gg.setStroke(new BasicStroke(2f));
        gg.draw(rr);

        gg.setColor(alpha(border, 225));
        gg.fill(new Ellipse2D.Double(-w / 2 + 18, -19, 38, 38));
        textAt(gg, String.valueOf((char) ('A' + i)), -w / 2 + 37, 0, ui(Font.BOLD, 20), new Color(10, 12, 30), 1);

        Font af = ui(Font.PLAIN, 20);
        gg.setFont(af);
        List<String> lines = wrap(shown[i], gg.getFontMetrics(), (int) (w - 120));
        double lh = 24, y0 = -(lines.size() - 1) * lh / 2.0;
        for (int k = 0; k < lines.size(); k++) {
            textAt(gg, lines.get(k), -w / 2 + 74, y0 + k * lh, af, Color.WHITE, 0);
        }
        textAt(gg, String.valueOf(i + 1), w / 2 - 22, 0, code(Font.PLAIN, 14), alpha(Color.WHITE, 90), 1);
        gg.dispose();
    }

    // =====================================================================
    //  WIN SCREEN
    // =====================================================================
    void drawWin(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect(-60, -60, W + 120, H + 120);

        // rotating light rays
        Graphics2D gr = (Graphics2D) g.create();
        gr.translate(W / 2.0, 190);
        gr.rotate(stateTime * 0.5);
        for (int i = 0; i < 14; i++) {
            gr.rotate(Math.PI * 2 / 14);
            Path2D ray = new Path2D.Double();
            ray.moveTo(0, 0);
            ray.lineTo(-30, -340);
            ray.lineTo(30, -340);
            ray.closePath();
            gr.setPaint(new GradientPaint(0, 0, new Color(255, 215, 80, 80), 0, -340, new Color(255, 215, 80, 0)));
            gr.fill(ray);
        }
        gr.dispose();

        // trophy
        double pop = easeOutBack(Math.min(1, stateTime * 1.2));
        Graphics2D gt = (Graphics2D) g.create();
        gt.translate(W / 2.0, 180 + Math.sin(stateTime * 2.5) * 6);
        gt.scale(Math.max(0.01, pop) * 1.25, Math.max(0.01, pop) * 1.25);
        drawTrophy(gt);
        gt.dispose();

        drawWaveText(g, "YOU WIN!", W / 2.0, 318, 70, 10, true, null);

        // star rating
        int stars = correctCount >= 18 ? 3 : (correctCount >= 14 ? 2 : 1);
        for (int i = 0; i < 3; i++) {
            double t = clamp((stateTime - 0.9 - i * 0.35) / 0.5, 0, 1);
            if (t <= 0) continue;
            double s = easeOutBack(t);
            Graphics2D gs = (Graphics2D) g.create();
            gs.translate(W / 2.0 + (i - 1) * 70, 385);
            gs.rotate((1 - t) * 1.5);
            gs.scale(s, s);
            Shape st = starShape(0, 0, 30, 13);
            if (i < stars) {
                gs.setColor(alpha(GOLD, 70));
                gs.setStroke(new BasicStroke(12f));
                gs.draw(st);
                gs.setPaint(new GradientPaint(0, -30, new Color(255, 240, 150), 0, 30, new Color(255, 170, 20)));
            } else {
                gs.setColor(new Color(255, 255, 255, 45));
            }
            gs.fill(st);
            gs.dispose();
        }

        textAt(g, "SCORE  " + (int) Math.round(scoreShown), W / 2.0, 450, ui(Font.BOLD, 42), GOLD, 1);
        textAt(g, "Correct: " + correctCount + " / " + questions.size() + "      Best streak: " + bestStreak
                + "      Lives left: " + lives, W / 2.0, 492, ui(Font.PLAIN, 19), Color.WHITE, 1);
        drawRankPill(g, LEVEL_NAMES[level] + " CLEARED   \u2022   ", true, 530, 2.0);
        drawResultInfo(g);

        drawButton(g, retryBtn, "PLAY AGAIN", LEVEL_COLORS[level], hover[7]);
        drawButton(g, menuBtn, "MENU", new Color(110, 120, 255), hover[8]);
        drawButton(g, reviewBtn, "REVIEW (" + missed.size() + ")", new Color(255, 170, 60), hover[16]);
    }

    void drawTrophy(Graphics2D g) {
        // handles
        g.setStroke(new BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(235, 170, 35));
        g.draw(new Arc2D.Double(-77, -62, 44, 54, 90, 180, Arc2D.OPEN));
        g.draw(new Arc2D.Double(33, -62, 44, 54, 270, 180, Arc2D.OPEN));
        // cup
        GradientPaint gold = new GradientPaint(-60, -70, new Color(255, 236, 140), 60, 60, new Color(222, 150, 20));
        Path2D cup = new Path2D.Double();
        cup.moveTo(-58, -75);
        cup.lineTo(58, -75);
        cup.curveTo(58, -10, 32, 18, 0, 22);
        cup.curveTo(-32, 18, -58, -10, -58, -75);
        cup.closePath();
        g.setPaint(gold);
        g.fill(cup);
        g.fill(new Rectangle2D.Double(-9, 20, 18, 32));
        // base
        g.setPaint(new GradientPaint(0, 50, new Color(120, 80, 200), 0, 72, new Color(70, 40, 140)));
        g.fill(new RoundRectangle2D.Double(-44, 50, 88, 22, 10, 10));
        // shine + star emblem
        g.setColor(new Color(255, 255, 255, 90));
        g.fill(new Ellipse2D.Double(-46, -68, 14, 56));
        g.setColor(new Color(255, 255, 255, 215));
        g.fill(starShape(0, -38, 20, 8));
    }

    // =====================================================================
    //  LOSE SCREEN
    // =====================================================================
    void drawLose(Graphics2D g) {
        g.setColor(new Color(20, 0, 6, 150));
        g.fillRect(-60, -60, W + 120, H + 120);
        RadialGradientPaint vg = new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), 620f,
                new float[]{0.35f, 1f}, new Color[]{new Color(120, 0, 20, 0), new Color(160, 0, 25, 190)});
        g.setPaint(vg);
        g.fillRect(-60, -60, W + 120, H + 120);

        // broken heart
        double sp = easeOut(clamp((stateTime - 0.3) * 1.4, 0, 1));
        Path2D heart = heartPath(62);
        for (int side = -1; side <= 1; side += 2) {
            Graphics2D gh = (Graphics2D) g.create();
            gh.translate(W / 2.0 + side * 24 * sp, 180 + 14 * sp + Math.sin(stateTime * 3) * 3);
            gh.rotate(side * 0.3 * sp);
            gh.clip(new Rectangle2D.Double(side < 0 ? -200 : 0, -200, 200, 400));
            gh.setPaint(new GradientPaint(0, -62, new Color(255, 70, 90), 0, 62, new Color(150, 10, 40)));
            gh.fill(heart);
            gh.setColor(new Color(255, 255, 255, 70));
            gh.setStroke(new BasicStroke(3f));
            gh.draw(heart);
            gh.dispose();
        }

        // glitch GAME OVER
        long slice = (long) (stateTime * 14);
        Random jr = new Random(slice);
        boolean glitch = (slice % 7) < 2;
        int jx = glitch ? jr.nextInt(15) - 7 : 0;
        int jy = glitch ? jr.nextInt(7) - 3 : 0;
        Font gf = ui(Font.BOLD, 82);
        textAt(g, "GAME OVER", W / 2.0 - 4 - jx, 330 + jy, gf, new Color(0, 255, 255, 170), 1);
        textAt(g, "GAME OVER", W / 2.0 + 4 + jx, 330 - jy, gf, new Color(255, 0, 90, 190), 1);
        textAt(g, "GAME OVER", W / 2.0, 330, gf, Color.WHITE, 1);

        textAt(g, "You reached question " + (qIndex + 1) + " of " + questions.size(), W / 2.0, 395, ui(Font.BOLD, 24),
                new Color(255, 170, 170), 1);
        textAt(g, "SCORE  " + (int) Math.round(scoreShown), W / 2.0, 445, ui(Font.BOLD, 38), GOLD, 1);
        textAt(g, "Correct: " + correctCount + "      Best streak: " + bestStreak, W / 2.0, 482, ui(Font.PLAIN, 19), Color.WHITE, 1);
        drawRankPill(g, "", false, 520, 1.2);
        textAt(g, loseMsg, W / 2.0, 553, code(Font.PLAIN, 16), alpha(Color.WHITE, 190), 1);
        drawResultInfo(g);

        drawButton(g, retryBtn, "TRY AGAIN", new Color(255, 90, 60), hover[7]);
        drawButton(g, menuBtn, "MENU", new Color(110, 120, 255), hover[8]);
        drawButton(g, reviewBtn, "REVIEW (" + missed.size() + ")", new Color(255, 170, 60), hover[16]);
    }

    // =====================================================================
    //  INPUT
    // =====================================================================
    int hoverAt(Point p) {
        switch (state) {
            case MENU:
                for (int i = 0; i < 3; i++) if (cards[i].contains(p)) return i;
                if (lbBtn.contains(p)) return 10;
                if (achBtn.contains(p)) return 15;
                if (nameBtn.contains(p)) return 11;
                break;
            case LEADERBOARD:
                if (backBtn.contains(p)) return 9;
                break;
            case ACHIEVEMENTS:
                if (backBtn.contains(p)) return 9;
                break;
            case REVIEW:
                if (backBtn.contains(p)) return 9;
                if (missed.size() > 1 && prevBtn.contains(p)) return 17;
                if (missed.size() > 1 && nextBtn.contains(p)) return 18;
                break;
            case PLAYING:
                if (backBtn.contains(p)) return 9;
                if (paused) break;
                for (int i = 0; i < 3; i++) if (!lifeUsed[i] && lifeBtn[i].contains(p)) return 12 + i;
                for (int i = 0; i < 4; i++) if (!hidden[i] && ans[i].contains(p)) return 3 + i;
                break;
            case FEEDBACK:
                if (backBtn.contains(p)) return 9;
                break;
            case WIN:
            case LOSE:
                if (retryBtn.contains(p)) return 7;
                if (menuBtn.contains(p)) return 8;
                if (reviewBtn.contains(p)) return 16;
                break;
            default:
                break;
        }
        return -1;
    }

    @Override
    public void mouseMoved(MouseEvent e) {
        hoverIdx = hoverAt(e.getPoint());
        setCursor(hoverIdx >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
    }

    @Override
    public void mouseDragged(MouseEvent e) { mouseMoved(e); }

    @Override
    public void mousePressed(MouseEvent e) {
        int h = hoverAt(e.getPoint());
        if (state == State.FEEDBACK && result != 1 && h != 9) { // click anywhere to continue
            continueFromFeedback();
            return;
        }
        if (h < 0) return;
        switch (state) {
            case MENU:
                if (h < 3) startGame(h);
                else if (h == 10) changeState(State.LEADERBOARD);
                else if (h == 15) changeState(State.ACHIEVEMENTS);
                else if (h == 11) editName();
                break;
            case LEADERBOARD:
            case ACHIEVEMENTS:
                if (h == 9) toMenu();
                break;
            case REVIEW:
                if (h == 9) leaveReview();
                else if (h == 17) reviewMove(-1);
                else if (h == 18) reviewMove(1);
                break;
            case PLAYING:
                if (h == 9) toMenu();
                else if (h >= 3 && h <= 6) answer(h - 3);
                else if (h >= 12 && h <= 14) useLifeline(h - 12);
                break;
            case FEEDBACK:
                if (h == 9) toMenu();
                break;
            case WIN:
            case LOSE:
                if (h == 7) startGame(level);
                else if (h == 8) toMenu();
                else if (h == 16) openReview();
                break;
            default:
                break;
        }
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int k = e.getKeyCode();
        if (state == State.NAME) { // typing a name: letters are handled in keyTyped
            if (k == KeyEvent.VK_ENTER) confirmName();
            else if (k == KeyEvent.VK_BACK_SPACE && nameBuf.length() > 0) nameBuf.setLength(nameBuf.length() - 1);
            else if (k == KeyEvent.VK_ESCAPE && !playerName.isEmpty()) toMenu();
            return;
        }
        if (k == KeyEvent.VK_M) { muted = !muted; return; }
        switch (state) {
            case LEADERBOARD:
                if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_ENTER || k == KeyEvent.VK_L) toMenu();
                break;
            case ACHIEVEMENTS:
                if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_ENTER || k == KeyEvent.VK_A) toMenu();
                break;
            case REVIEW:
                if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_ENTER) leaveReview();
                else if (k == KeyEvent.VK_LEFT) reviewMove(-1);
                else if (k == KeyEvent.VK_RIGHT) reviewMove(1);
                break;
            case MENU:
                if (k == KeyEvent.VK_N) { editName(); skipTyped = true; }
                else if (k == KeyEvent.VK_L) changeState(State.LEADERBOARD);
                else if (k == KeyEvent.VK_A) changeState(State.ACHIEVEMENTS);
                if (k == KeyEvent.VK_1 || k == KeyEvent.VK_NUMPAD1) startGame(0);
                else if (k == KeyEvent.VK_2 || k == KeyEvent.VK_NUMPAD2) startGame(1);
                else if (k == KeyEvent.VK_3 || k == KeyEvent.VK_NUMPAD3) startGame(2);
                break;
            case PLAYING:
                if (k == KeyEvent.VK_P) paused = !paused;
                else if (k == KeyEvent.VK_ESCAPE) toMenu();
                else if (paused) { /* ignore other keys while paused */ }
                else if (k == KeyEvent.VK_5 || k == KeyEvent.VK_NUMPAD5) useLifeline(0);
                else if (k == KeyEvent.VK_6 || k == KeyEvent.VK_NUMPAD6) useLifeline(1);
                else if (k == KeyEvent.VK_7 || k == KeyEvent.VK_NUMPAD7) useLifeline(2);
                else if (k >= KeyEvent.VK_1 && k <= KeyEvent.VK_4) answer(k - KeyEvent.VK_1);
                else if (k >= KeyEvent.VK_NUMPAD1 && k <= KeyEvent.VK_NUMPAD4) answer(k - KeyEvent.VK_NUMPAD1);
                else if (k >= KeyEvent.VK_A && k <= KeyEvent.VK_D) answer(k - KeyEvent.VK_A);
                break;
            case FEEDBACK:
                if (k == KeyEvent.VK_ESCAPE) toMenu();
                else if (k == KeyEvent.VK_ENTER || k == KeyEvent.VK_SPACE) continueFromFeedback();
                break;
            case WIN:
            case LOSE:
                if (k == KeyEvent.VK_ENTER) startGame(level);
                else if (k == KeyEvent.VK_ESCAPE) toMenu();
                else if (k == KeyEvent.VK_R) openReview();
                break;
        }
    }

    @Override public void mouseClicked(MouseEvent e) { }
    @Override public void mouseReleased(MouseEvent e) { }
    @Override public void mouseEntered(MouseEvent e) { }
    @Override public void mouseExited(MouseEvent e) { }
    @Override
    public void keyTyped(KeyEvent e) {
        if (state != State.NAME) return;
        if (skipTyped) { skipTyped = false; return; }
        char c = e.getKeyChar();
        if (nameBuf.length() < 12 && (Character.isLetterOrDigit(c) || c == ' ' || c == '_' || c == '-')) nameBuf.append(c);
    }
    @Override public void keyReleased(KeyEvent e) { }

    // =====================================================================
    //  MAIN
    // =====================================================================
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Code Quest - The Ultimate Java Challenge");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            CodeQuest game = new CodeQuest();
            frame.setContentPane(game);
            frame.pack();
            frame.setResizable(false);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            game.requestFocusInWindow();
        });
    }
}
