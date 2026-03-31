package com.gehealthcare.imaging.parser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("ParserFactory")
class ParserFactoryTest {

    @Test
    @DisplayName("returns JsonMetadataParser for .json file (default factory)")
    void defaultFactoryReturnsJsonParser() {
        ParserFactory factory = new ParserFactory();
        MetadataParser parser = factory.getParser(Path.of("scan.json"));
        assertInstanceOf(JsonMetadataParser.class, parser);
    }

    @Test
    @DisplayName("throws UnsupportedOperationException for unsupported extension")
    void throwsForUnknownExtension() {
        ParserFactory factory = new ParserFactory();
        assertThrows(UnsupportedOperationException.class,
                () -> factory.getParser(Path.of("scan.dcm")));
    }

    @Test
    @DisplayName("returns first matching parser when multiple registered")
    void selectsFirstMatchingParser() {
        MetadataParser parserA = mock(MetadataParser.class);
        MetadataParser parserB = mock(MetadataParser.class);

        when(parserA.supports(any())).thenReturn(false);
        when(parserB.supports(any())).thenReturn(true);

        ParserFactory factory = new ParserFactory(List.of(parserA, parserB));
        MetadataParser selected = factory.getParser(Path.of("scan.xml"));
        assertSame(parserB, selected);
    }

    @Test
    @DisplayName("throws when no parsers are registered and file has any extension")
    void throwsWhenNoParserRegistered() {
        ParserFactory factory = new ParserFactory(List.of());
        assertThrows(UnsupportedOperationException.class,
                () -> factory.getParser(Path.of("any.json")));
    }
}
