package com.gehealthcare.imaging.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("DicomMetadata")
class DicomMetadataTest {

    /** Convenience factory — returns a fully valid builder. */
    private DicomMetadata.Builder validBuilder() {
        return DicomMetadata.builder()
                .patientId("PAT-001")
                .patientName("Kovacs^Istvan")
                .patientBirthDate(LocalDate.of(1978, 3, 15))
                .patientSex("M")
                .studyInstanceUid("1.2.3.4.5.6")
                .studyDescription("CT Chest")
                .studyDate(LocalDate.of(2024, 1, 15))
                .modality("CT")
                .rows(512)
                .columns(512)
                .pixelSpacing(0.68)
                .sourceFile("test.json");
    }

    @Nested
    @DisplayName("Construction and validation")
    class ConstructionTests {

        @Test
        @DisplayName("builds successfully with all required fields")
        void buildSuccess() {
            assertDoesNotThrow(() -> validBuilder().build());
        }

        @Test
        @DisplayName("throws when patientId is blank")
        void rejectsBlankPatientId() {
            var ex = assertThrows(IllegalArgumentException.class,
                    () -> validBuilder().patientId("  ").build());
            assertTrue(ex.getMessage().contains("patientId"));
        }

        @Test
        @DisplayName("throws when studyInstanceUid is null")
        void rejectsNullStudyUid() {
            assertThrows(IllegalArgumentException.class,
                    () -> validBuilder().studyInstanceUid(null).build());
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1, -512})
        @DisplayName("throws when rows <= 0")
        void rejectsNonPositiveRows(int rows) {
            assertThrows(IllegalArgumentException.class,
                    () -> validBuilder().rows(rows).build());
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -100})
        @DisplayName("throws when columns <= 0")
        void rejectsNonPositiveColumns(int cols) {
            assertThrows(IllegalArgumentException.class,
                    () -> validBuilder().columns(cols).build());
        }
    }

    @Nested
    @DisplayName("Computed properties")
    class ComputedPropertyTests {

        @Test
        @DisplayName("getTotalPixels returns rows × columns")
        void totalPixels() {
            DicomMetadata meta = validBuilder().rows(512).columns(512).build();
            assertEquals(512L * 512L, meta.getTotalPixels());
        }

        @Test
        @DisplayName("getImageWidthMm returns columns × pixelSpacing")
        void imageWidthMm() {
            DicomMetadata meta = validBuilder().columns(512).pixelSpacing(0.5).build();
            assertEquals(256.0, meta.getImageWidthMm(), 1e-9);
        }

        @Test
        @DisplayName("getImageHeightMm returns rows × pixelSpacing")
        void imageHeightMm() {
            DicomMetadata meta = validBuilder().rows(256).pixelSpacing(0.94).build();
            assertEquals(256 * 0.94, meta.getImageHeightMm(), 1e-9);
        }
    }

    @Nested
    @DisplayName("equals and hashCode")
    class EqualityTests {

        @Test
        @DisplayName("two objects with same UIDs and patientId are equal")
        void equalWhenSameIdentifiers() {
            DicomMetadata a = validBuilder().build();
            DicomMetadata b = validBuilder().patientName("Different Name").build();
            assertEquals(a, b);
            assertEquals(a.hashCode(), b.hashCode());
        }

        @Test
        @DisplayName("objects with different studyInstanceUid are not equal")
        void notEqualWhenDifferentStudyUid() {
            DicomMetadata a = validBuilder().studyInstanceUid("1.2.3").build();
            DicomMetadata b = validBuilder().studyInstanceUid("9.9.9").build();
            assertNotEquals(a, b);
        }

        @Test
        @DisplayName("object is not equal to null")
        void notEqualToNull() {
            assertNotEquals(null, validBuilder().build());
        }
    }

    @Test
    @DisplayName("toString includes key fields")
    void toStringContainsKeyInfo() {
        DicomMetadata meta = validBuilder().build();
        String s = meta.toString();
        assertTrue(s.contains("PAT-001"));
        assertTrue(s.contains("CT"));
    }
}
