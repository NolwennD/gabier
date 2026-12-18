# Improving Java with gabier: the problem each move solves

`gabier help guide` prints this page from the installed cli, with no clone of the repository, and `gabier help
--for="<what you want to do>"` gives the one to three entries below that answer a task, with their command.

You have a piece of Java and a problem with it: a string built with `+`, a cast after an `instanceof`, a loop on an
index, a condition to turn round. Find the situation below; each entry says what jdtls (the Java language server behind
gabier) can do about it, how to ask, what it looks like, and what it cannot do. What jdtls does not offer is said too,
as **by hand**, so that you do not look for it.

Every entry has the same lines, one per question:

- `Words:` what a person says about the problem, on one line.
- `Ask:` the command or the action that solves it, or `By hand:` when gabier has none.
- `Before:` and `After:` the code, when there is code to show.
- `Limits:` when it does not work, and what to do then.

Three ways to ask, from the widest to the narrowest:

- `gabier cleanup --dry-run <file> <cleanup>...` rewrites **every** place of a whole file that a clean-up of jdtls can
  rewrite. `--dry-run` shows the diff and writes nothing; leave it out to write. Clean-ups are applied in the order
  given. The identifiers are in `gabier help cleanup`.
- `gabier actions <file> <line>:<column> <line>:<column>` lists what jdtls offers on a range (a point is the same
  position twice), and `gabier apply-action [--dry-run] <file> <line>:<column> <line>:<column> "<title>"` applies
  **one** of them, at that place only. The title is the key, the number of the list changes from one call to the next.
- a command of gabier (`extract-variable`, `inline`, `rename`...) when `gabier actions` ends a line with `-> gabier
  <command>`: it takes the name you want, where `apply-action` takes the name jdtls guesses.

Run `gabier diagnostics <file>` after a change that crosses a file boundary, or when the language level of the project
may not allow what was written (a text block needs Java 15, a pattern in `instanceof` 16, a pattern in `switch` 21).

## Situations met while working on gabier

### A concatenation that is not only literals

Words: string concatenation, plus signs, json string, calls and quotes, cleanup says nothing to change

Ask: `gabier actions <file> <line>:<column> <line>:<column>` on a point of the concatenation, then `gabier apply-action
<file> <line>:<column> <line>:<column> "Use 'String.format' for string concatenation"`. jdtls also offers these
titles: `Use 'StringBuilder' for string concatenation` and `Use 'MessageFormat' for string concatenation`. It offers no
text block for this one.

Before:

```java
return "{\"name\":" + Json.quote(name) + ",\"summary\":" + Json.quote(summary) + "}";
```

After `String.format`:

```java
return String.format("{\"name\":%s,\"summary\":%s}", Json.quote(name), Json.quote(summary));
```

Limits: `stringConcatToTextBlock` rewrites a concatenation of three or more string literals and nothing else, so
`gabier cleanup --dry-run <file> stringConcatToTextBlock` answers `nothing to change` here. `String.format` puts the
whole expression on one line: the formatter, or a hand-written text block filled in by `formatted(...)`, makes it
readable again. The actions appear when the position is on the concatenation; on a range that holds all of it, jdtls
offers an extraction and a `try/catch` instead.

### Change one place, not the whole file

Words: only this one, not everywhere, one place, one method, a clean-up changed too much, apply to a range

Ask: `gabier actions <file> <line>:<column> <line>:<column>` on the place, then `gabier apply-action --dry-run <file>
<line>:<column> <line>:<column> "<title>"` with the title of the action. A clean-up and an action often do the same
rewrite; the clean-up does it everywhere, the action where you point.

Before (two concatenations of literals, the second must stay as it is):

```java
String a = "one\n" + "two\n" + "three\n";
String b = "four\n" + "five\n" + "six\n";
```

After `gabier apply-action <file> <line>:<column> <line>:<column> "Convert String concatenation to Text Block"`, with
the position on the first concatenation:

```java
String a = """
    one
    two
    three
    """;
String b = "four\n" + "five\n" + "six\n";
```

Limits: the title is the text of jdtls, so read it in `gabier actions`; a title that the range does not offer is refused
(`editing-no-such-code-action`). Not every clean-up has an action for one place: when `gabier actions` lists none, the
clean-up is the only way, and it changes the whole file, so read the `--dry-run` diff first.

### Rename a component of a record

Words: record component, rename a record field, record accessor, rename a parameter of a record

Ask: `gabier rename --dry-run <file> <line>:<column> <new-name>` with the position on the component in the header of the
record, on its accessor (the name in an explicit `label()`, or a call `mark.label()`) or on the parameter of an explicit
canonical constructor, then `gabier diagnostics <file>`.

Before:

```java
record Mark(String label, int rank) {
    public String label() {
        return label.trim();
    }

    String show() {
        return label + rank;
    }
}
```

After `gabier rename Mark.java <line>:<column> caption`, with the position on `label` in the header:

```java
record Mark(String caption, int rank) {
    public String caption() {
        return caption.trim();
    }

    String show() {
        return caption + rank;
    }
}
```

Limits: the component, its accessor, the calls of the accessor, `this.label` and the uses by simple name in a compact
or an explicit canonical constructor are renamed, from any of the positions above, in every file. An explicit
accessor stays the accessor of the component: `label()` becomes `caption()`. For some names jdtls leaves the uses
by simple name unrenamed (seen on jdtls 1.64.0 with a component named `file`, in the body of a compact constructor,
where the header and the calls of the accessor are renamed; the same for the field of a class named `file` on jdtls
1.63.0, so it is not about records) and the file no longer compiles: run `gabier diagnostics` on every file of the
record.

### The package of one source set

Words: rename a package, move package, tests keep the old package, two source folders, src/test/java, package line

Ask: `gabier rename <file> <line>:<column> <new-name>` with the position on the name in the `package` line of a file of
the package, the whole new name. Then the same for a file of the package in the other source set.

Before (the package `demo.app` has classes in `src/main/java` and in `src/test/java`):

```text
src/main/java/demo/app/Greeter.java      package demo.app;
src/test/java/demo/app/GreeterTest.java  package demo.app;
```

After `gabier rename src/main/java/demo/app/Greeter.java 1:14 demo.shop`, only the main source set moved:

```text
src/main/java/demo/shop/Greeter.java     package demo.shop;
src/test/java/demo/app/GreeterTest.java  package demo.app;   (now imports demo.shop.Greeter)
```

Limits: jdtls renames the package in the source folder of the file only. The same package in the tests is a second call,
on a file of that source set. Sub-packages keep their names. `module-info.java`, string literals and build files are
text edits that gabier does not do. See `gabier help rename`.

### An import that takes long, or jdtls that is slow to start

Words: jdtls is slow to start, the import takes long, first command waits, pin the jdk, keep the cache between starts

Ask: `gabier status` says what jdtls is importing and, once ready, which JDK each project is bound to and who chose it.
**JDK**: name it in the project (`java.configuration.runtimes` in `.vscode/settings.json`, `java` in `mise.toml` or
`java=` in `.sdkmanrc`), so that jdtls does not pick one and then build again, and start the daemon with the same
`JAVA_HOME` each time: another JDK throws the kept workspace away. **Maven**: for a plugin that installs or builds a
front end, see "An import that is slow because a Maven plugin runs". **Gradle**: nothing to do for the plugins that
install Node (`com.github.node-gradle.node`, `org.siouan.frontend-jdk17` or `-jdk21`), an import runs none of their
tasks, unless the build lists one in `eclipse.synchronizationTasks` or `eclipse.autoBuildTasks`: take it out.
**Caches**: already kept from one start to the next, the workspace of each project and the indexes of the libraries in
`~/.cache/gabier` (`GABIER_CACHE` moves it), and the downloads of the build in `~/.m2` or `~/.gradle`. In a container or
a CI, keep those folders, and the project at the same path. `GABIER_IDLE_TIMEOUT` (in minutes, 60 by default, `0` for
never) is how long an unused daemon stays up, with jdtls and the Gradle daemon it started. With `buildSrc` or a build
logic of its own, `org.gradle.caching` set to `true` in `gradle.properties` lets another checkout take its compiled
classes from the build cache.

Limits: the first start of a project imports it in full: the workspace counts from the next start, and the shared
indexes shorten the first `references` or `rename`, not the import. A workspace is kept only when the daemon ends
cleanly, so stop it rather than kill it. The daemon reads these settings and variables when it starts: after a change,
stop it (the next command starts one). See `gabier help status`.

### An import that is slow because a Maven plugin runs

Words: maven plugin runs at import, frontend-maven-plugin, corepack, npm at import, front end installed or built, m2e

Ask: two ways to keep jdtls from running the goals of a plugin at import, and the first leaves the `pom.xml` as it is.
In `.vscode/settings.json`, give jdtls a lifecycle mapping that ignores them:
`"java.configuration.maven.lifecycleMappings": "config/m2e/mapping.xml"`, a path read against the folder of the project,
then stop the daemon and start it again (the next command starts one). Or, in the `pom.xml`, a profile that only m2e
activates (`<activation><property><name>m2e.version</name></property></activation>`) and that sets what skips them.
For `frontend-maven-plugin` with corepack, ignore `install-node-and-corepack` (the import runs it) and `corepack`,
`pnpm`, `yarn`, `npm`, `npx` and any other goal of the `pom.xml` (the build runs them): the front end is then neither
installed nor built. In the profile, set `skip.installnodecorepack`, `skip.corepack`, `skip.pnpm`, `skip.yarn`,
`skip.npm` and `skip.npx` to `true`.

Before (a plugin describes its goals as to be run, so the import runs them):

```xml
<plugin>
  <groupId>com.github.eirslett</groupId><artifactId>frontend-maven-plugin</artifactId>...
</plugin>
```

After, `config/m2e/mapping.xml`:

```xml
<lifecycleMappingMetadata><pluginExecutions><pluginExecution>
  <pluginExecutionFilter><groupId>com.github.eirslett</groupId><artifactId>frontend-maven-plugin</artifactId>
    <versionRange>[0,)</versionRange><goals><goal>install-node-and-corepack</goal><goal>corepack</goal>
    <goal>pnpm</goal><goal>yarn</goal><goal>npm</goal><goal>npx</goal></goals></pluginExecutionFilter>
  <action><ignore/></action>
</pluginExecution></pluginExecutions></lifecycleMappingMetadata>
```

Limits: the mapping of the project wins over the one the plugin ships. The executions run in the build that follows the
import, a moment after jdtls is ready, and the settings are read when jdtls starts, on a kept workspace too, so a change
counts after the daemon is stopped and started again. `java.configuration.maven.defaultMojoExecutionAction` (`execute`
or `ignore`) is what jdtls does with an execution that nothing describes; `userSettings` and `globalSettings` are the
files of settings of Maven. A setting that is not text is left out and shown as a warning by `gabier status`. See
`gabier help status`.

## The language: clean-ups of jdtls

These are the 19 identifiers of `gabier help cleanup`. Each rewrites every place of the file it applies to. A clean-up
that finds nothing answers `nothing to change`. Where the entry says what Java it needs, the project must be at that
level or later; `gabier diagnostics` shows the errors if it is not.

### A string built from literals with `+` and line breaks

Words: string concatenation into a text block, text blocks, make a text block, use a text block, multi-line string

Ask: `gabier cleanup --dry-run <file> stringConcatToTextBlock`

Before:

```java
return "Hello, \"world\"!\n" + "Welcome to demo.\n" + "Bye.\n";
```

After:

```java
return """
    Hello, "world"!
    Welcome to demo.
    Bye.
    """;
```

Limits: only a concatenation of three or more string literals; a concatenation of two is left alone, and so is one that
holds a call or a variable (`"{" + quote(x) + "}"`): see the first entry for those. Java 15 or later. Every place of the
file is rewritten; for one place, see "Change one place, not the whole file".

### A cast right after an `instanceof`

Words: instanceof then cast, pattern matching, instanceof pattern, remove the cast, type test and cast

Ask: `gabier cleanup --dry-run <file> instanceofPatternMatch`

Before:

```java
if (o instanceof String) {
    String s = (String) o;
    return s.trim();
}
```

After:

```java
if (o instanceof String s) {
    return s.trim();
}
```

Limits: Java 16 or later. It acts when the tested variable is cast to the tested type right after the test.

### A chain of `instanceof` tests

Words: if else if instanceof, type switch, pattern switch, many instanceof, dispatch on the type of an object

Ask: `gabier cleanup --dry-run <file> useSwitchForInstanceofPattern`

Before:

```java
if (o instanceof String s) {
    return "s" + s;
} else if (o instanceof Integer i) {
    return "i" + i;
} else {
    return "?";
}
```

After:

```java
return switch (o) {
    case String s -> "s" + s;
    case Integer i -> "i" + i;
    case null, default -> "?";
};
```

Limits: Java 21 or later. The tests must already bind a variable (`o instanceof String s`): on a chain of plain
`instanceof` tests give `instanceofPatternMatch` first, then this one, in that order, in one call. The result has a
`case null`, which the chain did not have: a `null` that used to fall in the last `else` still does.

### A `switch` statement that only assigns or returns

Words: switch expression, break at the end of each case, arrow case, switch that sets a variable, old switch

Ask: `gabier cleanup --dry-run <file> switchExpression`, or for one `switch`: `gabier apply-action <file>
<line>:<column> <line>:<column> "Convert to switch expression"` with the position on the `switch` keyword.

Before:

```java
int r;
switch (d) {
    case 1:
        r = 10;
        break;
    case 2:
        r = 20;
        break;
    default:
        r = 0;
}
```

After:

```java
int r = switch (d) {
    case 1 -> 10;
    case 2 -> 20;
    default -> 0;
};
```

Limits: Java 14 or later. The cleanup rewrote the assignment shape above when this guide was written, and the action
also rewrote a `switch` whose cases all `return`; other shapes may be left alone, so read the `--dry-run` diff.

### An anonymous class with one method

Words: anonymous class to lambda, new Runnable, new Comparator, inner class with one method, functional interface

Ask: `gabier cleanup --dry-run <file> lambdaExpressionFromAnonymousClass`, or for one class: the action `Convert to
lambda expression`, with the position on the class name after `new`.

Before:

```java
Runnable r = new Runnable() {
    public void run() {
        System.out.println("x");
    }
};
```

After:

```java
Runnable r = () -> System.out.println("x");
```

Limits: only an interface with a single abstract method, and a body that does not need the anonymous class itself (a
`this`, a field or a second method of it). The opposite is the action `Convert to anonymous class creation`, with the
position on the arrow of a lambda.

### A lambda that only calls a method

Words: method reference, lambda to method ref, s -> s.length(), simplify lambda, return in a lambda block

Ask: `gabier cleanup --dry-run <file> lambdaExpression`

Before:

```java
Function<String, Integer> f = s -> {
    return s.length();
};
Function<String, Integer> g = s -> Integer.valueOf(s);
```

After:

```java
Function<String, Integer> f = String::length;
Function<String, Integer> g = Integer::valueOf;
```

Limits: a lambda that does more than call one method is left alone. Java 8 or later.

### A method that overrides and has no `@Override`

Words: missing override annotation, add @Override, implements without annotation

Ask: `gabier cleanup --dry-run <file> addOverride`

Before:

```java
public void run() {
```

After:

```java
@Override
public void run() {
```

Limits: it acts on methods that override or implement a method of a type jdtls can resolve.

### A javadoc `@deprecated` with no annotation

Words: deprecated tag, add @Deprecated, javadoc says deprecated

Ask: `gabier cleanup --dry-run <file> addDeprecated`

Before:

```java
/** @deprecated use other */
int old() {
```

After:

```java
/** @deprecated use other */
@Deprecated
int old() {
```

Limits: it acts on a declaration whose javadoc has the tag and which has no annotation.

### A resource closed by hand in a `finally`

Words: try with resources, close in finally, reader close, BufferedReader, stream not closed, auto closeable

Ask: `gabier cleanup --dry-run <file> tryWithResource`

Before:

```java
BufferedReader reader = new BufferedReader(new FileReader(path));
try {
    return reader.readLine();
} finally {
    reader.close();
}
```

After:

```java
BufferedReader reader = new BufferedReader(new FileReader(path));
try (reader) {
    return reader.readLine();
}
```

Limits: Java 9 or later for the `try (reader)` form, which needs a variable that is not assigned again. Read the diff of
a `finally` that does more than close the resource.

### A constant compared with `equals` on the wrong side

Words: yoda equals, null pointer on equals, "x".equals(s), s.equals("x"), string comparison with null

Ask: `gabier cleanup --dry-run <file> invertEquals`

Before:

```java
return s.equals("x");
```

After:

```java
return "x".equals(s);
```

Limits: it acts on `equals` called on a variable with a literal argument. It changes what happens when `s` is `null`
(no exception any more): that is the point, and it can hide a bug that used to show.

### Parameters and locals that are never assigned again

Words: final parameters, add final, final locals, immutability, make variables final

Ask: `gabier cleanup --dry-run <file> addFinalModifier`

Before:

```java
boolean same(String s) {
    int count = 1;
```

After:

```java
boolean same(final String s) {
    final int count = 1;
```

Limits: every parameter and every local variable of the file that is never assigned again gets `final`: the diff is
wide, read it before writing.

### Fields used without `this.`

Words: qualify field access, add this, this dot field, unqualified field

Ask: `gabier cleanup --dry-run <file> qualifyMembers`

Before:

```java
return count + name.length();
```

After:

```java
return this.count + this.name.length();
```

Limits: instance fields and methods used by their simple name inside the class; static members are
`qualifyStaticMembers`.

### Static members used without the class name

Words: qualify static call, add class name, static import look, call rate() instead of D.rate()

Ask: `gabier cleanup --dry-run <file> qualifyStaticMembers`

Before:

```java
return D.rate() + rate();
```

After:

```java
return D.rate() + D.rate();
```

Limits: it acts on a static member used by its simple name.

### An unused lambda parameter

Words: unused parameter, underscore, unnamed variable, lambda argument never read

Ask: `gabier cleanup --dry-run <file> renameUnusedLocalVariables`

Before:

```java
l.forEach(s -> System.out.println("x"));
```

After:

```java
l.forEach(_ -> System.out.println("x"));
```

Limits: Java 22 or later (`_` is an unnamed variable only from there). It rewrites what the compiler reports as unused:
on a file with an unused local variable (`int x = 1;`) next to the lambda, only the lambda parameter was renamed when
this guide was written. To remove an unused local, use the fix that `gabier actions` lists on the warning.

### Modifiers that the language already gives

Words: redundant modifier, public in an interface, abstract in an interface, modifier the language gives

Ask: `gabier cleanup --dry-run <file> redundantModifiers`

Before:

```java
interface I {
    public abstract void m();
}
```

After:

```java
interface I {
    void m();
}
```

Limits: only modifiers that the language already implies, such as `public abstract` on the method of an interface.

### A `super()` call with no argument

Words: redundant super call, explicit super in a constructor, call the default parent constructor

Ask: `gabier cleanup --dry-run <file> redundantSuperCall`

Before:

```java
C() {
    super();
}
```

After:

```java
C() {
}
```

Limits: only a `super()` with no argument as the first statement of a constructor.

### An `else if` that repeats the opposite of the `if`

Words: redundant else if, else if not x, condition that is always true in the else, dead condition

Ask: `gabier cleanup --dry-run <file> redundantIfCondition`

Before:

```java
if (x) {
    one();
} else if (!x) {
    two();
}
```

After:

```java
if (x) {
    one();
} else {
    two();
}
```

Limits: the condition must be the exact opposite of the one tested before, with no side effect. The `else { if (!x) {`
form becomes `else { {`: tidy the empty block by hand.

### An `if` / `else` whose `else` repeats the tested constant

Words: redundant comparison, if not equal then else same value, return the variable or the constant, useless if else

Ask: `gabier cleanup --dry-run <file> redundantComparisonStatement`

Before:

```java
if (i != 123) {
    return i;
} else {
    return 123;
}
```

After:

```java
return i;
```

The same goes for two assignments of one variable, `if (i != 123) { r = i; } else { r = 123; }`, which becomes
`r = i;`: when the test fails, `i` is `123`, so the `else` branch gives what `i` gives anyway.

Limits: both branches are needed (a lone `if (i != 0) { i = 0; }` is left alone), and the `else` must give exactly the
constant that the test excludes. It was observed with `!=` and an integer constant; `gabier cleanup --dry-run` shows
what it does with another shape.

### The end of a block that repeats the code after it

Words: duplicated return, same return twice, redundant return at the end of an if, code repeated after the block

Ask: `gabier cleanup --dry-run <file> redundantFallingThroughBlockEnd`

Before:

```java
if (0 < i) {
    f();
    return i + 10;
}
return i + 10;
```

After:

```java
if (0 < i) {
    f();
}
return i + 10;
```

Limits: the last statement of the block must be the same as the code that follows the block, which the block would
reach anyway. A `break`, a `continue` or a bare `return` at the end of a block, on its own, is not what it removes:
those shapes answered `nothing to change`.

## The language: one place, with `gabier actions`

These rewrites of jdtls have no clean-up, or are better used on one place. Ask `gabier actions <file> <line>:<column>
<line>:<column>` with the position on the construct (the keyword `for`, `switch`, `new`, the name of a variable), then
apply the title with `gabier apply-action`.

### An index loop that only reads the elements

Words: for each, enhanced for, for loop with i, loop over a list, loop over an array, remove the index

Ask: the action `Convert to enhanced 'for' loop` on the `for` keyword.

Before:

```java
for (int i = 0; i < names.size(); i++) {
    System.out.println(names.get(i));
}
```

After:

```java
for (String name : names) {
    System.out.println(name);
}
```

Limits: the index must only be used to read the element; a loop that uses `i` for something else is not offered.

### A type the right side already says

Words: var, local variable type inference, repeated type, String text = "abc"

Ask: the action `Change type of '<name>' to 'var'` with the position on the name of the variable.

Before:

```java
String text = "abc";
```

After:

```java
var text = "abc";
```

Limits: Java 10 or later.

### A lambda whose body is a block, or an expression

Words: lambda body to block, lambda body to expression, add braces to a lambda

Ask: the action `Change body expression to block`, with the position on the arrow of the lambda.

Before:

```java
Runnable q = () -> System.out.println("q");
```

After `Change body expression to block`:

```java
Runnable q = () -> {
    System.out.println("q");
};
```

Limits: one place at a time. The way back, from a block body to an expression, is the clean-up `lambdaExpression`,
which also turns the lambda into a method reference when it can.

### A class that only holds values

Words: record, data class, immutable class with fields and accessors, convert class to record

Ask: not seen. jdtls 1.63.0 has a proposal for it in its source, but `gabier actions` listed nothing on the name of a
class with `private final` fields, a constructor that assigns them and one accessor each.

Before / After: not shown.

Limits: by hand: write the `record`, delete the class body that the record gives (fields, constructor, accessors,
`equals`, `hashCode`, `toString`), then `gabier diagnostics` on every file that used the class.

## The structure of the code

jdtls 1.63.0 wires these structure moves, as refactorings that `gabier actions` lists: extract (variable, field, method,
constant), inline, introduce parameter, make static, change signature, surround with `try/catch`, convert an anonymous
class and a lambda to each other, invert conditions, invert a local variable, `for` to enhanced `for`, and `var` to the
type and back. The moves of the next entries that say "by hand" are not offered by jdtls (see the last entry for why).

### An expression used twice, or too long to read

Words: extract variable, name an expression, repeated expression, long condition, magic value

Ask: `gabier extract-variable [--dry-run] <file> <line>:<column> <line>:<column> <name>`; for a field,
`extract-field`; for a value that depends on no local, `extract-constant`.

Before:

```java
if (names.size() > limit && names.size() < max) {
```

After `extract-variable` with the name `count` on the first `names.size()`:

```java
int count = names.size();
if (count > limit && names.size() < max) {
```

Limits: the selection must be an expression; `gabier help extract-variable` lists the refusals. The command replaces the
selected expression only: the action `Extract to local variable (replace all occurrences)` of `gabier actions` is linked
to it, and to replace every occurrence it is applied with `gabier apply-action`.

### Statements that deserve a name

Words: extract method, long method, split a method, pull code out, move block to a method

Ask: `gabier extract-method [--dry-run] <file> <line>:<column> <line>:<column> <name>`

Limits: the selection must be whole statements or an expression; `gabier help extract-method` lists the refusals.

### A call that hides what it does

Words: inline method, inline variable, remove a wrapper, replace by its body, one use only

Ask: `gabier inline [--dry-run] <file> <line>:<column>`

Limits: on the declaration of a method or a constant every use is inlined; on one use, that use only. See `gabier help
inline`. `gabier actions` lists `Make Static` with no command: jdtls gives it the kind of the inlining, and it is not an
inline; apply it with `gabier apply-action`.

### A condition to turn round

Words: invert condition, negate, not, de morgan, a and b to not a or not b, flip a boolean

Ask: the action `Invert conditions` with the position on the condition (the `if (...)` parentheses or the operands).

Before:

```java
if (a && b) {
    return true;
}
```

After:

```java
if (!a || !b) {
    return true;
}
```

Limits: it negates the expression and does nothing else. The two branches of the `if` are not swapped, so the meaning
of the program changes: turn the branches round by hand, or negate an expression you meant to negate (a return value, a
variable). To flip a boolean variable instead, see the next entry.

### A boolean variable that reads the wrong way

Words: invert a boolean variable, rename and negate a flag, ready becomes notReady, flip the meaning of a boolean

Ask: the action `Invert local variable`, with the position on the name of the variable at its declaration.

Before:

```java
boolean ready = true;
if (ready) {
    System.out.println(text);
}
```

After:

```java
boolean notReady = false;
if (!notReady) {
    System.out.println(text);
}
```

Limits: the declaration, the value and every use in the method change together, so the program means the same. The new
name is the one jdtls chooses (`notReady`): rename it afterwards with `gabier rename`.

### An `if` whose branches must trade places

Words: invert if, swap then and else, flip the branches, guard clause, early return

By hand: invert the condition with `Invert conditions` (previous entry), then swap the two blocks, and run `gabier
diagnostics`. jdtls does not offer the JDT UI quick assist that does both in one step.

Limits: see "What jdtls does not offer".

### `if (c) return a; else return b;`

Words: return conditional, return a boolean directly, if return else return, ternary

By hand: `return c ? a : b;`, or for booleans `return c;`.

Limits: see "What jdtls does not offer".

### Conditions to join or to split

Words: join conditions, combine two ifs, split conditions, merge nested ifs, if and and, if or or, if else to switch

By hand: `if (a) { if (b) { x(); } }` is `if (a && b) { x(); }`, and the reverse; an `if` / `else if` chain on one
value is a `switch` (`useSwitchForInstanceofPattern` does it for a chain of `instanceof` tests only).

Limits: see "What jdtls does not offer". The one exception: after a dead-code fix on `a && false`, jdtls also offers the
split of the `&&` or `||`; it is not offered anywhere else.

### An `else` after a `return`

Words: unnecessary else, else after return, else after throw, flatten

By hand: remove the `else` and its braces, move the block after the `if`.

Limits: jdtls has a fix for it, but only as a compiler problem (`unnecessaryElse`), and the compiler preference that
turns the problem on is off by default, so `gabier diagnostics` does not report it and `gabier actions` does not list a
fix.

## The commands for a task you can name

These tasks are not an improvement of a piece of code but a command that gabier has. Each entry is named after the task
and gives the command, observed on a small project, so that an agent edits through jdtls and not through the text.

### A name to change everywhere

Words: rename a symbol, a method, a class, a field or a variable, change a name everywhere, refactor a name

Ask: `gabier rename --dry-run <file> <line>:<column> <new-name>` with the position on the name (1-based), or
`gabier rename --token <file> <identifier> <new-name>`; then without `--dry-run`, and `gabier diagnostics <file>`.

Before (`Main.java` calls `greeter.greet("world")`):

```java
String greet(String name) {
```

After `gabier rename src/main/java/demo/Greeter.java 8:12 welcome`:

```java
String welcome(String name) {
```

and the call in `Main.java` is now `greeter.welcome("world")`: the files that refer to the name are rewritten too.

Limits: the position must be on a symbol (`language-server-no-such-symbol` otherwise). Text that is not code (a string
literal, a build file, `module-info.java`) is not renamed, and the name of a module in its `module` line is refused as
`language-server-request-failed` (jdtls fails on it): edit that line, and the `requires` that name it, as text. A record
component and a package have their own entries: "Rename a component of a record" and "The package of one source set".
See `gabier help rename`.

### Imports that are missing, unused or out of order

Words: organize or fix imports, unused imports, missing import, import order, sort imports, star import, remove imports

Ask: `gabier organize-imports --dry-run <file>`, then without `--dry-run`.

Before:

```java
import java.util.List;
import java.util.ArrayList;
import java.io.File;
```

After (`File` is not used):

```java
import java.util.ArrayList;
import java.util.List;
```

Limits: it writes the imports as the project writes them: the order and the star threshold come from its
`.settings/org.eclipse.jdt.ui.prefs` or `.vscode/settings.json` (`gabier status` shows what is followed, and a warning
says when the two files disagree), and from the defaults of jdtls (groups `java`, `javax`, `org`, `com`, a star import
from 99 imports) for what they do not set. A type that jdtls cannot resolve cannot be imported, and a file whose
imports it cannot resolve loses them: run `gabier diagnostics <file>` first. To import one type that is missing, see
"A compiler error that jdtls has a fix for". See `gabier help organize-imports`.

### Parameters, their types or the return type of a method to change

Words: change signature, change return type, type of a parameter, add or remove parameters, new argument in every call

Ask: `gabier change-signature --dry-run <file> <line>:<column> <parameter>...` with the position on the declaration of
the method and the whole new list, one word per parameter: its name to keep it, `"<type> <name>"` to give it another
type, `"<type> <name>=<value>"` to add one; `--return-type=<type>` for another return type; then without `--dry-run`,
and `gabier diagnostics`.

Before (`Checkout.java` calls `pricing.price(2, 30)`):

```java
int price(int quantity, int unit);
```

After `gabier change-signature src/main/java/demo/Pricing.java 4:9 unit quantity "int discount=0"`:

```java
int price(int unit, int quantity, int discount);
```

and the call in `Checkout.java` is now `pricing.price(30, 2, 0)`: the implementations of the method follow too. From
the method as it was, `--return-type=long` with the list `"long quantity" unit` gives:

```java
long price(long quantity, int unit);
```

Limits: the method is changed where it is first declared (one that implements or overrides another is refused). The
overrides take the new types, one that had a narrower return type too. A new type does not rewrite the arguments, the
uses in the bodies, the `return` statements nor the uses of the result. The change is written even when the code no
longer compiles (a removed parameter that is still used, a method reference, a value that no longer fits its new type),
so run `gabier diagnostics` on every file of the project afterwards. A parameter keeps its name: `gabier rename` gives
it another one. See `gabier help change-signature`.

### A field that needs another type

Words: change the type of a field, change a field type, declared type of a field, retype a field

By hand: write the new type in the declaration of the field, then run `gabier diagnostics` on every file of the
project: gabier has no command for it. Where a value no longer fits the field, `gabier actions` on that value offers
`Change type of '<field>' to '<type>'`, which `gabier apply-action` applies.

Before (the error is on `more`):

```java
private int quantity;

void add(long more) {
    quantity = more;
}
```

After `gabier apply-action src/main/java/demo/Order.java 7:20 7:24 "Change type of 'quantity' to 'long'"`:

```java
private long quantity;
```

Limits: the title is offered on a type mismatch only, not on the declaration of the field. It changes the declaration:
the getters and the other uses that no longer fit are yours to fix. `change-signature` changes the types of a method
only.

### A method or a static member that belongs in another class

Words: move methods to a new class, move a method to another class, move a static method or a constant, split a class

Ask: `gabier move-static-member --dry-run <file> <line>:<column> <type>` for a static method, field or constant, with
the position on its name and the qualified name of the class that takes it (make it first with `gabier create` when it
does not exist); `gabier move-instance-method --dry-run <file> <line>:<column> <target>` for an instance method, to the
class of the parameter or field named; then without `--dry-run`, and `gabier diagnostics`.

Before (`Till.java` calls `gross(10)` through a static import of `demo.Shop.gross`):

```java
public class Shop {
    public static int gross(int net) {
```

After `gabier move-static-member src/main/java/demo/Shop.java 6:23 demo.money.Taxes`:

```java
public class Taxes {
    public static int gross(int net) {
```

and the call in `Till.java` is now `Taxes.gross(10)`, the static import gone and `demo.money.Taxes` imported.

Limits: one member for each call. An instance method moves to the class of one of its parameters or fields only: a move
to any other class is by hand, as jdtls offers no other destination. No class is created by a move. The change is
written even when the code no longer compiles, so run `gabier diagnostics` on every file of the project afterwards.
See `gabier help move-static-member` and `gabier help move-instance-method`.

### A class in the wrong package

Words: move a class to another package, put a class in a package, new package for a class, imports follow the move

Ask: `gabier move --dry-run <file>... <package>`, then without `--dry-run`, then `gabier diagnostics` on the files that
used the class.

Before:

```text
src/main/java/demo/util/Helper.java     package demo.util;
```

After `gabier move src/main/java/demo/util/Helper.java demo.shop`:

```text
src/main/java/demo/shop/Helper.java     package demo.shop;
```

The `package` line, the imports and the references of the project follow the class, the fully qualified names and the
uses of a nested type through its outer type (`Helper.Option`) too.

Limits: the package is created when it does not exist; the default package cannot be the target. The files must be in
one source folder. A name in a string literal or a comment is not rewritten. jdtls does not sort the imports it writes:
run `gabier organize-imports` on the files the move modified. When the move empties a package, its `exports` and
`opens` in `module-info.java` follow it. A member that was package-private and used from the old
package is no longer reachable: run `gabier diagnostics`. To rename a whole package instead, see "The package of one
source set". See `gabier help move`.

### Where a symbol is used

Words: find usages, find references, list references, who calls this method, callers, where is it used, uses of a symbol

Ask: `gabier references [--include-declaration] <file> <line>:<column>` with the position on the symbol (1-based).

Output, one place per line, the declaration left out unless asked for:

```text
src/main/java/demo/Main.java:6:36: System.out.println(greeter.greet("world"));
```

Limits: only a type, a method, a field, a local variable or a parameter of the project, tests included; a symbol of the
JDK or of a library is refused (`language-server-no-such-symbol`), and so is a name that does not resolve: run
`gabier diagnostics` on the file. The accessors of a field are not listed. Nothing is written. See `gabier help
references`.

### The errors of a file, without a build

Words: see or show the errors, compile errors, warnings, does this file compile, problems of a file, without a build

Ask: `gabier diagnostics <file>...`, with every file the change touched in one call.

Output, one line per problem, `file:line:column: severity: message`:

```text
src/main/java/demo/Main.java:7:9: error: Missing cannot be resolved to a type
src/main/java/demo/Main.java:8:21: error: Type mismatch: cannot convert from String to int
```

Limits: the files are asked together, so jdtls is waited for once, and the problems come in the order the files were
given. One file it refuses (outside the project, missing) refuses the whole call. A file with problems still gives
exit code 0. For the fix of an error, see "A compiler error that jdtls has a fix for". See `gabier help diagnostics`.
For every file of the project, see "The errors of the whole project, without a build".

### The errors of the whole project, without a build

Words: see all the errors of the project, every error, the whole project, every Java file, project-wide, no build

Ask: `gabier diagnostics --all`, with no file to name. For the files a change touched, see "The errors of a file,
without a build".

Output, as for a file, one line per problem, each file named by its absolute path, in the order of the paths:

```text
/work/demo/src/main/java/demo/Broken.java:5:16: error: Type mismatch: cannot convert from String to int
/work/demo/src/test/java/demo/BrokenTest.java:5:16: error: Type mismatch: cannot convert from int to String
```

Limits: the files are the `.java` files of the project that jdtls published a problem for once it built the project,
the test sources and any other source set included; no file is opened, so the time does not depend on their number. A
file with no problem is not listed, and a clean project prints nothing; the exit code is 0 whatever the problems. Files
changed on disk are told to jdtls and its build is waited for before the answer, then one second in which it publishes
nothing. The first call waits for jdtls to have finished starting. What is not a `.java` file of the project is left
out and does not refuse the call. See `gabier help diagnostics`.

### The errors as I edit, as they change

Words: follow the errors while I edit, watch the errors, errors as they appear, errors that go away, live errors

Ask: `gabier diagnostics --watch`, with no file for the project or with the files to follow. It keeps running: start it
in the background and read its output as it comes. A tool answers once, so the tools of the MCP server do not follow:
there, call `diagnostics` with the files that changed after each edit, or `diagnostics-all`.

Output, first the problems as they are, then after each edit the files whose problems changed, one line per problem as
`gabier diagnostics` writes it, and for a file that became clean `file: no problems`:

```text
/work/demo/src/main/java/demo/Broken.java:5:16: error: Type mismatch: cannot convert from String to int
/work/demo/src/main/java/demo/Broken.java: no problems
```

Limits: after an edit the project is read again, which takes a second or two on a small project and about ten seconds
on a large one (the page of the command says what was measured); a file that breaks and is fixed between two of these
reads is not shown. The command ends when it is killed, and with a problem when the daemon ends it or goes away. See
"The errors of a file, without a build" and `gabier help diagnostics`.

### The tests that a change affects

Words: affected tests, which tests are affected, tests to rerun, retest after a change, test selection

Ask: `gabier affected-tests`, with no file, after the edits: the daemon lists the tests of the Java files that changed
on disk since its last answer (it follows them itself, however they were edited); the MCP tool for it is
`affected-tests-changed`, which takes project. Or `gabier affected-tests <file>...`, with every Java file the change
touched in one call.

Output, one test class per line, the binary name of the class, in the order of the names:

```text
demo.LedgerTest
demo.app.BankTest
```

Limits: the tests are chosen from the classes jdtls compiled (a test that is itself changed, and the tests that depend
on a changed class, directly or not), with no Maven or Gradle; nothing is run. JUnit 3, 4, 5 and TestNG tests are
recognised, `infinitest.filters` at the root of the project leaves tests out (`exclude .*IT`), its groups lines are
ignored. A file that does not compile is refused (`testing-compilation-failed`): run `gabier diagnostics` on it. What it
does not see: a constant the compiler inlined and a test reads through a static import, a class used through
reflection or injection, an implementation reached only through its interface; the ArchUnit tests are always listed. A
change that affects no test prints `no affected tests`. With no file, only what changed since the daemon started is
known (a daemon started by the command itself answers nothing the first time: run `gabier start` before editing), a
second call answers nothing until another edit, and a refused call keeps the changes. See `gabier help affected-tests`.

### Following the tests as the files change

Words: follow the tests while I edit, watch the tests, follow tests as the files change, retest continuously, stream

Ask: `gabier affected-tests --watch`. It keeps running: start it once, in the background, and read what it prints as it
comes (Infinitest in an IDE, with no IDE and no build tool). A tool answers once, so the tools of the MCP server do not
follow: there, call `affected-tests-changed` each time you have changed files.

Output, first the tests of the changes so far, then for each series of changes on disk the tests they affect, one test
class per line as `gabier affected-tests` writes it; a change that affects no test prints nothing:

```text
demo.LedgerTest
demo.app.BankTest
```

Limits: what it prints is used up, so a call of `gabier affected-tests` with no file (the MCP tool
`affected-tests-changed`) answers nothing for those changes.
A change that does not compile is told on the standard error as the problem `testing-compilation-failed`, the command
goes on, and the tests of that change are printed once the code compiles (`gabier diagnostics` says what is wrong). It
takes no file and no `--dry-run`. Nothing is executed. It ends when it is killed, and with a problem when the daemon
ends it or goes away. See "The tests that a change affects" and `gabier help affected-tests`.

### Run the tests and read the failures

Words: run the tests, run tests, did the tests pass, test failures, failing test, retest after a change

Ask: `gabier test <test-class>...` runs the classes named (the binary names `gabier affected-tests` prints); `gabier
test` with no class runs the tests that what changed on disk affects (the MCP tool for it is `test-changed`, which
takes project). The time they may take in all has a default of 300 seconds, and an option to change it. The JVM of the
tests starts faster from an AOT cache of the dependency jars when the daemon is started with
`GABIER_TEST_AOT_CACHE=on` (see "A JVM that runs the tests starts slowly").

Output, the counts, then each failed test with its class, method, what was thrown and the first frame in the project;
the exit code is 3 when a test failed:

```text
ran 3 tests: 2 passed, 1 failed, 0 skipped
FAILED demo.LedgerTest withdrawsMoreThanTheBalance
  org.opentest4j.AssertionFailedError: expected: 10 but was: 5
  at demo.Ledger.withdraw(Ledger.java:17)
```

Limits: no Maven or Gradle: the tests run in a JVM of their own on the classes jdtls compiled, with the JUnit
Platform the project itself depends on. The class path of the tests must hold the launcher
(`org.junit.platform:junit-platform-launcher`: declare it as a test runtime dependency; Surefire and the Gradle test
task bring their own, so a project may lack it) and an engine (JUnit Jupiter, or JUnit Vintage for JUnit 4 and 3);
without them the call is refused (`testing-no-test-launcher`, `testing-no-test-engine`) and nothing runs. The file of a
test class that does not compile is refused (`testing-compilation-failed`): run `gabier diagnostics` on it; another
file that does not compile makes the tests that reach it fail with "Unresolved compilation problem". A test that never
ends is killed when the time limit passes (`testing-test-timeout`). What the tests print is not shown. See `gabier help
test`.

### A new file for a new type

Words: create a file, new class, new interface, new record, new enum, new Java file with its package, package-info

Ask: `gabier create --dry-run <file> <class|interface|record|enum|package>`, then without `--dry-run`. The kind
`package` is for a `package-info.java`: it holds `@org.jspecify.annotations.NullMarked` and the `package` line.

After `gabier create src/main/java/demo/shop/Shelf.java class`:

```java
package demo.shop;

public class Shelf {

}
```

Limits: the name of the type is the name of the file, and the `package` line comes from the folder, which is made with
it. A file that exists is never overwritten (`editing-file-exists`). The type has no comment and an empty body. A
`package-info.java` is made with the kind `package` and no other (a file in the default package is refused). See
`gabier help create`.

### A compiler error that jdtls has a fix for

Words: fix a compilation error, quick fix, cannot be resolved, cannot find symbol, create the missing class or method

Ask: `gabier actions <file> <line>:<column> <line>:<column>` on the error (the position `gabier diagnostics` gave), then
`gabier apply-action --dry-run <file> <line>:<column> <line>:<column> "<title>"` with the title of the fix.

Output of `gabier actions src/main/java/demo/Main.java 7:9 7:16` on `Missing m = new Missing();`:

```text
1 quickfix Create class 'Missing'
2 quickfix Create enum 'Missing'
3 quickfix Create interface 'Missing'
4 quickfix Create record 'Missing'
```

After `gabier apply-action ... "Create class 'Missing'"`, the file `demo/Missing.java` holds `public class Missing {}`.

Limits: the title is the text of jdtls, so read it in `gabier actions`. An error with no fix is listed with none: edit
the code and run `gabier diagnostics` again. See `gabier help actions` and `gabier help apply-action`.

### A JVM that runs the tests starts slowly

Words: make the test JVM start faster, JVM startup time, AOT cache, class loading cache, slow start of the tests, CDS

Ask: `gabier test <test-class>` makes and uses an AOT cache (JEP 483) of the dependency jars by itself, when the
daemon is started with `GABIER_TEST_AOT_CACHE=on` in its environment: the daemon reads it at its start, so stop a
daemon that runs first. The first call makes the cache (6 to 8 s, 20 MB, once), the next ones start about a quarter
faster (1 to 1.3 s of 4 s on a small class), on JDK 25 and later; a JDK before that, or a cache that cannot be made,
runs the tests as before. The help of `test` says the rest.

By hand, for a JVM that gabier does not start: create the cache of the dependency jars once, then start each test
JVM with it. The project classes come after the cached jars on the class path, as folders or jars:

```text
java -XX:AOTCacheOutput=deps.aot -cp <dependency jars only> <a main that runs a sample test>
java -XX:AOTCache=deps.aot -cp <the same jars>:<project folders and jars> <your test runner> <test classes>
```

Measured on the `:core` tests of gabier (JDK 25.0.2 and 27, 16 cores, machine load 5 to 9, medians of 12 to 15 runs;
one JVM, one test class of 32 tests): 1.6 s with no cache, 0.8 s with a cache of the whole class path (half), 0.95 s
with the cache of the dependency jars only (40% less), the same on both JDKs. The 927 tests of the module in one JVM:
14.7 s down to 11.6 s on JDK 25 (20% less), the gain is a fixed 1 to 3 s. The cache of the dependency jars takes about
5 s to create (a training run, then the assembly) and holds 24 MB; it is made once and a rebuild of the project leaves
it valid.
The method profiles that JDK 25 adds (JEP 515) gave nothing on runs this short, and a cache with profiles trained on
all the tests was slower than one without (0.97 s against 0.8 s): train on a small sample, or leave the profiles out
with `-XX:+UnlockDiagnosticVMOptions -XX:-AOTRecordTraining` when creating.

Limits: each point says whether it was observed (on this machine, JDK 25.0.2, 25+36, 26.0.1 and 27) or only read from
the JEP.
- Observed, a folder in the class path of the creation: it fails (exit 1, `Cannot have non-empty directory in paths`,
  no cache). JEP 483 says the same: jars only. A folder appended after the cached jars is accepted, and an empty one.
- Observed, JDK 25 and 26 do not check the jars: with a cache made for a jar, the jar rebuilt at the same path, a jar
  touched, or another class path, the JVM runs the old classes from the cache with no warning, also with
  `-XX:AOTMode=on`. JDK 27 refuses (timestamp, size, missing entry). The JEP promises a warning: it does not hold on 25
  and 26. So on those, never cache a jar that a build rewrites, and make a new cache when a dependency jar changes
  (a key of the JDK build with the path, size and date of each jar).
- Observed, a cache of another JDK build is refused, even 25.0.2 against 25+36: the JVM runs without it and says
  nothing; with `-XX:AOTMode=on` it exits instead, which is how to check that the cache is used. JEP 483: same release,
  architecture and operating system.
- Observed, with a `-javaagent` (a no-op agent; a coverage agent such as JaCoCo is not tried) the cache is refused. ZGC,
  or a heap that turns the compressed pointers off (`-Xmx64g`), refuse it too; G1, Serial and Parallel work. JEP 483
  also names the module options (`--add-exports`...) and the agents that rewrite classes.
- Classes of a class loader of the project (JEP 483: not cached): on JDK 27 such a class loads from its jar. The
  proxies, the JFR events and the classes ByteBuddy defines are left out: 3199 of 3268 classes of a run came from the
  cache.
- Read from the JEP only: training and later runs may differ in the main class and in the collector.

## What jdtls does not offer

jdtls 1.63.0 builds its code actions in two places (`RefactorProcessor` and `QuickAssistProcessor`) and wires only a
part of the quick assists of Eclipse JDT UI into them. The texts of the others (invert an `if`, `if return else
return` to a return of a conditional, join and split conditions, `if` / `else` to `switch`, join the sequence of
`if`s) are in its `CorrectionMessages`, and no code uses them. They are not hidden behind a setting or a client
capability: they are not called, so no request can show them. These are the "by hand" entries above; gabier does not
stand in for them.
