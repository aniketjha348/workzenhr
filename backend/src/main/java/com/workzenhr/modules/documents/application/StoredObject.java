package com.workzenhr.modules.documents.application;

/**
 * One stored object as exchanged with the storage driver
 * ({@code StorageDriver.get/put} in infrastructure/storage/storage-drivers.server.ts).
 */
public record StoredObject(String key, byte[] content, String contentType, long size) {
}
