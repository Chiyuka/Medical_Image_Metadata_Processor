package com.gehealthcare.imaging.parser;

import java.nio.file.Path;
import java.util.List;

/**
 * Factory that selects the correct {@link MetadataParser} for a given file.
 *
 * <p>Uses the Chain of Responsibility / Strategy pattern: parsers are checked
 * in registration order, and the first one that {@link MetadataParser#supports supports}
 * the file is returned. This makes adding XML or DICOM binary parsers trivial.
 *
 * <p>Thread-safe: the parser list is immutable after construction.
 */
public class ParserFactory {

    private final List<MetadataParser> parsers;

    public ParserFactory() {
        this(List.of(new JsonMetadataParser()));
    }

    /** Constructor for injecting custom/mock parsers in tests. */
    public ParserFactory(List<MetadataParser> parsers) {
        this.parsers = List.copyOf(parsers);
    }

    /**
     * Returns the appropriate parser for the given file.
     *
     * @throws UnsupportedOperationException if no registered parser supports this file type
     */
    public MetadataParser getParser(Path filePath) {
        return parsers.stream()
                .filter(p -> p.supports(filePath))
                .findFirst()
                .orElseThrow(() -> new UnsupportedOperationException(
                        "No parser available for file: " + filePath.getFileName()));
    }
}
