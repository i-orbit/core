package com.inmaytide.orbit.core.module.file.client;

import com.inmaytide.orbit.framework.clients.autoconfigure.ServiceClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;

/** Checks committed file usage through IAM. */
@ServiceClient(service = "iam:30702")
public interface IamFileReferenceUsageClient extends FileReferenceUsage {

    /**
     * Checks whether a file has any active references in IAM.
     *
     * @param authorization caller authorization header
     * @param id file identifier
     * @return whether the file is in use
     */
    @Override
    @GetExchange("/api/file-reference-usage/{id}")
    Boolean hasActiveReferences(@RequestHeader("Authorization") String authorization, @PathVariable("id") String id);
}
