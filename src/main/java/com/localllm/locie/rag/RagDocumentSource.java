package com.localllm.locie.rag;

/** Where an indexed document came from. Only an uploaded file has a stored file to remove. */
public enum RagDocumentSource {
    FOLDER,
    UPLOAD
}
