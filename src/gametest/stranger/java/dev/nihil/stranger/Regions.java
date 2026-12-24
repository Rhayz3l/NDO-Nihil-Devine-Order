package dev.nihil.stranger;

import java.util.function.Supplier;

/**
 * Code of a library whose fabric.mod.json starts nothing. Whoever asks Java for a Supplier runs it all the same, so the
 * file alone proves nothing about what a library does.
 */
public final class Regions implements Supplier<String> {
    @Override public String get() { return "The library of the stranger ran"; }
}
