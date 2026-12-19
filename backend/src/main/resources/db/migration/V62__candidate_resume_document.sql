-- Candidate resume link (issue #112).
-- The resume file itself lives in the documents module (upload/download with
-- its own visibility and access log); the candidate only keeps the document id
-- so the pipeline can show and open it. Nullable: existing rows have no resume.
alter table candidate add column resume_document_id varchar(255);
