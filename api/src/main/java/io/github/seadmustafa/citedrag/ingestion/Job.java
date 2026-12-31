package io.github.seadmustafa.citedrag.ingestion;

import java.util.UUID;

/** One file on its way to becoming a document, or a version of one. */
record Job(UUID id, UUID orgId, UUID ownerId, UUID documentId, boolean newDocument, String title, String fileName, String mediaType,
           String sha256, String storageKey, UUID[] groupIds, int attempts) {}
