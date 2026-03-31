package com.gehealthcare.imaging.processor;

import com.gehealthcare.imaging.model.DicomMetadata;
import com.gehealthcare.imaging.model.ProcessingResult;
import com.gehealthcare.imaging.model.ProcessingResult.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("BatchProcessingReport")
class BatchProcessingReportTest {

    private ProcessingResult success(String modality) {
        DicomMetadata meta = DicomMetadata.builder()
                .patientId("P").patientName("N").studyInstanceUid("1.2.3")
                .modality(modality).rows(512).columns(512).sourceFile("f.json")
                .build();
        return ProcessingResult.builder()
                .metadata(meta).status(Status.SUCCESS).build();
    }

    private ProcessingResult cached(String modality) {
        DicomMetadata meta = DicomMetadata.builder()
                .patientId("P2").patientName("N").studyInstanceUid("1.2.4")
                .modality(modality).rows(256).columns(256).sourceFile("g.json")
                .build();
        return ProcessingResult.builder()
                .metadata(meta).status(Status.CACHED).build();
    }

    private ProcessingResult failed() {
        return ProcessingResult.builder()
                .status(Status.FAILED).errorMessage("oops").build();
    }

    @Test
    @DisplayName("counts totals correctly for mixed results")
    void countsMixed() {
        var report = BatchProcessingReport.from(List.of(
                success("CT"), success("MRI"), cached("CT"), failed()
        ));
        assertEquals(4, report.totalFiles());
        assertEquals(2, report.succeeded());
        assertEquals(1, report.fromCache());
        assertEquals(1, report.failed());
    }

    @Test
    @DisplayName("successRate is 100% when no failures")
    void successRateAllOk() {
        var report = BatchProcessingReport.from(List.of(success("CT"), cached("MRI")));
        assertEquals(100.0, report.successRate(), 1e-9);
    }

    @Test
    @DisplayName("successRate is 0% when all failed")
    void successRateAllFailed() {
        var report = BatchProcessingReport.from(List.of(failed(), failed()));
        assertEquals(0.0, report.successRate(), 1e-9);
    }

    @Test
    @DisplayName("successRate is 0% for empty batch")
    void successRateEmpty() {
        var report = BatchProcessingReport.from(List.of());
        assertEquals(0.0, report.successRate(), 1e-9);
        assertEquals(0, report.totalFiles());
    }

    @Test
    @DisplayName("groups results by modality correctly")
    void groupsByModality() {
        var report = BatchProcessingReport.from(List.of(
                success("CT"), success("CT"), success("MRI"), cached("PET")
        ));
        assertEquals(2L, report.countByModality().get("CT"));
        assertEquals(1L, report.countByModality().get("MRI"));
        assertEquals(1L, report.countByModality().get("PET"));
    }

    @Test
    @DisplayName("toString includes key stats")
    void toStringHasKeyInfo() {
        var report = BatchProcessingReport.from(List.of(success("CT"), failed()));
        String s = report.toString();
        assertTrue(s.contains("total=2"));
        assertTrue(s.contains("failed=1"));
    }
}
