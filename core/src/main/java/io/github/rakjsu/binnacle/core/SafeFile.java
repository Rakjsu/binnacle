package io.github.rakjsu.binnacle.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** Swaps a whole file for another, so that a crash midway always leaves the old one or the new one. */
final class SafeFile {
    private SafeFile() {}

    private static Path fresh(Path file) { return file.resolveSibling(file.getFileName() + ".new"); }

    static void write(Path file, ByteBuffer data) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path fresh = fresh(file);
        try (FileChannel out = FileChannel.open(fresh, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            while (data.hasRemaining()) out.write(data);
            out.force(true);        // without this, a power cut could rename before the content reaches the disk
        }
        try {
            Files.move(fresh, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** If only the new one is left, finished but not yet renamed, it counts. */
    static void recover(Path file) throws IOException {
        if (!Files.exists(file) && Files.exists(fresh(file))) Files.move(fresh(file), file);
    }
}
