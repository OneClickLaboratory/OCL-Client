package dev.ocl.universal.api;

/**
 * Common event contract.
 * Loader adapters must provide the implementation.
 */
public interface OclClientEvents {

    void onEndTick(Runnable callback);
}
