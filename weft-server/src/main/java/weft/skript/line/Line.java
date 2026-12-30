package weft.skript.line;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import weft.Switch;
import weft.skript.compile.Known;

/**
 * A line of releases of Skript, like 2.10.0 to 2.10.2, and the one place that knows what is different in it. What stands here is true for 2.14.3, against which the
 * replacements ({@code weft.skript.code}) and the compiler ({@code weft.skript.compile}) were written. A line overrides what it has another way.
 *
 * <p>How a line gets support:</p>
 * <ol>
 * <li>A release counts as read once somebody has compared each changed class and each class of {@link #known} and {@link #behind} with the code ours was written against.
 *     Then, and only then, it goes into the list of its line, and {@link weft.skript.PatchCheck} writes its sums to {@code resources/weft/skript/<release>.sums}, one file per release.</li>
 * <li>If only some releases of a line do something another way, they are a {@code Line} of their own with the same first two numbers, that extends the other one.</li>
 * <li>If a method does something else there, or the replacement names something that is missing there, the class gets a stand-in of its own in the folder of the line,
 *     {@code weft.skript.code210.ch.njol...} for 2.10, with that method only. The other methods come from the common one; {@link weft.compat.ClassTemplate.Leave} takes one away.
 *     It may name stand-ins of all folders in {@link #folders}, they are the class of Skript with that name. A line can also have the folder of another line in between.</li>
 * <li>Where the compiler has to know, it asks a question here. The compiler reads fields of Skript by their names, so a field that a line lacks or calls otherwise only needs an entry in
 *     {@link #lacks} or {@link #others}.</li>
 * <li>A class that is read but does something our code does not do goes out of {@link #known}: then the code asks the object of Skript itself, which is always right.</li>
 * </ol>
 */
public abstract class Line {

    /** Folder of the replacements that hold for every line without one of its own. */
    protected static final String COMMON = "weft/skript/code/";

    private final String prefix;
    private final Set<String> releases;

    /**
     * @param name     the first two numbers
     * @param releases those that belong here, in full. They count as read but for those of {@link #unread}
     */
    protected Line(final String name, final String... releases) {
        this.prefix = name + '.';
        this.releases = Set.of(releases);
    }

    /** Whether this release belongs here, read or not. */
    public final boolean has(final String release) {
        return release.startsWith(this.prefix);
    }

    public final boolean isRead(final String release) {
        return this.names(release) && !this.unread().contains(release);
    }

    /** Whether this line was written for this release. */
    public final boolean names(final String release) {
        return this.releases.contains(release);
    }

    /** Releases of this line that nobody has compared yet. They run unchanged. */
    protected Set<String> unread() {
        return Set.of();
    }

    public final Set<String> releases() {
        return new TreeSet<>(this.releases);
    }

    // --- the replacements

    /** Where the replacements are, the first that has a class counts. Each ends with a slash. */
    public List<String> folders() {
        return List.of(COMMON);
    }

    /** Classes that have a replacement in one of the folders and stay as they are here, as paths. The log says it with {@link #idle}. */
    public Set<String> leavesOut() {
        return Set.of();
    }

    /** Parts that do nothing here: the releases do not have the feature or the fault. */
    public Set<Switch> idle() {
        return Set.of();
    }

    /** Changed classes that only the code of triggers needs. They stay as they are with {@code -Dweft.skript.code=false}. */
    public Set<String> forCode() {
        return Set.of("ch/njol/skript/lang/Trigger", "ch/njol/skript/lang/LoopSection", "ch/njol/skript/sections/SecLoop", "ch/njol/skript/expressions/base/EventValueExpression",
            "ch/njol/skript/expressions/arithmetic/ArithmeticChain", this.reference());
    }

    /** The same for {@code -Dweft.skript.start=false}. */
    public Set<String> forStart() {
        return Set.of("ch/njol/skript/aliases/Aliases", "ch/njol/skript/entity/EntityData$EntityDataInfo", "ch/njol/skript/localization/Noun");
    }

    /** Methods of a changed class that the Java compiler named, like {@code lambda$static$5}: the name in the replacement to the one in this release. */
    public Map<String, String> renamed(final String release, final String name) {
        return Map.of();
    }

    // --- names of variables

    /** Whether "a::" has an empty last part. Up to 2.14 it is dropped. */
    public boolean keepsEmptyEnd() {
        return false;
    }

    // --- the compiler: classes

    /** Classes whose work the code does itself, by full name. A line that changes this makes its set once, by {@link #with} and {@link #without}, and keeps it. */
    public Set<String> known() {
        return Known.CLASSES;
    }

    /** What those are made of. */
    public Set<String> behind() {
        return Known.BEHIND;
    }

    /** Elements of Skript that read or write local variables without a variable in their tree. {@link weft.skript.PatchCheck} finds those that are missing here. */
    public Set<String> usesLocals() {
        return Set.of("ch.njol.skript.expressions.ExprCmdCooldownInfo", // asks for the name of the variable that keeps the cooldown, which may have a local variable in it
            "ch.njol.skript.effects.EffCopy", "ch.njol.skript.effects.EffTransform", "ch.njol.skript.effects.EffTeleport", "ch.njol.skript.effects.Delay",
            "ch.njol.skript.effects.IndeterminateDelay", "ch.njol.skript.lang.EffectSectionEffect", "ch.njol.skript.lang.ExpressionSection");
    }

    /** Elements that give something else when they are asked a second time, by simple name. Besides those with "Random" or "Sec" in the name. */
    public Set<String> notTwice() {
        return Set.of("ExprNow", "ExprRandom", "ExprRandomNumber", "ExprRandomUUID", "ExprElement", "CondChance", "ExprInput", "ExprParse", "ExprRandomCharacter", "ExprRotate");
    }

    // --- the compiler: members of those classes

    /**
     * Fields and methods without parameters that a class does not have here, as {@code SimpleName.member}, with the value that says the same: {@code "Parameter.keyed", false}.
     * The class is the one of the object or one above it.
     */
    public Map<String, Object> lacks() {
        return Map.of();
    }

    /** Those that have another name here, {@code SimpleName.member} to that name. */
    public Map<String, String> others() {
        return Map.of();
    }

    // Questions of the compiler that a line answers in another way. One part for each line that asks first, so that two people can add to this file at the same time.

    // --- asked because of 2.12

    /** The class of a call of a function, as a path. */
    public String reference() {
        return "org/skriptlang/skript/common/function/FunctionReference";
    }

    /** Whether a call has its arguments in an array, in the order of the parameters, instead of a map by their names. See {@link weft.skript.compile.Calls}. */
    public boolean argumentsByPlace() {
        return false;
    }

    // --- end of 2.12

    // --- asked because of 2.13
    // --- end of 2.13

    // --- asked because of 2.15

    /** Whether a function gets copies of the values that a call gives it. Since 2.15.1, and up to 2.13 as well, see {@link #argumentsByPlace}. */
    public boolean clonesArguments() {
        return this.argumentsByPlace();
    }

    /** Whether "attacker" and "victim" also know the event before a player hits something. */
    public boolean knowsAttempts() {
        return false;
    }

    // --- end of 2.15

    // --- asked because of 2.16
    // --- end of 2.16

    // --- asked because of 2.9

    /** Whether a conditional section has a list of conditions, and {@code ifAny} beside it, instead of one Conditional. See {@link weft.skript.compile.Conditions}. */
    public boolean listsConditions() {
        return false;
    }

    /** Whether "stop" and "return" go up the sections around them to find what they end, and "return" always ends the trigger. See {@link weft.skript.compile.Exits}. */
    public boolean leavesByParents() {
        return false;
    }

    /** Whether a property is a converter of the old kind, {@code ch.njol.skript.classes.Converter}. */
    public boolean oldConverters() {
        return false;
    }

    /** Members that the compiler asks for in other lines only, after one of the questions here. {@link weft.skript.PatchCheck} does not miss them. */
    public Set<String> notAsked() {
        return Set.of("conditions", "breakLevels", "items", "containers");
    }

    // --- end of 2.9

    // --- asked because of 2.10

    /** Whether "uuid of player" gives a text. Since 2.11 it is a UUID. */
    public boolean idIsText() {
        return false;
    }

    // --- end of 2.10

    // --- asked because of 2.11

    /** The class of {@link #known} that does the same as this one, or the name itself. */
    public String sameAs(final String name) {
        return name;
    }

    /** What "a otherwise b" and "a if c else b" do with the value that they chose: the name of a method in the stand-in of Trigger, null for nothing. Since 2.12 the two sides have the right types already. */
    public String ofChosen() {
        return null;
    }

    /**
     * Whether a calculation with values of any type stays with the operation that it found first, even if the next values are of other types. Then a look has to wait until there is one.
     * Since 2.11.2 it looks for one each time.
     */
    public boolean keepsOperation() {
        return false;
    }

    // --- end of 2.11

    // --- helpers

    protected static Set<String> without(final Set<String> all, final String... gone) {
        final Set<String> out = new TreeSet<>(all);
        for (final String name : gone) {
            if (!out.remove(name)) {
                throw new IllegalStateException(name + " is not there anyway");
            }
        }
        return out;
    }

    protected static Set<String> with(final Set<String> all, final String... more) {
        final Set<String> out = new TreeSet<>(all);
        out.addAll(Set.of(more));
        return out;
    }

    /** The names of another line and more. */
    protected static Map<String, String> and(final Map<String, String> all, final Map<String, String> more) {
        final Map<String, String> out = new HashMap<>(all);
        out.putAll(more);
        return Map.copyOf(out);
    }

    /** All relied-on classes besides those that the replacements name, as paths. */
    public final Set<String> paths() {
        final Set<String> out = new TreeSet<>();
        this.known().forEach(name -> out.add(name.replace('.', '/')));
        this.behind().forEach(name -> out.add(name.replace('.', '/')));
        return out;
    }

    @Override
    public final String toString() {
        return this.prefix.substring(0, this.prefix.length() - 1);
    }
}
