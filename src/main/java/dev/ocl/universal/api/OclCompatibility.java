package dev.ocl.universal.api;

/**
 * Runtime capabilities exposed by a platform adapter.
 */
public interface OclCompatibility {

    boolean supports(String capability);

    String implementationId();
}
