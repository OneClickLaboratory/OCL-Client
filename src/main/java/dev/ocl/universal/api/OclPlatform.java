package dev.ocl.universal.api;

import java.nio.file.Path;

/**
 * Platform-neutral description of the running environment.
 * Implementations belong to loader-specific modules.
 */
public interface OclPlatform {

    String loaderId();

    String minecraftVersion();

    Path gameDirectory();

    void executeOnClient(Runnable task);
}
