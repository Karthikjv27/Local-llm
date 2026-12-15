-- Uploaded files live in the same index as indexed folders; the source says which is which,
-- so deleting an uploaded document can also remove its stored file.

alter table rag_documents
    add column source text not null default 'FOLDER' check (source in ('FOLDER', 'UPLOAD'));
