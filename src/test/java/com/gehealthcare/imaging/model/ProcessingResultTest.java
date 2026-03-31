package com.gehealthcare.imaging.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ProcessingResult")
class ProcessingResultTest {

    private DicomMetadata sampleMetadata() {
        return DicomMetadata.builder()
                .patientId("P1").patientName("Test^Patient")
                .studyInstanceUid("1.2.3").modality("CT")
                .rows(512).columns(512).sourceFile("test.json").build();
    }

    @Nested
    @DisplayName("Status helpers")
    class StatusTests {

        @Test
        @DisplayName("SUCCESS result reports isSuccess=true, isFailed=false")
        void successResult() {
            var r = ProcessingResult.builder()
                    .status(ProcessingResult.Status.SUCCESS).build();
            assertTrue(r.isSuccess());
            assertFalse(r.isFailed());
            assertFalse(r.isCached());
        }

        @Test
        @DisplayName("CACHED result reports isSuccess=true and isCached=true")
        void cachedResult() {
            var r = ProcessingResult.builder()
                    .status(ProcessingResult.Status.CACHED).build();
            assertTrue(r.isSuccess());
            assertTrue(r.isCached());
        }

        @Test
        @DisplayName("FAILED result reports isFailed=true, isSuccess=false")
        void failedResult() {
            var r = ProcessingResult.builder()
                    .status(ProcessingResult.Status.FAILED)
                    .errorMessage("boom").build();
            assertTrue(r.isFailed());
            assertFalse(r.isSuccess());
            assertEquals("boom", r.getErrorMessage());
        }

        @Test
        @DisplayName("throws NullPointerException when status is null")
        void nullStatusThrows() {
            assertThrows(NullPointerException.class,
                    () -> ProcessingResult.builder().build());
        }
    }

    @Nested
    @DisplayName("VisualizationHints.forModality")
    class HintsTests {

        @ParameterizedTest(name = "modality={0}")
        @CsvSource({
                "CT,  CT_SOFT_TISSUE, grayscale, true",
                "MRI, MR_BRAIN,      grayscale, true",
                "MR,  MR_BRAIN,      grayscale, true",
                "PET, PET_STANDARD,  hot,       false",
                "CR,  XRAY_CHEST,    grayscale, false",
                "US,  ULTRASOUND,    grayscale, false",
                "XYZ, DEFAULT,       grayscale, false"
        })
        @DisplayName("returns correct preset for modality")
        void modalityPresets(String modality, String preset, String colormap, boolean mpr) {
            var hints = ProcessingResult.VisualizationHints.forModality(modality);
            assertEquals(preset,    hints.renderingPreset());
            assertEquals(colormap,  hints.colormap());
            assertEquals(mpr,       hints.requiresMprReconstruction());
        }

        @Test
        @DisplayName("CT hints have expected window/level values")
        void ctWindowLevel() {
            var hints = ProcessingResult.VisualizationHints.forModality("CT");
            assertEquals(40,  hints.windowCenter());
            assertEquals(400, hints.windowWidth());
        }
    }
}
