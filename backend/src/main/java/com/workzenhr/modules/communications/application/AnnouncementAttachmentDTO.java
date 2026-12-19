package com.workzenhr.modules.communications.application;

/** Attachment metadata returned with an announcement (bytes are downloaded separately). */
public record AnnouncementAttachmentDTO(
        String id,
        String fileName,
        String contentType,
        long sizeBytes) {
}
