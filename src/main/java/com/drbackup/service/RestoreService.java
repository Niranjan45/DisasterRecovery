package com.drbackup.service;

import com.drbackup.dto.RestoreRequest;
import com.drbackup.dto.RestoreResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface RestoreService {

    CompletableFuture<RestoreResponse> restoreFromBackup(UUID backupId, RestoreRequest request);

    RestoreResponse getRestoreStatus(UUID id);

    Page<RestoreResponse> listRestores(Pageable pageable);
}
