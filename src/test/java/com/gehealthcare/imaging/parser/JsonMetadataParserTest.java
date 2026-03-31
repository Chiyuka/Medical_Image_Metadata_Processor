package com.gehealthcare.imaging.parser;

import com.gehealthcare.imaging.model.DicomMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("JsonMetadataParser")
class JsonMetadataParserTest {

    private JsonMetadataParser parser;

    @BeforeEach
    void setUp() {
        parser = new JsonMetadataParser();
    }

    // --- Helper to load test resources ---
    private Path resource(String name) throws URISyntaxException {
        var url = getClass().getClassLoader().getResource(name);
        assertNotNull(url, "Test resource not found: " + name);
        return Paths.get(url.toURI());
    }

    @Nested
    @DisplayName("supports()")
    class SupportsTests {

        @Test
        @DisplayName("returns true for .json files")
        void supportsJson() throws URISyntaxException {
            assertTrue(parser.supports(resource("valid_ct.json")));
        }

        @Test
        @DisplayName("returns false for .xml files")
        void rejectsXml() {
            assertTrue(parser.supports(Path.of("anything.json")));
            assertFalse(parser.supports(Path.of("anything.xml")));
        }

        @Test
        @DisplayName("returns false for files without extension")
        void rejectsNoExtension() {
            assertFalse(parser.supports(Path.of("noextension")));
        }
    }

    @Nested
    @DisplayName("parse() — happy path")
    class ParseSuccessTests {

        @Test
        @DisplayName("parses a valid CT file and returns correct patient fields")
        void parsesPatientFields() throws Exception {
            DicomMetadata meta = parser.parse(resource("valid_ct.json"));

            assertEquals("PAT-TEST-01",      meta.getPatientId());
            assertEquals("Test^Patient",     meta.getPatientName());
            assertEquals("M",                meta.getPatientSex());
            assertEquals(1990,               meta.getPatientBirthDate().getYear());
        }

        @Test
        @DisplayName("parses study module fields correctly")
        void parsesStudyFields() throws Exception {
            DicomMetadata meta = parser.parse(resource("valid_ct.json"));

            assertEquals("1.2.3.4.5.TEST",   meta.getStudyInstanceUid());
            assertEquals("CT",               meta.getModality());
            assertEquals("CT Test Study",    meta.getStudyDescription());
            assertEquals(2024,               meta.getStudyDate().getYear());
        }

        @Test
        @DisplayName("parses image module fields correctly")
        void parsesImageFields() throws Exception {
            DicomMetadata meta = parser.parse(resource("valid_ct.json"));

            assertEquals(512,   meta.getRows());
            assertEquals(512,   meta.getColumns());
            assertEquals(0.68,  meta.getPixelSpacing(), 1e-9);
        }

        @Test
        @DisplayName("source file is set from file name")
        void setsSourceFile() throws Exception {
            DicomMetadata meta = parser.parse(resource("valid_ct.json"));
            assertEquals("valid_ct.json", meta.getSourceFile());
        }

        @Test
        @DisplayName("computed totalPixels is 512 * 512 = 262144")
        void computedPixels() throws Exception {
            DicomMetadata meta = parser.parse(resource("valid_ct.json"));
            assertEquals(262_144L, meta.getTotalPixels());
        }
    }

    @Nested
    @DisplayName("parse() — error cases")
    class ParseErrorTests {

        @Test
        @DisplayName("throws MetadataParseException when patientId is missing")
        void missingPatientId() throws URISyntaxException {
            Path path = resource("missing_patient_id.json");
            MetadataParseException ex = assertThrows(MetadataParseException.class,
                    () -> parser.parse(path));
            assertTrue(ex.getMessage().contains("patientId"),
                    "Expected error about patientId, got: " + ex.getMessage());
        }

        @Test
        @DisplayName("throws MetadataParseException when rows are negative")
        void negativeRows() throws URISyntaxException {
            Path path = resource("negative_rows.json");
            assertThrows(MetadataParseException.class, () -> parser.parse(path));
        }

        @Test
        @DisplayName("throws IOException when file does not exist")
        void fileNotFound() {
            Path missing = Path.of("/nonexistent/path/file.json");
            assertThrows(IOException.class, () -> parser.parse(missing));
        }

        @Test
        @DisplayName("MetadataParseException carries source file name")
        void exceptionCarriesFileName() throws URISyntaxException {
            Path path = resource("missing_patient_id.json");
            MetadataParseException ex = assertThrows(MetadataParseException.class,
                    () -> parser.parse(path));
            assertEquals("missing_patient_id.json", ex.getSourceFile());
        }
    }
}
