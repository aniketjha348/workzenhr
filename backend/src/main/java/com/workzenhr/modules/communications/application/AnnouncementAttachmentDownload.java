package com.workzenhr.modules.communications.application;

/** Stored attachment bytes plus the metadata needed for the HTTP response. */
public record AnnouncementAttachmentDownload(
        byte[] content,
        String fileName,
        String contentType) {
}
