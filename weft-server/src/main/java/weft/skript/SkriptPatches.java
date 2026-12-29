package weft.skript;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import weft.Switch;
import weft.compat.ClassTemplate;
import weft.skript.line.Line;
import weft.skript.line.Releases;

/**
 * Skript does the same work again for every player. These are the places where it does not have to.
 *
 * <p>The replacements are in {@code weft.skript.code}, one class per class of Skript; see {@link ClassTemplate}
 * for how they get in, and {@link Line} for what older releases have besides. {@code -Dweft.skript=false} leaves Skript as it is. Each item has a switch of its own, which
 * calls Skript's own method when it is off.</p>
 */
public final class SkriptPatches {

    /** For all of it. Without this no class of Skript changes. */
    public static final Switch ON = Switch.of("skript", true);

    /** The entity type that is closest to a class of entities. */
    public static final Switch MATCH = item("match");
    /** Texts, numbers and the like become bytes on the thread that saves them, which is woken once per run of changes. */
    public static final Switch SAVE = item("save");
    /** A change that Skript writes into a file that is closed already is only counted, see {@link weft.skript.code.ch.njol.skript.variables.FlatFileStorage}. */
    public static final Switch CLOSED = item("closed");
    /** The last queued change of a variable by name, for reads while the file is rewritten. */
    public static final Switch QUEUE = item("queue");

    /** Answers that are always the same: the type that writes a class, triggers of an event, operators, comparators, converters. */
    public static final Switch CACHES = item("cache");
    /** Finished names of variables per place in a script, and where the tree has their values. */
    public static final Switch NAMES = item("names");

    /** The aliases are loaded without the faults of two threads at the start, see {@link AliasLoad}. No speed, a repair: releases after 2.14 load them on the server thread. */
    public static final Switch START = item("start");

    /** Global variables that were found before are read without a lock. */
    public static final Switch READS = item("reads");
    /** Giving a variable the value that it has already does nothing. */
    public static final Switch SAME = item("same");

    /** Triggers that run often become Java code, see {@link weft.skript.compile.Compiler}. Needs the names. */
    public static final Switch COMPILED = codeSwitch();

    /** Colours and formats, numbers in texts and the text of a display without patterns, streams and JSON. */
    public static final Switch TEXT = item("text");
    /** The name and the lore of an item without a copy of its meta. */
    public static final Switch ITEMS_READ = item("items");
    /** A text for several players is made once and sent once. */
    public static final Switch SEND = item("send");
    /** Triggers and loops over players are left out while they would do nothing, see {@link weft.skript.compile.Still}. */
    public static final Switch STILL = partOfCode("still");
    /** Fewer questions for that: the joined one only before a trigger that it could leave out, and a trigger that has nothing to do either joins it. */
    public static final Switch STILL_JOIN = partOfCode("still.join");
    /** What a script asks of a block is only worked out once for every kind of block, see {@link weft.skript.compile.BlockTest}. */
    public static final Switch BLOCKS = partOfCode("blocks");
    /** Loops over the players around a place only ask the server for players, and all players are only listed again when somebody has come or gone. */
    public static final Switch NEAR = item("near");
    /** What a script asks of the items of a player is only worked out again when they have changed, see {@link weft.skript.compile.ItemTest}. */
    public static final Switch ITEMS_KEPT = partOfCode("itemtests");
    /** A line of a scoreboard that has the same text already is left alone, see {@link weft.skript.compile.Sidebar}. */
    public static final Switch SIDEBAR = partOfCode("sidebar");
    /** The triggers of an event are gone through without an object for each. */
    public static final Switch DISPATCH = item("dispatch");
    /** What functions gave for the same arguments, see {@link weft.skript.compile.Answers}. A part of {@link #COMPILED}. */
    public static final Switch ANSWERS = item("answers");

    /** More parts of scripts that are code themselves, see {@link weft.skript.compile.Values}. A part of {@link #COMPILED}, looked at when the code is made. */
    public static final Switch MORE = item("parts");

    private static final List<Switch> ITEMS = List.of(START, MATCH, SAVE, CLOSED, QUEUE, CACHES, NAMES, READS, SAME, NEAR, DISPATCH, TEXT, ITEMS_READ, SEND, COMPILED, STILL, STILL_JOIN, BLOCKS, ITEMS_KEPT, SIDEBAR, ANSWERS, MORE);

    private SkriptPatches() {
    }

    private static Switch item(final String name) {
        // one item can be turned off, but nothing is on without the whole
        final Switch own = Switch.of("skript." + name, true);
        return ON.enabled() ? own : new Switch(own.name(), false, own.tested());
    }

    private static Switch codeSwitch() {
        final Switch own = item("code");
        return NAMES.enabled() && CACHES.enabled() && QUEUE.enabled() ? own : new Switch(own.name(), false, own.tested());
    }

    private static Switch partOfCode(final String name) {
        final Switch own = item(name);
        return COMPILED.enabled() ? own : new Switch(own.name(), false, own.tested());
    }

    /** What the log says is on. */
    public static String items(final String version) {
        final StringBuilder out = new StringBuilder();
        for (final Switch item : ITEMS) {
            if (item.enabled() && !Releases.of(version).idle().contains(item)) {
                out.append(out.isEmpty() ? "" : ", ").append(item.name().substring("skript.".length()));
            }
        }
        return out.toString();
    }

    /** Class name to sum for every class of this version that is changed or relied on; null if nobody has read the version. */
    public static Map<String, String> table(final String version) {
        final Line line = Releases.of(version);
        return line == null || !line.isRead(version) ? null : Sums.of(version).all();
    }

    /** The changed ones among these classes, by path. */
    public static Map<String, byte[]> patch(final String version, final Map<String, byte[]> classes) throws IOException {
        final Line line = Releases.of(version);
        Releases.set(line);
        Names.keepEmptyEnd = line.keepsEmptyEnd();
        final Map<String, byte[]> out = new HashMap<>();
        for (final String name : Sums.of(version).changed()) {
            if (!COMPILED.enabled() && line.forCode().contains(name) || !START.enabled() && line.forStart().contains(name)) {
                continue;
            }
            out.put(name + ".class", ClassTemplate.apply(classes.get(name + ".class"), replacements(line, name), line.folders(), line.renamed(version, name)));
        }
        return out;
    }

    /** The class files of the replacements that this line has for a class, its own before the common one. */
    private static List<byte[]> replacements(final Line line, final String name) throws IOException {
        final List<byte[]> out = new ArrayList<>();
        for (final String folder : line.folders()) {
            try (final InputStream in = SkriptPatches.class.getResourceAsStream('/' + folder + name + ".class")) {
                if (in != null) {
                    out.add(in.readAllBytes());
                }
            }
        }
        return out;
    }
}
