package com.gehealthcare.imaging.parser;

/**
 * Thrown when a metadata file is syntactically valid but semantically incorrect
 * (e.g. missing required DICOM fields, invalid modality code, bad date format).
 */
public class MetadataParseException extends Exception {

    private final String sourceFile;

    public MetadataParseException(String message, String sourceFile) {
        super(message);
        this.sourceFile = sourceFile;
    }

    public MetadataParseException(String message, String sourceFile, Throwable cause) {
        super(message, cause);
        this.sourceFile = sourceFile;
    }

    public String getSourceFile() { return sourceFile; }

    @Override
    public String toString() {
        return "MetadataParseException{file='" + sourceFile + "', message='" + getMessage() + "'}";
    }
}
