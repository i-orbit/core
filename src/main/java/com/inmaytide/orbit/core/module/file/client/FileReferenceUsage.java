package com.inmaytide.orbit.core.module.file.client;

/** Checks live business usage while committed reference events are still in transit. */
public interface FileReferenceUsage {

    /**
     * Checks whether a committed business object still uses the file.
     *
     * @param authorization caller authorization header
     * @param id canonical file identifier
     * @return whether the file is in use, or null if its usage could not be determined
     */
    Boolean hasActiveReferences(String authorization, String id);
}
