package io.github.rakjsu.binnacle.core;

import java.io.IOException;

/** The file opened, but what is inside is no good. Unlike failing to open it: then it may be fine, and nobody must write over it. */
final class BrokenFileException extends IOException {
    private static final long serialVersionUID = 1;

    BrokenFileException(String what, Throwable why) { super(what, why); }
}
